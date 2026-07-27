package com.hr.screener.mail;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResumeAttachmentClassifierTest {

    private final ResumeAttachmentClassifier classifier = new ResumeAttachmentClassifier();

    @Test
    void rejectsProjectPlanEvenWhenItIsADocxAttachment() {
        String text = "任务甘特图网站 可行性分析与实行方案 项目背景 需求分析 系统架构 " +
                "项目经理负责开发计划、风险管理、功能模块和验收方案";

        var decision = classifier.classify(
                "任务甘特图网站_可行性分析与实行方案_V2.1.docx",
                "项目资料",
                text,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

        assertFalse(decision.isResume(), decision.reason());
    }

    @Test
    void acceptsResumeWithContactAndCareerSections() {
        String text = "张三 手机：13800138000 邮箱：zhangsan@example.com 求职意向：Java开发工程师 " +
                "教育经历：九江学院 本科 软件工程 工作经历：某科技公司 Java工程师 " +
                "专业技能：Java Spring PostgreSQL 项目经历：招聘管理系统";

        var decision = classifier.classify(
                "A2352-张三.pdf", "应聘Java工程师", text, "application/pdf");

        assertTrue(decision.isResume(), decision.reason());
    }

    @Test
    void rejectsEmptyOrUnreadableAttachmentWithoutCallingAi() {
        var decision = classifier.classify("扫描件.pdf", "附件", "   ", "application/pdf");
        assertFalse(decision.isResume(), decision.reason());
    }
}
