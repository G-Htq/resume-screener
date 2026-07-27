package com.hr.screener.service;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 岗位类型策略服务
 *
 * 不同岗位类型的AI分析重点不同：
 * - 技术岗：技能权重高，看技术栈匹配度、项目经验
 * - 销售岗：业绩和客户资源权重高，看销售经验、行业人脉
 * - 管理岗：管理经验和领导力权重高，看团队规模、管理年限
 * - 行政岗：细致和稳定权重高，看文书能力、协调经验
 * - 医疗岗：执业资质权重高，看证书、临床经验
 * - 财务岗：专业资质和严谨度权重高，看证书、财务经验
 *
 * 集成说明：ScreeningService 根据岗位类型获取对应的策略，
 * 动态调整评分维度和AI prompt，实现差异化分析。
 */
@Service
public class JobTypeStrategyService {

    /**
     * 岗位类型定义
     */
    public static final String TYPE_TECH = "TECH";
    public static final String TYPE_SALES = "SALES";
    public static final String TYPE_MANAGEMENT = "MANAGEMENT";
    public static final String TYPE_ADMIN = "ADMIN";
    public static final String TYPE_MEDICAL = "MEDICAL";
    public static final String TYPE_FINANCE = "FINANCE";
    public static final String TYPE_OTHER = "OTHER";

    /**
     * 获取所有岗位类型及中文名称
     */
    public List<Map<String, String>> getAllJobTypes() {
        return List.of(
                Map.of("code", TYPE_TECH, "name", "技术岗"),
                Map.of("code", TYPE_SALES, "name", "销售岗"),
                Map.of("code", TYPE_MANAGEMENT, "name", "管理岗"),
                Map.of("code", TYPE_ADMIN, "name", "行政岗"),
                Map.of("code", TYPE_MEDICAL, "name", "医疗岗"),
                Map.of("code", TYPE_FINANCE, "name", "财务岗"),
                Map.of("code", TYPE_OTHER, "name", "其他")
        );
    }

    /**
     * 获取岗位类型的分析策略
     */
    public JobTypeStrategy getStrategy(String jobType) {
        if (jobType == null) jobType = TYPE_OTHER;

        return switch (jobType.toUpperCase()) {
            case TYPE_TECH -> techStrategy();
            case TYPE_SALES -> salesStrategy();
            case TYPE_MANAGEMENT -> managementStrategy();
            case TYPE_ADMIN -> adminStrategy();
            case TYPE_MEDICAL -> medicalStrategy();
            case TYPE_FINANCE -> financeStrategy();
            default -> defaultStrategy();
        };
    }

    // ==================== 各岗位类型策略 ====================

    private JobTypeStrategy techStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "技术岗";
        s.analysisFocus = "技术栈匹配度、项目经验深度、架构能力、代码质量意识";
        s.defaultWeights = Map.of(
                "education", 0.15,
                "experience", 0.30,
                "skills", 0.45,
                "other", 0.10
        );
        s.analysisDimensions = List.of(
                "技术技能匹配（核心技能是否具备，深度是否足够）",
                "项目经验（是否有相关领域的实战项目，规模和复杂度）",
                "技术成长性（是否跟进新技术，学习能力强不强）",
                "工程素养（代码规范、测试意识、文档习惯）"
        );
        s.extraPrompt = "重点关注技术栈的匹配度和项目经验的深度。" +
                "区分必备技能（不满足直接不推荐）和加分技能（有则加分）。" +
                "注意判断简历中的技术描述是否真实（如只提名词但无项目佐证的可能存在夸大）。";
        return s;
    }

    private JobTypeStrategy salesStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "销售岗";
        s.analysisFocus = "销售业绩、客户资源、行业经验、沟通谈判能力";
        s.defaultWeights = Map.of(
                "education", 0.10,
                "experience", 0.35,
                "skills", 0.30,
                "other", 0.25  // 业绩和客户资源放在other维度
        );
        s.analysisDimensions = List.of(
                "销售业绩（是否有量化业绩数据，如销售额、完成率、排名）",
                "客户资源（是否有行业客户积累，客户类型是否匹配）",
                "销售技能（客户开发、商务谈判、关系维护、方案呈现）",
                "行业经验（是否在相关行业做过销售，了解行业特点）"
        );
        s.extraPrompt = "重点关注量化业绩数据（销售额、完成率、客户数量等）。" +
                "有具体数字的优先推荐，只有定性描述无数据的降级处理。" +
                "注意客户群体是否与公司目标客户一致。" +
                "评估沟通表达能力和抗压性（从简历描述的语气和经历间接判断）。";
        return s;
    }

    private JobTypeStrategy managementStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "管理岗";
        s.analysisFocus = "管理经验、团队规模、决策能力、业务理解";
        s.defaultWeights = Map.of(
                "education", 0.15,
                "experience", 0.40,
                "skills", 0.20,
                "other", 0.25  // 管理能力和业绩放在other
        );
        s.analysisDimensions = List.of(
                "管理经验（管理过多少人的团队，什么层级，管理年限）",
                "业务成果（在管理岗位上取得了什么量化成果）",
                "决策与规划（是否有战略规划、组织变革、流程优化等经历）",
                "跨部门协作（是否有跨部门沟通协调的经验描述）"
        );
        s.extraPrompt = "重点关注管理经验和团队规模。" +
                "区分'参与管理'和'主导管理'（前者只是成员，后者才是管理者）。" +
                "有具体团队规模和管理年限数据的优先。" +
                "注意评估其管理风格是否与公司文化匹配（从经历描述间接判断）。";
        return s;
    }

    private JobTypeStrategy adminStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "行政岗";
        s.analysisFocus = "行政经验、文书能力、细致程度、协调能力";
        s.defaultWeights = Map.of(
                "education", 0.20,
                "experience", 0.35,
                "skills", 0.25,
                "other", 0.20
        );
        s.analysisDimensions = List.of(
                "行政经验（行政、人事、后勤等相关工作经验）",
                "文书能力（公文写作、报告撰写、制度起草等经历）",
                "协调能力（会议组织、活动策划、跨部门协调等经验）",
                "细致与稳定（工作年限的连续性，是否有频繁跳槽）"
        );
        s.extraPrompt = "重点关注文书能力和细致程度。" +
                "有公文写作、制度起草经验的优先。" +
                "评估简历的规范性（格式是否工整、描述是否条理清晰）作为细致程度的间接判断。" +
                "频繁跳槽（每份工作不满1年）的降级处理。";
        return s;
    }

    private JobTypeStrategy medicalStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "医疗岗";
        s.analysisFocus = "执业资质、临床经验、专业能力、合规意识";
        s.defaultWeights = Map.of(
                "education", 0.20,
                "experience", 0.30,
                "skills", 0.35,
                "other", 0.15  // 执业资质放在skills
        );
        s.analysisDimensions = List.of(
                "执业资质（执业药师证、医师资格证、护士证等，是否有且有效）",
                "临床/专业经验（在相关科室或岗位的经验年限）",
                "专业能力（专业培训、学术成果、专业技能描述）",
                "合规意识（是否有GMP/GSP等合规相关的培训或经历）"
        );
        s.extraPrompt = "执业资质是硬性门槛，没有相关证书的直接不推荐。" +
                "注意查看证书是否在有效期内（如果简历中提到了）。" +
                "有合规相关经验（GMP/GSP/医疗质控）的加分。" +
                "临床经验年限是核心评分维度。";
        return s;
    }

    private JobTypeStrategy financeStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "财务岗";
        s.analysisFocus = "专业资质、财务经验、严谨度、系统操作能力";
        s.defaultWeights = Map.of(
                "education", 0.20,
                "experience", 0.30,
                "skills", 0.35,
                "other", 0.15
        );
        s.analysisDimensions = List.of(
                "专业资质（CPA/CMA/初级会计/中级会计等证书）",
                "财务经验（总账、成本、税务、审计等具体领域经验）",
                "系统能力（用友/金蝶/SAP等财务系统操作经验）",
                "严谨度（简历描述的规范性，数据是否准确）"
        );
        s.extraPrompt = "有专业资质证书（CPA/中级会计等）的优先推荐。" +
                "区分'财务'和'会计'经验（前者更偏管理分析，后者偏核算）。" +
                "有ERP/财务系统操作经验的加分。" +
                "简历中数据描述准确、格式规范的，体现严谨度，适当加分。";
        return s;
    }

    private JobTypeStrategy defaultStrategy() {
        JobTypeStrategy s = new JobTypeStrategy();
        s.jobTypeName = "通用岗位";
        s.analysisFocus = "综合匹配度，学历、经验、技能均衡评估";
        s.defaultWeights = Map.of(
                "education", 0.20,
                "experience", 0.30,
                "skills", 0.40,
                "other", 0.10
        );
        s.analysisDimensions = List.of(
                "学历匹配（是否满足最低学历要求）",
                "经验匹配（工作年限是否在要求范围内）",
                "技能匹配（是否具备岗位要求的核心技能）",
                "其他加分项（行业经验、证书、特殊优势等）"
        );
        s.extraPrompt = "";
        return s;
    }

    // ==================== 策略数据结构 ====================

    public static class JobTypeStrategy {
        /** 岗位类型中文名称 */
        public String jobTypeName;
        /** 分析重点描述 */
        public String analysisFocus;
        /** 默认评分权重 */
        public Map<String, Double> defaultWeights;
        /** 分析维度列表 */
        public List<String> analysisDimensions;
        /** 额外的AI prompt指令 */
        public String extraPrompt;
    }
}
