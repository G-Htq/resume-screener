package com.hr.screener.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.hr.screener.entity.JobRequirement;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.ScreeningResultRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ScreeningService {

    // 简历附件校验规则（邮件导入复用）
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "doc", "docx", "txt", "rtf");
    public static final long MAX_FILE_SIZE = 10 * 1024 * 1024; // 10MB
    private static final Set<String> EXPECTED_CONTENT_TYPES = Set.of(
            "application/pdf", "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain", "text/html", "application/rtf",
            "application/octet-stream");

    private final Tika tika = new Tika();

    private final ResumeParserService parserService;
    private final MultiLlmService llmService;
    private final ResumeRepository resumeRepository;
    private final JobRepository jobRepository;
    private final ScreeningResultRepository resultRepository;
    private final KeywordMatchService keywordMatchService;
    private final DeduplicationService deduplicationService;
    private final JobTypeStrategyService jobTypeStrategyService;
    private final IntentAnalysisService intentAnalysisService;
    private final Executor resumeParseExecutor;

    @Value("${upload.dir:./uploads}")
    private String uploadDir;

    @Value("${app.screen-concurrency:2}")
    private int screenConcurrency;

    @Autowired
    public ScreeningService(ResumeParserService parserService, MultiLlmService llmService,
                            ResumeRepository resumeRepository, JobRepository jobRepository,
                            ScreeningResultRepository resultRepository,
                            KeywordMatchService keywordMatchService,
                            DeduplicationService deduplicationService,
                            JobTypeStrategyService jobTypeStrategyService,
                            IntentAnalysisService intentAnalysisService,
                            @Qualifier("resumeParseTaskExecutor") Executor resumeParseExecutor) {
        this.parserService = parserService;
        this.llmService = llmService;
        this.resumeRepository = resumeRepository;
        this.jobRepository = jobRepository;
        this.resultRepository = resultRepository;
        this.keywordMatchService = keywordMatchService;
        this.deduplicationService = deduplicationService;
        this.jobTypeStrategyService = jobTypeStrategyService;
        this.intentAnalysisService = intentAnalysisService;
        this.resumeParseExecutor = resumeParseExecutor;
    }

    // ==================== 简历上传与解析 ====================

    @Transactional
    public Resume uploadAndParse(MultipartFile file) throws Exception {
        return uploadAndParse(file, null);
    }

    /**
     * 上传简历：仅做文件保存 + 创建简历记录（status=PARSING），立即返回。
     *
     * 解析（Tika 文本提取 + LLM 结构化 + 去重）由 ResumeParseExecutor.parseAsync()
     * 在后台线程池中调用 doParse() 完成，避免阻塞前端请求。
     *
     * 集成说明：前端收到 PARSING 状态后轮询 /api/resumes/{id} 查看 status 变化。
     */
    @Transactional
    public Resume uploadAndParse(MultipartFile file, String provider) throws Exception {
        // 验证文件
        validateFile(file);

        // M4: 文件内容类型检测 — 用 Tika 检测实际内容类型，与扩展名做交叉校验
        // 不阻止上传（部分合法文件可能被检测为不同类型），只记录告警日志
        try {
            String detectedType = tika.detect(file.getInputStream());
            log.info("文件内容类型检测: fileName={}, detectedType={}", file.getOriginalFilename(), detectedType);
            if (!EXPECTED_CONTENT_TYPES.contains(detectedType)) {
                log.warn("文件内容类型与预期不符（仍允许上传）: fileName={}, detectedType={}, expected={}",
                        file.getOriginalFilename(), detectedType, EXPECTED_CONTENT_TYPES);
            }
        } catch (Exception e) {
            log.warn("文件内容类型检测失败（忽略）: fileName={}", file.getOriginalFilename(), e);
        }

        return saveExternalResume(file.getBytes(), file.getOriginalFilename());
    }

    /** 接入邮件、简道云等外部来源已经下载完成的简历文件。 */
    @Transactional
    public Resume uploadExternalResume(byte[] content, String originalFileName, String provider) throws Exception {
        validateFileData(content, originalFileName);
        try {
            String detectedType = tika.detect(content);
            if (!EXPECTED_CONTENT_TYPES.contains(detectedType)) {
                log.warn("外部文件内容类型与预期不符（仍允许接入）: fileName={}, detectedType={}",
                        originalFileName, detectedType);
            }
        } catch (Exception e) {
            log.warn("外部文件内容类型检测失败（忽略）: fileName={}", originalFileName, e);
        }
        return saveExternalResume(content, originalFileName);
    }

    private Resume saveExternalResume(byte[] content, String originalFileName) throws Exception {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new RuntimeException("无法获取租户信息，请重新登录");
        }

        log.info("开始保存简历: fileName={}", originalFileName);
        Path uploadPath = Paths.get(uploadDir);
        if (!Files.exists(uploadPath)) Files.createDirectories(uploadPath);

        String fileName = System.currentTimeMillis() + "_" + sanitizeFileName(originalFileName);
        Path filePath = uploadPath.resolve(fileName);
        Files.write(filePath, content, StandardOpenOption.CREATE_NEW);
        log.info("文件已保存: {}", filePath);

        // 创建简历记录（PARSING 状态）
        Resume resume = new Resume();
        resume.setFileName(originalFileName);
        resume.setFilePath(filePath.toString());
        resume.setStatus("PARSING");

        log.info("当前tenantId: {}", tenantId);
        resume.setTenantId(tenantId);

        // 保存简历记录并返回（解析由调用方提交到异步线程池）
        try {
            resume = resumeRepository.save(resume);
            log.info("简历记录已保存（PARSING）: id={}, fileName={}, tenantId={}",
                    resume.getId(), resume.getFileName(), resume.getTenantId());
            return resume;
        } catch (Exception e) {
            log.error("简历保存失败: {}", originalFileName, e);
            try {
                Files.deleteIfExists(filePath);
            } catch (Exception cleanupError) {
                log.warn("简历建档失败后清理文件失败: {}", filePath, cleanupError);
            }
            throw e;
        }
    }

    /**
     * 执行实际解析逻辑（Tika + LLM + 去重）。非 @Async，由 ResumeParseExecutor 调用。
     *
     * 注意：本方法不依赖 @Transactional 自调用，使用单独的事务管理。
     * 内部对 resumeRepository.save 的每次调用都开启独立事务，保证部分失败可回滚。
     */
    @Transactional
    public void doParse(Long resumeId, String filePath, String fileName, String provider) {
        Long tenantId = TenantContext.getTenantId();
        Resume resume = (tenantId != null
                ? resumeRepository.findByIdAndTenantId(resumeId, tenantId)
                : resumeRepository.findById(resumeId)).orElse(null);
        if (resume == null) {
            log.error("doParse: 简历记录不存在: resumeId={}", resumeId);
            return;
        }

        try {
            // 解析文本
            String text = parserService.parse(Path.of(filePath).toFile());
            resume.setRawText(text.length() > 10000 ? text.substring(0, 10000) : text);

            // LLM提取结构化信息
            extractResumeInfo(resume, text, provider);
            resume.setStatus("PARSED");

            // 去重检测
            DeduplicationService.DedupResult dedupResult = deduplicationService.checkDedup(resume);
            resume.setDedupStatus(dedupResult.status);
            if (dedupResult.duplicateOfId != null) {
                resume.setDuplicateOfId(dedupResult.duplicateOfId);
            }
            log.info("简历去重结果: id={}, status={}, reason={}", resume.getId(), dedupResult.status, dedupResult.reason);

            // 意向岗位分析（失败不阻断解析流程）
            try {
                String analysisJson = intentAnalysisService.analyzeIntent(resume, provider);
                resume.setIntentAnalysis(analysisJson);
                JsonNode node = new ObjectMapper().readTree(analysisJson);
                resume.setIntentPosition(node.path("intentPosition").asText(""));
                // 构建推荐岗位摘要，如 "Java开发工程师(85分), 后端架构师(78分)"
                StringBuilder sb = new StringBuilder();
                for (JsonNode job : node.path("recommendedJobs")) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(job.path("jobName").asText()).append("(").append(job.path("score").asInt()).append("分)");
                }
                resume.setSuggestedJobs(sb.toString());
                log.info("意向分析完成: id={}, intentPosition={}, suggestedJobs={}",
                        resume.getId(), resume.getIntentPosition(), resume.getSuggestedJobs());
            } catch (Exception e) {
                log.warn("意向分析失败，跳过: {}", resume.getId(), e);
            }

            log.info("简历解析成功: id={}", resume.getId());
        } catch (Exception e) {
            log.error("简历解析失败: resumeId={}, fileName={}", resumeId, fileName, e);
            resume.setStatus("FAILED");
        }

        // 保存更新后的简历
        try {
            resumeRepository.save(resume);
            log.info("简历更新保存成功: id={}, status={}", resume.getId(), resume.getStatus());
        } catch (Exception e) {
            log.error("简历更新保存失败: resumeId={}, fileName={}", resumeId, fileName, e);
        }
    }

    private void extractResumeInfo(Resume resume, String text, String provider) throws Exception {
        String truncated = text.length() > 6000 ? text.substring(0, 6000) : text;

        String systemPrompt = """
                你是一个专业的 HR 简历解析助手。请从简历原文中提取关键信息，以严格 JSON 格式返回：
                {
                  "name": "姓名",
                  "phone": "手机号（无则null）",
                  "email": "邮箱（无则null）",
                  "gender": "性别（男/女/null）",
                  "age": 年龄数字（无则0），
                  "education": "最高学历（高中/大专/本科/硕士/博士/null）",
                  "school": "毕业院校",
                  "major": "专业",
                  "workYears": 工作年限数字（应届填0），
                  "skills": ["技能1", "技能2"],
                  "workExperiences": [{"company":"公司","position":"职位","duration":"时间","description":"描述"}],
                  "selfEvaluation": "自我评价"
                }
                注意：找不到的字段字符串填null、数字填0、数组填空数组。只输出 JSON。
                """;

        JsonNode json;
        if (provider != null && !provider.isEmpty()) {
            json = llmService.chatForJson(provider, systemPrompt, "请解析以下简历：\n\n" + truncated);
        } else {
            json = llmService.chatForJson(systemPrompt, "请解析以下简历：\n\n" + truncated);
        }

        resume.setCandidateName(safeStr(json, "name"));
        resume.setPhone(safeStr(json, "phone"));
        resume.setEmail(safeStr(json, "email"));
        resume.setGender(safeStr(json, "gender"));
        resume.setAge(json.path("age").asInt(0));
        resume.setEducation(safeStr(json, "education"));
        resume.setSchool(safeStr(json, "school"));
        resume.setMajor(safeStr(json, "major"));
        resume.setWorkYears(json.path("workYears").asDouble(0));
        resume.setSkills(json.path("skills").toString());
        resume.setWorkExperiences(json.path("workExperiences").toString());
        resume.setSelfEvaluation(safeStr(json, "selfEvaluation"));
    }

    // ==================== 简历筛选匹配 ====================

    @Transactional
    public ScreeningResult screenResume(Long resumeId, Long jobId) throws Exception {
        return screenResume(resumeId, jobId, null);
    }

    @Transactional
    public ScreeningResult screenResume(Long resumeId, Long jobId, String provider) throws Exception {
        Long tid = TenantContext.getTenantId();
        Resume resume = (tid != null)
                ? resumeRepository.findByIdAndTenantId(resumeId, tid)
                        .orElseThrow(() -> new RuntimeException("简历不存在"))
                : resumeRepository.findById(resumeId)
                        .orElseThrow(() -> new RuntimeException("简历不存在"));
        JobRequirement job = (tid != null)
                ? jobRepository.findByIdAndTenantId(jobId, tid)
                        .orElseThrow(() -> new RuntimeException("岗位不存在"))
                : jobRepository.findById(jobId)
                        .orElseThrow(() -> new RuntimeException("岗位不存在"));

        // 检查是否已有该组合的筛选结果，有则更新
        List<ScreeningResult> existing = resultRepository
                .findByResumeIdAndJobIdAndTenantId(resumeId, jobId, resume.getTenantId());
        ScreeningResult result = existing.isEmpty() ? new ScreeningResult() : existing.get(0);

        // 获取岗位类型分析策略
        JobTypeStrategyService.JobTypeStrategy strategy =
                jobTypeStrategyService.getStrategy(job.getJobType());

        // 构建基于岗位类型的system prompt
        String systemPrompt = buildSystemPrompt(strategy);

        String userMessage = buildMatchPrompt(resume, job, strategy);
        JsonNode json;
        if (provider != null && !provider.isEmpty()) {
            json = llmService.chatForJson(provider, systemPrompt, userMessage);
        } else {
            json = llmService.chatForJson(systemPrompt, userMessage);
        }

        result.setResume(resume);
        result.setJob(job);
        result.setTenantId(resume.getTenantId());
        result.setTotalScore(json.path("totalScore").asInt(0));
        result.setRecommendation(json.path("recommendation").asText("待定"));
        result.setEducationAnalysis(json.path("educationAnalysis").asText());
        result.setExperienceAnalysis(json.path("experienceAnalysis").asText());
        result.setSkillsAnalysis(json.path("skillsAnalysis").asText());
        result.setMatchedSkills(json.path("matchedSkills").asText());
        result.setMissingSkills(json.path("missingSkills").asText());
        result.setHighlights(json.path("highlights").asText());
        result.setConcerns(json.path("concerns").asText());
        result.setSummary(json.path("summary").asText());
        result.setLlmProvider(provider != null ? provider : "default");

        // 关键词匹配（与AI语义评分并存，提供可解释的规则匹配维度）
        String keywords = job.getKeywords();
        if (keywords != null && !keywords.trim().isEmpty()) {
            // 用简历原始文本 + 技能 + 经历组合做匹配
            String matchText = buildKeywordMatchText(resume);
            KeywordMatchService.KeywordMatchResult kmResult = keywordMatchService.match(matchText, keywords);
            result.setKeywordMatch(kmResult.details);
            result.setKeywordScore(kmResult.score);
            log.info("关键词匹配: resumeId={}, jobId={}, 命中={}/{}, 匹配度={}%",
                    resumeId, jobId, kmResult.matchedCount, kmResult.totalCount, kmResult.score);
        } else {
            result.setKeywordMatch("");
            result.setKeywordScore(0);
        }

        return resultRepository.save(result);
    }

    /**
     * 批量筛选：一份简历 vs 所有启用岗位
     *
     * 并行处理：每个岗位的筛选作为一个 CompletableFuture 任务提交到 resumeParseExecutor，
     * 并行度受 app.screen-concurrency 控制（信号量限流，避免 LLM 限流）。
     * 不加 @Transactional：单个 screenResume 自带事务，批量方法只做编排。
     */
    public List<ScreeningResult> screenResumeAgainstAllJobs(Long resumeId, String provider) throws Exception {
        Long tid = TenantContext.getTenantId();
        List<JobRequirement> activeJobs = (tid != null)
                ? jobRepository.findByTenantIdAndActiveTrue(tid)
                : jobRepository.findByActiveTrue();

        Semaphore limiter = new Semaphore(screenConcurrency);
        List<CompletableFuture<ScreeningResult>> futures = activeJobs.stream()
                .map(job -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return screenWithTenant(tid, limiter, resumeId, job.getId(), provider);
                    } catch (Exception e) {
                        log.error("筛选失败: resumeId={}, jobId={}", resumeId, job.getId(), e);
                        return null;
                    }
                }, resumeParseExecutor))
                .toList();

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        return futures.stream()
                .map(CompletableFuture::join)
                .filter(r -> r != null)
                .collect(Collectors.toList());
    }

    /**
     * 批量筛选：所有简历 vs 指定岗位
     *
     * 并行处理：每份简历的筛选作为一个 CompletableFuture 任务，信号量限流。
     * 不加 @Transactional：单个 screenResume 自带事务。
     */
    public List<ScreeningResult> screenAllResumesForJob(Long jobId, String provider) throws Exception {
        Long tid = TenantContext.getTenantId();
        List<Resume> resumes = (tid != null)
                ? resumeRepository.findByTenantIdAndStatus(tid, "PARSED")
                : resumeRepository.findByStatus("PARSED");

        Semaphore limiter = new Semaphore(screenConcurrency);
        List<CompletableFuture<ScreeningResult>> futures = resumes.stream()
                .map(resume -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return screenWithTenant(tid, limiter, resume.getId(), jobId, provider);
                    } catch (Exception e) {
                        log.error("筛选失败: resumeId={}, jobId={}", resume.getId(), jobId, e);
                        return null;
                    }
                }, resumeParseExecutor))
                .toList();

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        return futures.stream()
                .map(CompletableFuture::join)
                .filter(r -> r != null)
                .collect(Collectors.toList());
    }

    /**
     * 一键全量筛选：所有简历 × 所有启用岗位
     *
     * 并行处理：每个 (简历, 岗位) 组合作为一个任务，信号量限流。
     * 不加 @Transactional：单个 screenResume 自带事务，避免长事务超时。
     */
    public List<ScreeningResult> screenAll(String provider) throws Exception {
        Long tid = TenantContext.getTenantId();
        List<Resume> resumes = (tid != null)
                ? resumeRepository.findByTenantIdAndStatus(tid, "PARSED")
                : resumeRepository.findByStatus("PARSED");
        List<JobRequirement> jobs = (tid != null)
                ? jobRepository.findByTenantIdAndActiveTrue(tid)
                : jobRepository.findByActiveTrue();

        log.info("开始全量筛选: {} 份简历 × {} 个岗位", resumes.size(), jobs.size());

        Semaphore limiter = new Semaphore(screenConcurrency);
        List<CompletableFuture<ScreeningResult>> futures = new ArrayList<>();

        for (Resume resume : resumes) {
            for (JobRequirement job : jobs) {
                final Long resumeId = resume.getId();
                final Long jobId = job.getId();
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        return screenWithTenant(tid, limiter, resumeId, jobId, provider);
                    } catch (Exception e) {
                        log.error("全量筛选失败: resume={}, job={}", resume.getCandidateName(), job.getJobName(), e);
                        return null;
                    }
                }, resumeParseExecutor));
            }
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        List<ScreeningResult> results = futures.stream()
                .map(CompletableFuture::join)
                .filter(r -> r != null)
                .collect(Collectors.toList());

        log.info("全量筛选完成: 共 {} 个结果", results.size());
        return results;
    }

    private ScreeningResult screenWithTenant(Long tenantId, Semaphore limiter,
                                               Long resumeId, Long jobId, String provider) throws Exception {
        if (tenantId == null) {
            throw new IllegalStateException("筛选任务缺少租户上下文");
        }
        TenantContext.setTenantId(tenantId);
        boolean acquired = false;
        try {
            limiter.acquire();
            acquired = true;
            return screenResume(resumeId, jobId, provider);
        } finally {
            if (acquired) limiter.release();
            TenantContext.clear();
        }
    }

    // ==================== 内部方法 ====================

    /**
     * 根据岗位类型构建system prompt
     */
    private String buildSystemPrompt(JobTypeStrategyService.JobTypeStrategy strategy) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个资深 HR 招聘专家，擅长").append(strategy.jobTypeName)
                .append("的人才评估。\n\n");
        sb.append("本次招聘的分析重点：").append(strategy.analysisFocus).append("\n\n");

        sb.append("分析维度：\n");
        for (int i = 0; i < strategy.analysisDimensions.size(); i++) {
            sb.append(i + 1).append(". ").append(strategy.analysisDimensions.get(i)).append("\n");
        }

        sb.append("\n评分标准：\n");
        sb.append("- 90-100分：强烈推荐 — 各项完美匹配且有额外优势\n");
        sb.append("- 75-89分：推荐 — 核心要求基本满足，可安排面试\n");
        sb.append("- 60-74分：待定 — 部分条件不满足但有潜力\n");
        sb.append("- 60分以下：不推荐 — 关键条件不满足\n");

        if (strategy.extraPrompt != null && !strategy.extraPrompt.isEmpty()) {
            sb.append("\n特别注意：").append(strategy.extraPrompt).append("\n");
        }

        sb.append("""

                输出严格 JSON 格式：
                {
                  "totalScore": 0-100整数,
                  "recommendation": "强烈推荐/推荐/待定/不推荐",
                  "educationAnalysis": "学历匹配分析（1-2句）",
                  "experienceAnalysis": "经验匹配分析（1-2句）",
                  "skillsAnalysis": "技能匹配分析（1-2句）",
                  "matchedSkills": "匹配技能（逗号分隔）",
                  "missingSkills": "缺少技能（逗号分隔，无则填'无'）",
                  "highlights": "亮点（分号分隔，2-3个）",
                  "concerns": "顾虑（无则填'无'）",
                  "summary": "一句话总结（50字内）"
                }
                只输出 JSON，不要其他文字。
                """);

        return sb.toString();
    }

    private String buildMatchPrompt(Resume resume, JobRequirement job,
                                     JobTypeStrategyService.JobTypeStrategy strategy) {
        StringBuilder sb = new StringBuilder();

        sb.append("## 候选人简历\n\n");
        sb.append("- 姓名: ").append(resume.getCandidateName()).append("\n");
        sb.append("- 年龄: ").append(resume.getAge()).append("\n");
        sb.append("- 性别: ").append(resume.getGender()).append("\n");
        sb.append("- 学历: ").append(resume.getEducation()).append("\n");
        sb.append("- 院校: ").append(resume.getSchool()).append("\n");
        sb.append("- 专业: ").append(resume.getMajor()).append("\n");
        sb.append("- 工作年限: ").append(resume.getWorkYears()).append(" 年\n");
        sb.append("- 技能: ").append(resume.getSkills() != null ? resume.getSkills() : "无").append("\n");

        if (resume.getWorkExperiences() != null && !resume.getWorkExperiences().equals("[]")) {
            sb.append("- 工作经历: ").append(resume.getWorkExperiences()).append("\n");
        }
        if (resume.getSelfEvaluation() != null) {
            sb.append("- 自我评价: ").append(resume.getSelfEvaluation()).append("\n");
        }

        sb.append("\n## 岗位要求\n\n");
        sb.append("- 岗位: ").append(job.getJobName());
        sb.append("（类型：").append(strategy.jobTypeName).append("）");
        if (job.getDepartment() != null) sb.append("（部门：").append(job.getDepartment()).append("）");
        sb.append("\n");
        sb.append("- 最低学历: ").append(job.getMinEducation()).append("\n");
        sb.append("- 偏好专业: ").append(job.getPreferredMajors() != null ? job.getPreferredMajors() : "不限").append("\n");
        sb.append("- 工作年限: ").append(job.getMinWorkYears()).append("-").append(job.getMaxWorkYears()).append(" 年\n");
        sb.append("- 必备技能: ").append(job.getMustHaveSkills() != null ? job.getMustHaveSkills() : "无").append("\n");
        sb.append("- 加分技能: ").append(job.getNiceToHaveSkills() != null ? job.getNiceToHaveSkills() : "无").append("\n");
        sb.append("- 年龄要求: ").append(job.getMinAge()).append("-").append(job.getMaxAge()).append(" 岁\n");

        sb.append("\n## HR 配置的评分权重\n\n");
        sb.append(String.format("- 学历权重: %.0f%%\n", job.getWeightEducation() * 100));
        sb.append(String.format("- 经验权重: %.0f%%\n", job.getWeightExperience() * 100));
        sb.append(String.format("- 技能权重: %.0f%%\n", job.getWeightSkills() * 100));
        sb.append(String.format("- 其他权重: %.0f%%\n", job.getWeightOther() * 100));
        sb.append("\n请严格按照以上权重进行评分，权重高的维度应更多影响最终得分。");

        // M8: 同时给出该岗位类型策略推荐的权重作为参考（仅作建议，实际以 HR 配置为准）
        if (strategy.defaultWeights != null && !strategy.defaultWeights.isEmpty()) {
            sb.append("\n\n## 该岗位类型的推荐权重（参考）\n\n");
            sb.append("以下是").append(strategy.jobTypeName).append("的策略推荐权重，可作为评分参考：\n");
            Double wEdu = strategy.defaultWeights.get("education");
            Double wExp = strategy.defaultWeights.get("experience");
            Double wSkill = strategy.defaultWeights.get("skills");
            Double wOther = strategy.defaultWeights.get("other");
            if (wEdu != null) sb.append(String.format("- 推荐学历权重: %.0f%%\n", wEdu * 100));
            if (wExp != null) sb.append(String.format("- 推荐经验权重: %.0f%%\n", wExp * 100));
            if (wSkill != null) sb.append(String.format("- 推荐技能权重: %.0f%%\n", wSkill * 100));
            if (wOther != null) sb.append(String.format("- 推荐其他权重: %.0f%%\n", wOther * 100));
            sb.append("注：HR 配置的权重优先，推荐权重仅在你判断各维度相对重要性时作为参考。");
        }

        if (job.getKeywords() != null && !job.getKeywords().trim().isEmpty()) {
            sb.append("\n\n## 岗位预设关键词\n\n");
            sb.append(job.getKeywords());
            sb.append("\n（以上关键词将同时做规则匹配，与你的AI语义评分并存）");
        }

        return sb.toString();
    }

    private String safeStr(JsonNode json, String field) {
        JsonNode node = json.get(field);
        if (node == null || node.isNull()) return null;
        return node.asText();
    }

    /**
     * 构建用于关键词匹配的文本（简历原文 + 技能 + 经历）
     */
    private String buildKeywordMatchText(Resume resume) {
        StringBuilder sb = new StringBuilder();
        if (resume.getRawText() != null) {
            sb.append(resume.getRawText());
        }
        sb.append(" ");
        if (resume.getSkills() != null) {
            sb.append(resume.getSkills());
        }
        sb.append(" ");
        if (resume.getWorkExperiences() != null) {
            sb.append(resume.getWorkExperiences());
        }
        sb.append(" ");
        if (resume.getSelfEvaluation() != null) {
            sb.append(resume.getSelfEvaluation());
        }
        return sb.toString();
    }
    
    // ==================== 文件验证方法 ====================
    
    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        
        // 验证文件大小
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小超过限制（最大10MB）");
        }
        
        // 验证文件类型
        String extension = getFileExtension(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension.toLowerCase())) {
            throw new IllegalArgumentException("不支持的文件类型: " + extension + "，允许的类型: " + ALLOWED_EXTENSIONS);
        }
    }

    private void validateFileData(byte[] content, String fileName) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (content.length > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小超过限制（最大10MB）");
        }
        String extension = getFileExtension(fileName);
        if (!ALLOWED_EXTENSIONS.contains(extension.toLowerCase())) {
            throw new IllegalArgumentException("不支持的文件类型: " + extension + "，允许的类型: " + ALLOWED_EXTENSIONS);
        }
    }
    
    private String getFileExtension(String fileName) {
        if (fileName == null || !fileName.contains(".")) {
            return "";
        }
        return fileName.substring(fileName.lastIndexOf(".") + 1);
    }
    
    private String sanitizeFileName(String fileName) {
        if (fileName == null) {
            return "unknown";
        }
        // 只保留字母、数字、点、下划线、连字符
        return fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
