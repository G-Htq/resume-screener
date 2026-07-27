package com.hr.screener.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 敏感数据脱敏器测试 — 验证 AI 偏见防护功能（文档第 8 节）。
 */
class SensitiveDataSanitizerTest {

    private SensitiveDataSanitizer sanitizer;

    @BeforeEach
    void setUp() {
        sanitizer = new SensitiveDataSanitizer();
    }

    @Test
    @DisplayName("移除民族/婚育/宗教等敏感属性行")
    void removesSensitiveAttributeLines() {
        String resume = """
                姓名：张三
                性别：男
                民族：汉族
                婚姻状况：未婚
                宗教信仰：无
                政治面貌：群众
                学历：本科
                工作经历：5年Java开发
                """;

        String sanitized = sanitizer.sanitizeResumeText(resume);

        // 敏感属性行应被替换
        assertFalse(sanitized.contains("汉族"), "民族信息应被移除");
        assertFalse(sanitized.contains("未婚"), "婚姻信息应被移除");
        assertFalse(sanitized.contains("男"), "性别应被移除");
        // 保留岗位相关属性
        assertTrue(sanitized.contains("本科"), "学历应保留");
        assertTrue(sanitized.contains("5年Java开发"), "工作经历应保留");
        assertTrue(sanitized.contains("张三"), "姓名应保留");
    }

    @Test
    @DisplayName("移除身份证号")
    void removesIdCardNumbers() {
        // 分行测试：身份证号行会被整行替换；手机号在独立行中被脱敏
        String text = """
                身份证号：110101199001011234
                联系方式：13800138000
                """;
        String sanitized = sanitizer.sanitizeResumeText(text);
        assertFalse(sanitized.contains("110101199001011234"), "身份证号应被移除");
        // 身份证号行被整行替换为 [已移除敏感属性]
        assertTrue(sanitized.contains("[已移除敏感属性]"));
        // 手机号在独立行中被脱敏（前3后4）
        assertTrue(sanitized.contains("138****8000"), "手机号应保留前3后4");
    }

    @Test
    @DisplayName("手机号脱敏保留前3后4")
    void masksPhoneNumbers() {
        String text = "联系电话 13912345678，备用 13800138000";
        String sanitized = sanitizer.sanitizeResumeText(text);
        assertFalse(sanitized.contains("13912345678"));
        assertTrue(sanitized.contains("139****5678"));
        assertTrue(sanitized.contains("138****8000"));
    }

    @Test
    @DisplayName("邮箱脱敏保留首字符和域名")
    void masksEmails() {
        String text = "邮箱：zhangsan@example.com，备用：lisi@test.org";
        String sanitized = sanitizer.sanitizeResumeText(text);
        assertFalse(sanitized.contains("zhangsan@example.com"));
        assertTrue(sanitized.contains("z***@example.com"));
        assertTrue(sanitized.contains("l***@test.org"));
    }

    @Test
    @DisplayName("英文标签也能被识别和移除")
    void removesEnglishSensitiveLabels() {
        String text = """
                Name: John
                Gender: Male
                Age: 30
                Email: john@example.com
                Education: Bachelor
                """;

        String sanitized = sanitizer.sanitizeResumeText(text);
        assertFalse(sanitized.contains("Male"), "Gender 行应被移除");
        assertFalse(sanitized.contains("john@example.com"), "邮箱应被脱敏");
        assertTrue(sanitized.contains("Bachelor"), "学历应保留");
        assertTrue(sanitized.contains("j***@example.com"), "邮箱脱敏后应保留首字符");
    }

    @Test
    @DisplayName("isSafe 检测脱敏后文本是否安全")
    void isSafeDetectsSanitizedText() {
        String unsafe = "民族：汉族\n身份证号：110101199001011234";
        assertFalse(sanitizer.isSafe(unsafe));

        String safe = "姓名：张三\n学历：本科\n工作经历：5年Java开发";
        assertTrue(sanitizer.isSafe(safe));
    }

    @Test
    @DisplayName("空值和短文本安全处理")
    void handlesNullAndEmpty() {
        assertNull(sanitizer.sanitizeResumeText(null));
        assertEquals("", sanitizer.sanitizeResumeText(""));
        assertEquals("短", sanitizer.sanitizeResumeText("短"));
    }

    @Test
    @DisplayName("检测敏感属性列表用于审计")
    void detectsSensitiveAttributesForAudit() {
        String text = "民族：汉族\n性别：男\n身份证号：110101199001011234";
        var detected = sanitizer.detectSensitiveAttributes(text);
        assertTrue(detected.contains("民族"));
        assertTrue(detected.contains("性别"));
        assertTrue(detected.contains("身份证号"));
    }
}
