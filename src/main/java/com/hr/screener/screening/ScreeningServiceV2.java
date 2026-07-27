package com.hr.screener.screening;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.ResumeV2;
import com.hr.screener.candidate.ResumeV2Repository;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.security.SensitiveDataSanitizer;
import com.hr.screener.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 智能筛选服务（V2）— 规则版本 + 分项评分 + 证据/风险 + 人工复核。
 *
 * <p>核心能力：
 * <ul>
 *   <li>规则集绑定：先按 positionId 查 PUBLISHED 规则，回退到通用规则，再回退到内置默认</li>
 *   <li>幂等：同 (resume_v2_id, position_id, rule_set_version) 已存在则直接返回</li>
 *   <li>分项评分：education/experience/skills/other 各 0-100</li>
 *   <li>加权总分：按规则权重计算 total_score</li>
 *   <li>证据/风险：以 JSON 数组形式存储每项评分的事实依据和潜在风险</li>
 *   <li>结果可复现：保留 rule_set_id + rule_set_version + llm_provider + llm_request_hash + raw_llm_response</li>
 *   <li>状态机推进：若 candidate_position_id 已知且当前 stage=SCREENING，则推进到 SCREENED</li>
 * </ul>
 *
 * <p>LLM 调用通过 {@link #callLlm(String, String, String)} 模板方法，便于测试覆写。
 */
@Service
public class ScreeningServiceV2 {

    private static final Logger log = LoggerFactory.getLogger(ScreeningServiceV2.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 默认规则权重（无规则集时使用） */
    static final double DEFAULT_W_EDU = 0.20;
    static final double DEFAULT_W_EXP = 0.30;
    static final double DEFAULT_W_SKILL = 0.40;
    static final double DEFAULT_W_OTHER = 0.10;

    /** SHORTLIST 阈值 */
    static final int SHORTLIST_THRESHOLD = 75;
    /** 推荐等级阈值 */
    static final int STRONG_RECOMMEND_THRESHOLD = 90;
    static final int RECOMMEND_THRESHOLD = 75;
    static final int PENDING_THRESHOLD = 60;

    private final ScreeningResultV2Repository results;
    private final ScreeningRuleSetRepository ruleSets;
    private final ResumeV2Repository resumes;
    private final CandidatePositionRepository candidatePositions;
    private final SensitiveDataSanitizer sanitizer;
    private final MultiLlmService multiLlmService;

    @Autowired
    public ScreeningServiceV2(ScreeningResultV2Repository results,
                              ScreeningRuleSetRepository ruleSets,
                              ResumeV2Repository resumes,
                              CandidatePositionRepository candidatePositions,
                              SensitiveDataSanitizer sanitizer,
                              MultiLlmService multiLlmService) {
        this.results = results;
        this.ruleSets = ruleSets;
        this.resumes = resumes;
        this.candidatePositions = candidatePositions;
        this.sanitizer = sanitizer;
        this.multiLlmService = multiLlmService;
    }

    /**
     * 仅为不启动 Spring 的旧单元测试保留；生产 Bean 始终使用注入 MultiLlmService 的构造器。
     */
    ScreeningServiceV2(ScreeningResultV2Repository results,
                       ScreeningRuleSetRepository ruleSets,
                       ResumeV2Repository resumes,
                       CandidatePositionRepository candidatePositions,
                       SensitiveDataSanitizer sanitizer) {
        this(results, ruleSets, resumes, candidatePositions, sanitizer, null);
    }

    /**
     * 执行筛选（主入口）。
     *
     * @param resumeV2Id   简历 ID
     * @param positionId   岗位 ID（可空：通用筛选）
     * @param llmProvider  LLM 提供商（可空：使用默认）
     * @return 筛选结果
     */
    @Transactional
    public ScreeningResultV2 screen(Long resumeV2Id, Long positionId, String llmProvider) {
        Long tenantId = requireTenant();
        ResumeV2 resume = resumes.findByIdAndTenantId(resumeV2Id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在: " + resumeV2Id));
        if (!"PARSED".equals(resume.getParseStatus())) {
            throw new IllegalStateException("简历未解析完成，当前状态=" + resume.getParseStatus());
        }

        ScreeningRuleSet ruleSet = resolveRuleSet(tenantId, positionId);
        Integer ruleSetVersion = ruleSet == null ? null : ruleSet.getVersion();
        Long ruleSetId = ruleSet == null ? null : ruleSet.getId();

        // 幂等：同 rule_set_version 已存在则直接返回（不重复调 LLM）
        Optional<ScreeningResultV2> existing = results.findByTenantIdAndResumeV2IdAndPositionIdAndRuleSetVersion(
                tenantId, resumeV2Id, positionId, ruleSetVersion);
        if (existing.isPresent()) {
            log.info("筛选结果已存在（幂等返回）：resumeV2Id={}, positionId={}, ruleSetVersion={}",
                    resumeV2Id, positionId, ruleSetVersion);
            return existing.get();
        }

        // 构造 prompt
        String prompt = buildPrompt(resume, ruleSet);
        String requestHash = sha256(prompt);

        // 调用 LLM（可被子类/测试覆写）
        String llmResponse = callLlm(llmProvider, buildSystemPrompt(ruleSet), prompt);

        // 解析 LLM 响应并写入结果
        ScreeningResultV2 result = applyLlmResult(
                tenantId, resumeV2Id, positionId, ruleSetId, ruleSetVersion,
                llmProvider, requestHash, llmResponse, resume, ruleSet);
        return results.save(result);
    }

    /**
     * 应用 LLM 响应到结果对象（包级别可见，便于测试直接调用，绕过真实 LLM）。
     */
    ScreeningResultV2 applyLlmResult(Long tenantId,
                                     Long resumeV2Id,
                                     Long positionId,
                                     Long ruleSetId,
                                     Integer ruleSetVersion,
                                     String llmProvider,
                                     String requestHash,
                                     String llmResponse,
                                     ResumeV2 resume,
                                     ScreeningRuleSet ruleSet) {
        ParsedLlmResult parsed = parseLlmResponse(llmResponse);

        // 权重
        double wEdu = ruleSet != null && ruleSet.getWeightEducation() != null ? ruleSet.getWeightEducation() : DEFAULT_W_EDU;
        double wExp = ruleSet != null && ruleSet.getWeightExperience() != null ? ruleSet.getWeightExperience() : DEFAULT_W_EXP;
        double wSkill = ruleSet != null && ruleSet.getWeightSkills() != null ? ruleSet.getWeightSkills() : DEFAULT_W_SKILL;
        double wOther = ruleSet != null && ruleSet.getWeightOther() != null ? ruleSet.getWeightOther() : DEFAULT_W_OTHER;

        int totalScore = Math.round(
                (float) (parsed.educationScore * wEdu
                        + parsed.experienceScore * wExp
                        + parsed.skillsScore * wSkill
                        + parsed.otherScore * wOther));

        String recommendation = classifyRecommendation(totalScore);

        // 关键词匹配
        KeywordMatch km = matchKeywords(resume, ruleSet);

        ScreeningResultV2 result = new ScreeningResultV2();
        result.setResumeV2Id(resumeV2Id);
        result.setPositionId(positionId);
        result.setRuleSetId(ruleSetId);
        result.setRuleSetVersion(ruleSetVersion);
        result.setLlmProvider(llmProvider);
        result.setLlmRequestHash(requestHash);
        result.setRawLlmResponse(llmResponse);
        result.setEducationScore(parsed.educationScore);
        result.setExperienceScore(parsed.experienceScore);
        result.setSkillsScore(parsed.skillsScore);
        result.setOtherScore(parsed.otherScore);
        result.setTotalScore(totalScore);
        result.setRecommendation(recommendation);
        result.setMatchedSkills(parsed.matchedSkills);
        result.setMissingSkills(parsed.missingSkills);
        result.setEvidence(parsed.evidence);
        result.setRisks(parsed.risks);
        result.setKeywordMatch(km.matchDetail);
        result.setKeywordScore(km.score);
        result.setHighlights(parsed.highlights);
        result.setConcerns(parsed.concerns);
        result.setSummary(parsed.summary);
        result.setReviewStatus("AUTO");
        result.setVersion(0);
        return result;
    }

    /**
     * 推进 candidate_position.stage: SCREENING -> SCREENED。
     * 在 screen() 之后由调用方传入 candidatePositionId 时调用。
     */
    @Transactional
    public ScreeningResultV2 screenForCandidatePosition(Long candidatePositionId, String llmProvider) {
        Long tenantId = requireTenant();
        CandidatePosition cp = candidatePositions.findByIdAndTenantId(candidatePositionId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("候选人岗位记录不存在: " + candidatePositionId));
        if (cp.getResumeV2Id() == null) {
            throw new IllegalStateException("候选人岗位记录缺少 resume_v2_id: " + candidatePositionId);
        }
        if (cp.getPositionId() == null) {
            throw new IllegalStateException("候选人岗位记录缺少 position_id: " + candidatePositionId);
        }

        ScreeningResultV2 result = screen(cp.getResumeV2Id(), cp.getPositionId(), llmProvider);
        result.setCandidatePositionId(candidatePositionId);
        results.save(result);

        // 推进 stage: SCREENING -> SCREENED
        if ("SCREENING".equals(cp.getStage())) {
            cp.setStage("SCREENED");
            cp.setVersion(cp.getVersion() + 1);
            candidatePositions.save(cp);
        }
        return result;
    }

    /**
     * 列出某岗位下的 SHORTLIST 候选（total_score >= 75 且未被拒绝）。
     */
    @Transactional(readOnly = true)
    public List<ScreeningResultV2> listShortlist(Long positionId) {
        Long tenantId = requireTenant();
        return results.findByTenantIdAndPositionIdWithMinScore(tenantId, positionId, SHORTLIST_THRESHOLD);
    }

    @Transactional(readOnly = true)
    public List<ScreeningResultV2> listByResume(Long resumeV2Id) {
        Long tenantId = requireTenant();
        return results.findByTenantIdAndResumeV2Id(tenantId, resumeV2Id);
    }

    @Transactional(readOnly = true)
    public List<ScreeningResultV2> listByPosition(Long positionId) {
        Long tenantId = requireTenant();
        return results.findByTenantIdAndPositionId(tenantId, positionId);
    }

    @Transactional(readOnly = true)
    public Optional<ScreeningResultV2> findById(Long id) {
        Long tenantId = requireTenant();
        return results.findByIdAndTenantId(id, tenantId);
    }

    // ===== 内部方法 =====

    ScreeningRuleSet resolveRuleSet(Long tenantId, Long positionId) {
        if (positionId != null) {
            Optional<ScreeningRuleSet> pos = ruleSets.findActivePublishedByPosition(tenantId, positionId);
            if (pos.isPresent()) return pos.get();
        }
        // 回退到通用规则
        List<ScreeningRuleSet> generic = ruleSets.findByTenantIdAndPositionIdIsNullAndStatusOrderByVersionDesc(
                tenantId, "PUBLISHED");
        return generic.isEmpty() ? null : generic.get(0);
    }

    String buildSystemPrompt(ScreeningRuleSet ruleSet) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是资深 HR 简历筛选助手。根据岗位规则对候选人简历进行评分。");
        sb.append("\n评分维度：education(学历)、experience(经验)、skills(技能)、other(其他，含稳定性/沟通/意向等)。");
        sb.append("\n每项评分 0-100。返回 JSON：");
        sb.append("\n{");
        sb.append("\"education_score\":int,\"experience_score\":int,\"skills_score\":int,\"other_score\":int,");
        sb.append("\"matched_skills\":\"技能1,技能2\",\"missing_skills\":\"技能3\",");
        sb.append("\"highlights\":\"亮点\",\"concerns\":\"顾虑\",\"summary\":\"一句话总结\",");
        sb.append("\"evidence\":[{\"dimension\":\"education\",\"fact\":\"本科 985\",\"score\":90}],");
        sb.append("\"risks\":[{\"level\":\"HIGH\",\"desc\":\"工作年限不足\"}]");
        sb.append("}");
        if (ruleSet != null) {
            sb.append("\n\n岗位规则：");
            sb.append("\n最低学历=").append(ruleSet.getMinEducation());
            sb.append("\n偏好专业=").append(ruleSet.getPreferredMajors());
            sb.append("\n工作年限=").append(ruleSet.getMinWorkYears()).append("-").append(ruleSet.getMaxWorkYears());
            sb.append("\n必备技能=").append(ruleSet.getMustHaveSkills());
            sb.append("\n加分技能=").append(ruleSet.getNiceToHaveSkills());
            sb.append("\n关键词=").append(ruleSet.getKeywords());
            sb.append("\n权重 edu=").append(ruleSet.getWeightEducation())
              .append(" exp=").append(ruleSet.getWeightExperience())
              .append(" skill=").append(ruleSet.getWeightSkills())
              .append(" other=").append(ruleSet.getWeightOther());
        }
        return sb.toString();
    }

    String buildPrompt(ResumeV2 resume, ScreeningRuleSet ruleSet) {
        StringBuilder sb = new StringBuilder();
        sb.append("简历：");
        sb.append("\n姓名=").append(safe(resume.getExtractedName()));
        sb.append("\n学历=").append(safe(resume.getExtractedEducation()));
        sb.append("\n工作年限=").append(safe(resume.getExtractedWorkYears()));
        sb.append("\n技能=").append(safe(resume.getExtractedSkills()));
        sb.append("\n自我评价=").append(safe(resume.getSelfEvaluation()));
        sb.append("\n\n原始文本（截断）：");
        String raw = resume.getRawText();
        // 脱敏敏感数据：移除民族、婚育、宗教、证件号等敏感属性，防止 AI 偏见
        raw = sanitizer.sanitizeResumeText(raw);
        if (raw != null && raw.length() > 6000) raw = raw.substring(0, 6000);
        sb.append(raw);
        return sb.toString();
    }

    /**
     * 调用 LLM（可被测试覆写）。
     */
    protected String callLlm(String provider, String systemPrompt, String userPrompt) {
        if (multiLlmService == null) {
            throw new IllegalStateException("MultiLlmService 未注入");
        }
        try {
            JsonNode response = provider == null || provider.isBlank()
                    ? multiLlmService.chatForJson(systemPrompt, userPrompt)
                    : multiLlmService.chatForJson(provider, systemPrompt, userPrompt);
            return response.toString();
        } catch (IOException e) {
            throw new IllegalStateException("LLM 调用失败: " + e.getMessage(), e);
        }
    }

    ParsedLlmResult parseLlmResponse(String llmResponse) {
        ParsedLlmResult r = new ParsedLlmResult();
        try {
            JsonNode root = JSON.readTree(llmResponse);
            r.educationScore = clampScore(root.path("education_score").asInt(0));
            r.experienceScore = clampScore(root.path("experience_score").asInt(0));
            r.skillsScore = clampScore(root.path("skills_score").asInt(0));
            r.otherScore = clampScore(root.path("other_score").asInt(0));
            r.matchedSkills = root.path("matched_skills").asText(null);
            r.missingSkills = root.path("missing_skills").asText(null);
            r.highlights = root.path("highlights").asText(null);
            r.concerns = root.path("concerns").asText(null);
            r.summary = root.path("summary").asText(null);
            r.evidence = prettyJson(root.path("evidence"));
            r.risks = prettyJson(root.path("risks"));
        } catch (Exception e) {
            log.warn("LLM 响应解析失败，使用默认评分: {}", e.getMessage());
        }
        return r;
    }

    private static String prettyJson(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node instanceof ArrayNode) {
            return node.toString();
        }
        return node.toString();
    }

    private static int clampScore(int s) {
        if (s < 0) return 0;
        if (s > 100) return 100;
        return s;
    }

    String classifyRecommendation(int totalScore) {
        if (totalScore >= STRONG_RECOMMEND_THRESHOLD) return "STRONG_RECOMMEND";
        if (totalScore >= RECOMMEND_THRESHOLD) return "RECOMMEND";
        if (totalScore >= PENDING_THRESHOLD) return "PENDING";
        return "NOT_RECOMMEND";
    }

    KeywordMatch matchKeywords(ResumeV2 resume, ScreeningRuleSet ruleSet) {
        KeywordMatch km = new KeywordMatch();
        if (ruleSet == null) return km;

        Set<String> mustHave = splitCsv(ruleSet.getMustHaveSkills());
        Set<String> keywords = splitCsv(ruleSet.getKeywords());
        Set<String> all = new HashSet<>(mustHave);
        all.addAll(keywords);
        if (all.isEmpty()) return km;

        String skills = safe(resume.getExtractedSkills()).toLowerCase();
        String raw = safe(resume.getRawText()).toLowerCase();
        List<String> hit = new ArrayList<>();
        List<String> miss = new ArrayList<>();
        for (String kw : all) {
            String low = kw.toLowerCase();
            if (skills.contains(low) || raw.contains(low)) {
                hit.add(kw);
            } else {
                miss.add(kw);
            }
        }
        km.score = all.isEmpty() ? 0 : (int) Math.round(hit.size() * 100.0 / all.size());
        km.matchDetail = hit.stream().map(k -> k + "✓").collect(Collectors.joining(","))
                + (miss.isEmpty() ? "" : "," + miss.stream().map(k -> k + "✗").collect(Collectors.joining(",")));
        return km;
    }

    private static Set<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank()) return new HashSet<>();
        return Arrays.stream(csv.split("[,，;；]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static String safe(Object o) {
        return o == null ? "" : o.toString();
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "hash-error";
        }
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    // ===== 内部数据类 =====

    static class ParsedLlmResult {
        int educationScore = 0;
        int experienceScore = 0;
        int skillsScore = 0;
        int otherScore = 0;
        String matchedSkills;
        String missingSkills;
        String highlights;
        String concerns;
        String summary;
        String evidence;
        String risks;
    }

    static class KeywordMatch {
        int score = 0;
        String matchDetail = "";
    }
}
