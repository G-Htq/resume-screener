package com.hr.screener.service;

import com.hr.screener.entity.Resume;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 简历解析与筛选的异步执行器
 *
 * 通过 @Async("resumeParseTaskExecutor") 将耗时 LLM 调用提交到专用线程池，
 * 避免阻塞前端请求（前端有 30s 超时限制）。
 *
 * 集成说明：
 * - 上传接口立即返回 PARSING 状态，解析在后台并行进行
 * - 前端轮询 /api/resumes 查看 status 字段变化（PARSING → PARSED/FAILED）
 * - 全量筛选同理，使用 screen-concurrency 控制并行度
 *
 * 注意：本类的方法被 Spring AOP 代理，必须从外部类调用才能生效（避免自调用失效）。
 */
@Slf4j
@Service
public class ResumeParseExecutor {

    private final ScreeningService screeningService;
    private final ResumeRepository resumeRepository;

    public ResumeParseExecutor(ScreeningService screeningService, ResumeRepository resumeRepository) {
        this.screeningService = screeningService;
        this.resumeRepository = resumeRepository;
    }

    /**
     * 异步解析单份简历（Tika 文本提取 + LLM 结构化信息提取 + 去重检测）
     *
     * 调用方：ScreeningController.uploadResumes() — 上传后立即提交，不等待解析完成
     *
     * @param resumeId  已创建的简历记录 ID（status=PARSING）
     * @param filePath  简历文件磁盘路径
     * @param fileName  原始文件名（日志用）
     * @param provider  LLM 提供商（null 表示使用默认）
     */
    @Async("resumeParseTaskExecutor")
    public void parseAsync(Long resumeId, String filePath, String fileName, String provider) {
        try {
            Resume resume = resumeRepository.findById(resumeId).orElse(null);
            if (resume == null || resume.getTenantId() == null) {
                log.warn("异步解析跳过：简历或租户不存在 resumeId={}", resumeId);
                return;
            }
            TenantContext.setTenantId(resume.getTenantId());
            log.info("异步解析开始: resumeId={}, fileName={}", resumeId, fileName);
            screeningService.doParse(resumeId, filePath, fileName, provider);
            log.info("异步解析完成: resumeId={}", resumeId);
        } catch (Exception e) {
            log.error("异步解析失败: resumeId={}, fileName={}", resumeId, fileName, e);
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * 异步解析 + 自动筛选（邮件导入专用）。
     *
     * 流程：doParse（Tika + LLM + 去重 + 意向分析）后，若解析成功且去重状态非 DUPLICATE，
     * 则对该简历跑一遍「×所有启用岗位」筛选（复用 screenResumeAgainstAllJobs）。
     * DUPLICATE 跳过筛选（已存在同一候选人的历史简历，避免重复评分）。
     *
     * 租户上下文：异步线程不经过 TenantFilter，必须显式 setTenantId，否则
     * screenResumeAgainstAllJobs 内的 findByTenantIdAndActiveTrue 会退化为 findByActiveTrue
     * 跨租户拉取全部岗位。方法结束前 clear()。
     *
     * 调用方：EmailImportService（邮件导入后提交，auto-screen 开启时）
     *
     * @param tenantId 简历所属租户（用于在异步线程重建 TenantContext）
     */
    @Async("resumeParseTaskExecutor")
    public void parseAndAutoScreenAsync(Long resumeId, String filePath, String fileName,
                                        String provider, Long tenantId) {
        try {
            TenantContext.setTenantId(tenantId);
            screeningService.doParse(resumeId, filePath, fileName, provider);

            Resume resume = resumeRepository.findById(resumeId).orElse(null);
            if (resume == null) {
                log.warn("自动筛选跳过：简历记录不存在 resumeId={}", resumeId);
                return;
            }
            if (!"PARSED".equals(resume.getStatus())) {
                log.info("自动筛选跳过：解析未成功 resumeId={}, status={}", resumeId, resume.getStatus());
                return;
            }
            if ("DUPLICATE".equals(resume.getDedupStatus())) {
                log.info("自动筛选跳过：重复简历 resumeId={}, dedupStatus={}", resumeId, resume.getDedupStatus());
                return;
            }
            // NEW / PENDING_CONFIRM 都执行筛选
            log.info("邮件导入自动筛选开始: resumeId={}, dedupStatus={}", resumeId, resume.getDedupStatus());
            screeningService.screenResumeAgainstAllJobs(resumeId, provider);
            log.info("邮件导入自动筛选完成: resumeId={}", resumeId);
        } catch (Exception e) {
            log.error("邮件导入解析/自动筛选失败: resumeId={}, fileName={}", resumeId, fileName, e);
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * 异步并行筛选：多份简历 × 多个岗位
     *
     * 调用方：ScreeningController.screenAll() — 提交后由 CompletableFuture 并行执行
     *
     * 注意：本方法本身不并发，它遍历任务列表逐个调用 screenResume（每个 screenResume
     * 仍是 @Transactional）。实际的并行度由调用方通过 CompletableFuture + 线程池控制。
     * 此方法保留 @Async 以便未来单任务异步提交场景使用。
     *
     * @param resumeIds 简历 ID 列表
     * @param jobIds    岗位 ID 列表
     * @param provider  LLM 提供商
     */
    @Async("resumeParseTaskExecutor")
    public void screenAsync(List<Long> resumeIds, List<Long> jobIds, String provider) {
        log.info("异步筛选开始: {} 份简历 × {} 个岗位", resumeIds.size(), jobIds.size());
        for (Long resumeId : resumeIds) {
            for (Long jobId : jobIds) {
                try {
                    screeningService.screenResume(resumeId, jobId, provider);
                } catch (Exception e) {
                    log.error("异步筛选失败: resumeId={}, jobId={}", resumeId, jobId, e);
                }
            }
        }
        log.info("异步筛选完成");
    }
}
