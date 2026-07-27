package com.hr.screener.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.entity.JobRequirement;
import com.hr.screener.entity.Resume;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 意向岗位分析服务
 *
 * 简历解析完成后，调用 LLM 分析候选人适合的岗位：
 * 1. 提取候选人简历中表达的求职意向
 * 2. 与租户下所有启用岗位做匹配评分
 * 3. 返回 Top3 推荐岗位及调剂建议
 */
@Slf4j
@Service
public class IntentAnalysisService {

    private final MultiLlmService llmService;
    private final JobRepository jobRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    public IntentAnalysisService(MultiLlmService llmService, JobRepository jobRepository) {
        this.llmService = llmService;
        this.jobRepository = jobRepository;
    }

    /**
     * 分析候选人意向岗位。
     *
     * @param resume   已解析的简历
     * @param provider LLM 提供商（可为 null，使用默认）
     * @return JSON 字符串，结构：
     *         { intentPosition, intentSummary, recommendedJobs[], redirectSuggestions[] }
     */
    public String analyzeIntent(Resume resume, String provider) throws Exception {
        // 取该租户下所有启用岗位
        Long tid = TenantContext.getTenantId();
        List<JobRequirement> jobs = (tid != null)
                ? jobRepository.findByTenantIdAndActiveTrue(tid)
                : jobRepository.findByActiveTrue();

        StringBuilder jobList = new StringBuilder();
        for (JobRequirement job : jobs) {
            jobList.append("- ID=").append(job.getId())
                    .append(" 岗位:").append(job.getJobName());
            if (job.getDepartment() != null) jobList.append(" 部门:").append(job.getDepartment());
            if (job.getMustHaveSkills() != null) jobList.append(" 必备技能:").append(job.getMustHaveSkills());
            if (job.getMinEducation() != null) jobList.append(" 最低学历:").append(job.getMinEducation());
            if (job.getMinWorkYears() != job.getMaxWorkYears()) {
                jobList.append(" 年限:").append(job.getMinWorkYears()).append("-").append(job.getMaxWorkYears());
            }
            jobList.append("\n");
        }

        String systemPrompt = """
                你是资深招聘顾问。根据候选人简历，分析其求职意向并匹配岗位。
                请输出严格 JSON：
                {
                  "intentPosition": "求职意向（从简历提取，无则填'未明确'）",
                  "intentSummary": "意向分析（1-2句）",
                  "recommendedJobs": [
                    {"jobName":"岗位名","department":"部门","score":0-100,"reason":"匹配理由"}
                  ],
                  "redirectSuggestions": [
                    {"jobName":"岗位名","department":"部门","reason":"调剂理由"}
                  ]
                }
                要求：
                1. recommendedJobs 取与候选人最匹配的前3个岗位（从给定岗位列表中选），按 score 降序。
                2. redirectSuggestions 为调剂建议——当候选人的经验更适合其他岗位时给出（可为空数组）。
                3. 只输出 JSON，不要其他文字。
                """;

        StringBuilder userMsg = new StringBuilder();
        userMsg.append("## 候选人简历\n");
        userMsg.append("- 姓名: ").append(resume.getCandidateName()).append("\n");
        userMsg.append("- 学历: ").append(resume.getEducation()).append("\n");
        userMsg.append("- 专业: ").append(resume.getMajor()).append("\n");
        userMsg.append("- 工作年限: ").append(resume.getWorkYears()).append(" 年\n");
        userMsg.append("- 技能: ").append(resume.getSkills() != null ? resume.getSkills() : "无").append("\n");
        if (resume.getWorkExperiences() != null && !resume.getWorkExperiences().equals("[]")) {
            userMsg.append("- 工作经历: ").append(resume.getWorkExperiences()).append("\n");
        }
        if (resume.getSelfEvaluation() != null) {
            userMsg.append("- 自我评价: ").append(resume.getSelfEvaluation()).append("\n");
        }
        if (resume.getRawText() != null) {
            String rt = resume.getRawText();
            if (rt.length() > 2000) rt = rt.substring(0, 2000);
            userMsg.append("\n## 简历原文（节选）\n").append(rt).append("\n");
        }

        userMsg.append("\n## 当前租户在招岗位列表\n");
        if (jobList.length() == 0) {
            userMsg.append("（暂无在招岗位）\n");
        } else {
            userMsg.append(jobList);
        }

        JsonNode json;
        if (provider != null && !provider.isEmpty()) {
            json = llmService.chatForJson(provider, systemPrompt, userMsg.toString());
        } else {
            json = llmService.chatForJson(systemPrompt, userMsg.toString());
        }

        return mapper.writeValueAsString(json);
    }
}
