package com.hr.screener.mail;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cheap, deterministic pre-filter used before a mail attachment is persisted
 * as a resume or sent to an LLM. Ambiguous documents are rejected and remain
 * visible in the import log for manual review.
 */
@Component
public class ResumeAttachmentClassifier {

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?86[- ]?)?1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", Pattern.CASE_INSENSITIVE);
    private static final List<String> RESUME_FILE_HINTS = List.of("简历", "履历", "resume", "curriculum", "cv");
    private static final List<List<String>> RESUME_SECTIONS = List.of(
            List.of("求职意向", "应聘岗位", "目标岗位", "职业目标"),
            List.of("教育经历", "教育背景", "毕业院校", "最高学历"),
            List.of("工作经历", "工作经验", "任职经历", "实习经历"),
            List.of("专业技能", "技能特长", "技术栈", "职业技能"),
            List.of("项目经历", "项目经验"),
            List.of("自我评价", "个人评价", "个人优势"),
            List.of("姓名", "性别", "出生年月", "年龄")
    );

    public Decision classify(String fileName, String subject, String text, String detectedMimeType) {
        String normalizedText = normalize(text);
        String context = ((fileName == null ? "" : fileName) + " " +
                (subject == null ? "" : subject)).toLowerCase(Locale.ROOT);
        boolean hasResumeHint = RESUME_FILE_HINTS.stream().anyMatch(context::contains);
        boolean hasContact = PHONE.matcher(normalizedText).find() || EMAIL.matcher(normalizedText).find();
        int sectionCount = 0;
        for (List<String> alternatives : RESUME_SECTIONS) {
            if (alternatives.stream().anyMatch(normalizedText::contains)) {
                sectionCount++;
            }
        }
        int score = (hasContact ? 3 : 0) + sectionCount + (hasResumeHint ? 2 : 0);

        // 宽松但不“只看长度”：至少包含一个简历信号才放行。
        // 英文简历通常有邮箱/手机号，扫描件通常文件名或主题含 resume/cv/简历；
        // 纯合同、发票、说明文即使很长但无任何信号，进入人工复核而不是消耗 LLM。
        if (hasResumeHint || hasContact || sectionCount > 0) {
            String reason = normalizedText.length() >= 60
                    ? "含简历信号且文本足够，交 LLM 解析判定"
                    : "文本过短但含简历信号（可能是扫描件），交 LLM 解析判定";
            return new Decision(true, reason, score);
        }
        return new Decision(false, "未检测到文件名/主题、联系方式或简历栏目等简历信号", score);
    }

    private String normalize(String text) {
        if (text == null) return "";
        return text.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    public record Decision(boolean isResume, String reason, int score) {}
}
