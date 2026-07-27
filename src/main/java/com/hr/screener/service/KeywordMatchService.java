package com.hr.screener.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 关键词匹配服务
 *
 * 职责：根据岗位预设的关键词列表，在简历文本中做命中检测，
 * 输出关键词匹配度和命中明细。与AI语义评分并存，提供可解释的规则匹配维度。
 *
 * 集成说明：本服务为无状态工具类，可被 ScreeningService 或外部智能体调用。
 */
@Slf4j
@Service
public class KeywordMatchService {

    /**
     * 执行关键词匹配
     *
     * @param resumeText 简历原始文本（或解析后的技能+经历文本）
     * @param keywordsStr 岗位预设关键词（逗号分隔，如 "Java,Python,数据分析"）
     * @return 匹配结果
     */
    public KeywordMatchResult match(String resumeText, String keywordsStr) {
        KeywordMatchResult result = new KeywordMatchResult();

        if (keywordsStr == null || keywordsStr.trim().isEmpty()) {
            result.totalCount = 0;
            result.matchedCount = 0;
            result.score = 0;
            result.details = "";
            result.matchedList = Collections.emptyList();
            result.missedList = Collections.emptyList();
            return result;
        }

        // 解析关键词列表，去重、去空
        List<String> keywords = parseKeywords(keywordsStr);
        result.totalCount = keywords.size();

        if (resumeText == null || resumeText.trim().isEmpty()) {
            result.matchedCount = 0;
            result.score = 0;
            result.details = buildDetails(keywords, Collections.emptySet());
            result.matchedList = Collections.emptyList();
            result.missedList = keywords;
            return result;
        }

        // 统一转小写做匹配（中文不区分大小写，英文统一小写）
        String lowerText = resumeText.toLowerCase();

        Set<String> matched = new LinkedHashSet<>();
        List<String> missed = new ArrayList<>();

        for (String keyword : keywords) {
            String lowerKeyword = keyword.trim().toLowerCase();
            if (lowerKeyword.isEmpty()) continue;

            if (lowerText.contains(lowerKeyword)) {
                matched.add(keyword.trim());
            } else {
                missed.add(keyword.trim());
            }
        }

        result.matchedCount = matched.size();
        result.score = result.totalCount > 0
                ? (int) Math.round((double) matched.size() / result.totalCount * 100)
                : 0;
        result.details = buildDetails(keywords, matched);
        result.matchedList = new ArrayList<>(matched);
        result.missedList = missed;

        log.info("关键词匹配完成: 总数={}, 命中={}, 匹配度={}%",
                result.totalCount, result.matchedCount, result.score);

        return result;
    }

    private List<String> parseKeywords(String keywordsStr) {
        String[] parts = keywordsStr.split("[,，;；]");
        List<String> keywords = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !keywords.contains(trimmed)) {
                keywords.add(trimmed);
            }
        }
        return keywords;
    }

    /**
     * 构建命中明细字符串
     * 格式：Java✓,Python✓,数据分析✗
     */
    private String buildDetails(List<String> keywords, Set<String> matched) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keywords.size(); i++) {
            if (i > 0) sb.append(", ");
            String kw = keywords.get(i);
            sb.append(kw);
            sb.append(matched.contains(kw) ? "✓" : "✗");
        }
        return sb.toString();
    }

    /**
     * 关键词匹配结果
     */
    public static class KeywordMatchResult {
        /** 关键词总数 */
        public int totalCount;
        /** 命中数 */
        public int matchedCount;
        /** 匹配度 0-100 */
        public int score;
        /** 明细字符串 "Java✓,Python✗" */
        public String details;
        /** 命中的关键词列表 */
        public List<String> matchedList;
        /** 未命中的关键词列表 */
        public List<String> missedList;
    }
}
