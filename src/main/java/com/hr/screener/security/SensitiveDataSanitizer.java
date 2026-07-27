package com.hr.screener.security;

import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 敏感数据脱敏器 — 实现文档第 8 节"AI 不使用民族、婚育、宗教等敏感属性做评分"。
 *
 * <p>在简历文本送入 LLM 前调用 {@link #sanitizeResumeText(String)}，移除：
 * <ul>
 *   <li>民族 / 族裔</li>
 *   <li>婚姻状况 / 生育状况</li>
 *   <li>宗教信仰</li>
 *   <li>政治面貌（非岗位必需时）</li>
 *   <li>性别（除非岗位明确要求）</li>
 *   <li>年龄 / 出生年月（除非岗位明确要求）</li>
 *   <li>户籍 / 籍贯（除非岗位明确要求）</li>
 *   <li>身高 / 体重 / 健康状况</li>
 *   <li>证件号码</li>
 *   <li>照片 URL</li>
 * </ul>
 *
 * <p>移除方式：基于正则匹配"标签：值"或"标签 值"模式，将整行替换为 [已移除敏感属性]。
 * 保留学历、工作经历、技能等岗位相关属性。
 */
@Service
public class SensitiveDataSanitizer {

    /**
     * 敏感属性标签关键词（中文）。
     * 匹配模式：标签[:：]\s*值 或 标签 + 值。
     */
    private static final Set<String> SENSITIVE_LABELS = Set.of(
            "民族", "族裔", "族别",
            "婚姻", "婚否", "婚姻状况", "婚史",
            "生育", "生育状况", "子女", "孩子",
            "宗教", "信仰", "宗教信仰",
            "政治面貌", "党派",
            "性别", "出生性别",
            "年龄", "周岁", "岁数",
            "出生年月", "出生日期", "生日", "出生年",
            "户籍", "籍贯", "户口", "户口所在地", "出生地",
            "身高", "体重", "血型", "健康状况", "健康",
            "身份证", "身份证号", "证件号码", "护照号",
            "照片", "头像", "相片"
    );

    /**
     * 敏感属性标签关键词（英文）。
     */
    private static final Set<String> SENSITIVE_LABELS_EN = Set.of(
            "ethnic", "ethnicity", "race",
            "marital", "marriage", "spouse",
            "religion", "religious",
            "political", "party",
            "gender", "sex",
            "age", "birthday", "dob", "date_of_birth",
            "nationality", "hukou",
            "height", "weight", "blood_type", "health",
            "id_number", "id_card", "passport",
            "photo", "avatar", "picture"
    );

    /**
     * 敏感行正则：匹配"标签[:：] 值"或"标签 值"模式。
     * 例：民族：汉族 / 婚姻状况：未婚 / Gender: Male
     *
     * <p>注意：中文场景下 \b 单词边界不可靠（中文字符间不算单词边界），
     * 因此使用标签后接可选冒号和值的模式，不依赖 \b。
     */
    private static final Pattern SENSITIVE_LINE_PATTERN = Pattern.compile(
            "(?i)(?m)^.*(?:" + buildLabelAlternation() + ")\\s*[:：]\\s*.+$");

    /**
     * 构造标签 alternation（中英文合并），按长度降序避免短标签先匹配。
     */
    private static String buildLabelAlternation() {
        java.util.List<String> all = new java.util.ArrayList<>();
        all.addAll(SENSITIVE_LABELS);
        all.addAll(SENSITIVE_LABELS_EN);
        // 按长度降序排序，避免短标签先匹配（如"婚"先于"婚姻"）
        all.sort((a, b) -> Integer.compare(b.length(), a.length()));
        return String.join("|", all);
    }

    /**
     * 身份证号正则（18位或15位）。
     * 使用负向断言确保前后不是数字，避免匹配长数字串中的子串。
     */
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<!\\d)\\d{15}(?:\\d{2}[\\dXx])?(?!\\d)");

    /**
     * 手机号正则（11位，1开头）。
     * 使用负向断言避免中文标点导致的 \b 边界问题。
     */
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    /**
     * 邮箱正则。
     */
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    /**
     * 对简历文本进行脱敏处理，移除敏感属性。
     *
     * @param rawText 原始简历文本
     * @return 脱敏后的文本，敏感属性行被替换为 [已移除敏感属性]
     */
    public String sanitizeResumeText(String rawText) {
        if (rawText == null || rawText.isEmpty()) return rawText;

        String result = rawText;

        // 1. 移除敏感属性行（整行替换）
        result = SENSITIVE_LINE_PATTERN.matcher(result).replaceAll("[已移除敏感属性]");

        // 2. 移除身份证号
        result = ID_CARD_PATTERN.matcher(result).replaceAll("[已移除证件号]");

        // 3. 手机号脱敏（保留前3后4）
        result = PHONE_PATTERN.matcher(result).replaceAll(m -> {
            String p = m.group();
            return p.substring(0, 3) + "****" + p.substring(7);
        });

        // 4. 邮箱脱敏（保留首字符和域名）
        result = EMAIL_PATTERN.matcher(result).replaceAll(m -> {
            String e = m.group();
            int at = e.indexOf('@');
            if (at <= 1) return e;
            return e.charAt(0) + "***" + e.substring(at);
        });

        return result;
    }

    /**
     * 校验文本是否仍包含敏感属性（用于审计）。
     *
     * @return true 表示文本"干净"，可安全送入 LLM
     */
    public boolean isSafe(String text) {
        if (text == null || text.isEmpty()) return true;
        // 检查是否还有未脱敏的敏感标签行
        return !SENSITIVE_LINE_PATTERN.matcher(text).find()
                && !ID_CARD_PATTERN.matcher(text).find();
    }

    /**
     * 获取被移除的敏感属性列表（用于审计日志）。
     */
    public java.util.List<String> detectSensitiveAttributes(String text) {
        java.util.List<String> detected = new java.util.ArrayList<>();
        if (text == null || text.isEmpty()) return detected;

        for (String label : SENSITIVE_LABELS) {
            if (text.contains(label)) {
                detected.add(label);
            }
        }
        for (String label : SENSITIVE_LABELS_EN) {
            if (text.toLowerCase().contains(label.toLowerCase())) {
                detected.add(label);
            }
        }
        if (ID_CARD_PATTERN.matcher(text).find()) {
            detected.add("身份证号");
        }
        return detected;
    }
}
