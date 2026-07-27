package com.hr.screener.config;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.SysRole;
import com.hr.screener.entity.SysTenant;
import com.hr.screener.entity.SysUser;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.repository.SysRoleRepository;
import com.hr.screener.repository.SysTenantRepository;
import com.hr.screener.repository.SysUserRepository;
import com.hr.screener.entity.JobRequirement;
import jakarta.persistence.EntityManager;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 初始数据加载器 - 包含组织架构、岗位、用户
 */
@Component
public class DataLoader implements CommandLineRunner {

    private final SysTenantRepository tenantRepository;
    private final SysUserRepository userRepository;
    private final SysRoleRepository roleRepository;
    private final DepartmentRepository departmentRepository;
    private final JobRepository jobRepository;
    private final EntityManager entityManager;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public DataLoader(SysTenantRepository tenantRepository,
                      SysUserRepository userRepository,
                      SysRoleRepository roleRepository,
                      DepartmentRepository departmentRepository,
                      JobRepository jobRepository,
                      EntityManager entityManager) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.departmentRepository = departmentRepository;
        this.jobRepository = jobRepository;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // 检查是否已有数据
        if (tenantRepository.count() > 0) {
            return;
        }

        // ========== 1. 创建默认租户 ==========
        SysTenant tenant = new SysTenant();
        tenant.setTenantCode("DEFAULT");
        tenant.setTenantName("江西浔奉健康产业集团");
        tenant.setStatus("ACTIVE");
        tenant = tenantRepository.save(tenant);
        Long tid = tenant.getId();

        // ========== 2. 创建角色 ==========
        createRole(null, "SUPER_ADMIN", "超级管理员", "跨部门全权限");
        createRole(tid, "TENANT_ADMIN", "部门管理员", "本部门全权限");
        createRole(tid, "HR_MANAGER", "HR经理", "岗位CRUD+筛选+结果查看");
        createRole(tid, "HR_VIEWER", "HR查看者", "只读权限");

        // ========== 3. 创建组织架构 ==========
        // 根节点
        Long root = createDept(tid, null, "GRP", "江西浔奉健康产业集团");

        // 一级部门
        Long board = createDept(tid, root, "BOARD", "董事长");
        Long digitalLeader = createDept(tid, root, "DIGITAL_LEADER", "数字化经营第一责任人");
        Long smartCommittee = createDept(tid, root, "SMART_COMMITTEE", "数智经营委员会");

        // 全域数智共享中台
        Long smartPlatform = createDept(tid, root, "SMART_PLATFORM", "全域数智共享中台");
        createDept(tid, smartPlatform, "SP_LEADER", "全域数智中台负责人");
        createDept(tid, smartPlatform, "SP_MD", "主数据治理专员");
        createDept(tid, smartPlatform, "SP_RPA", "流程自动化工程师");
        createDept(tid, smartPlatform, "SP_OPS", "系统运维专员");

        // 经营财务共享中台
        Long financePlatform = createDept(tid, root, "FINANCE_PLATFORM", "经营财务共享中台");
        createDept(tid, financePlatform, "FP_LEADER", "经营财务中台负责人");
        createDept(tid, financePlatform, "FP_CFO", "财务总监");
        createDept(tid, financePlatform, "FP_ACCOUNTING", "共享核算专员");
        createDept(tid, financePlatform, "FP_AMOEBA", "阿米巴经营核算专员");
        createDept(tid, financePlatform, "FP_TAX", "风控税务专员");

        // 人效组织共享中台
        Long hrPlatform = createDept(tid, root, "HR_PLATFORM", "人效组织共享中台");
        createDept(tid, hrPlatform, "HP_LEADER", "人效组织中台负责人");
        createDept(tid, hrPlatform, "HP_PROCESS", "人事流程专员");
        createDept(tid, hrPlatform, "HP_METRIC", "人效测算专员");
        createDept(tid, hrPlatform, "HP_TALENT", "人才调配发展专员");

        // 全域品牌增长中台
        Long brandPlatform = createDept(tid, root, "BRAND_PLATFORM", "全域品牌增长中台");
        createDept(tid, brandPlatform, "BP_LEADER", "全域品牌增长中台负责人");
        createDept(tid, brandPlatform, "BP_CONTENT", "品牌内容专员");
        createDept(tid, brandPlatform, "BP_MARKETING", "全域数字化营销专员");
        createDept(tid, brandPlatform, "BP_CRM", "客户运营转化专员");

        // 全域渠道集群
        Long channelCluster = createDept(tid, root, "CHANNEL_CLUSTER", "全域渠道集群");

        Long liveRetail = createDept(tid, channelCluster, "LIVE_RETAIL", "直播新零售单元");
        createDept(tid, liveRetail, "LR_OPERATION", "直播运营");
        createDept(tid, liveRetail, "LR_ANCHOR", "主播");

        Long ecomRetail = createDept(tid, channelCluster, "ECOM_RETAIL", "电商零售单元");
        createDept(tid, ecomRetail, "ER_ONLINE", "转型线上运营专员");
        createDept(tid, ecomRetail, "ER_OPERATION", "线上运营");

        createDept(tid, channelCluster, "OFFLINE_WAR", "线下战区单元");
        createDept(tid, channelCluster, "OFFLINE_SALES", "战区商务销售");

        Long medicalHall = createDept(tid, channelCluster, "MEDICAL_HALL", "食疗医馆单元");
        createDept(tid, medicalHall, "MH_STORE", "门店运营");
        createDept(tid, medicalHall, "MH_DOCTOR", "执业中医师");

        // 阿米巴业务集群
        Long amebaCluster = createDept(tid, root, "AMEBA_CLUSTER", "阿米巴业务集群");

        Long supplyChain = createDept(tid, amebaCluster, "SUPPLY_CHAIN", "品质供应链集群");

        Long warehouse = createDept(tid, supplyChain, "WAREHOUSE", "仓储协同单元");
        createDept(tid, warehouse, "WH_PURCHASE", "采购专员");
        createDept(tid, warehouse, "WH_KEEPER", "仓管专员");
        createDept(tid, warehouse, "WH_QC", "GSP合规质检员");

        Long manufacturing = createDept(tid, amebaCluster, "MANUFACTURING", "饮片智造单元");
        createDept(tid, manufacturing, "MF_SUPERVISOR", "车间主管");
        createDept(tid, manufacturing, "MF_WORKER", "生产操作工");
        createDept(tid, manufacturing, "MF_QC", "线上质检员");

        // ========== 4. 创建示例岗位 ==========
        createJob(tid, "Java开发工程师", "TECH", "全域数智共享中台", "本科", 1, 5,
                "Java,Spring Boot,MySQL,Redis", "Docker,K8s", "Java,Spring,MySQL,Redis,后端", 22, 35);
        createJob(tid, "前端开发工程师", "TECH", "全域数智共享中台", "本科", 1, 5,
                "Vue,TypeScript,CSS", "React,Node.js", "Vue,前端,TypeScript,CSS", 22, 35);
        createJob(tid, "人事流程专员", "ADMIN", "人效组织共享中台", "大专", 1, 3,
                "Excel,劳动法,社保", "HR系统", "Excel,劳动法,社保,HR,人事", 22, 40);
        createJob(tid, "品牌内容专员", "SALES", "全域品牌增长中台", "本科", 1, 3,
                "文案策划,新媒体", "短视频,直播", "文案,新媒体,品牌,策划", 22, 35);
        createJob(tid, "直播运营", "SALES", "直播新零售单元", "大专", 1, 3,
                "直播运营,抖音,快手", "数据分析", "直播,抖音,快手,运营,带货", 20, 30);
        createJob(tid, "GSP合规质检员", "MEDICAL", "仓储协同单元", "大专", 2, 5,
                "GSP规范,药品质量管理", "中药学", "GSP,药品,质量管理,合规,质检", 25, 45);
        createJob(tid, "执业中医师", "MEDICAL", "食疗医馆单元", "本科", 3, 10,
                "中医诊疗,执业医师证", "食疗养生", "中医,执业医师,诊疗,中药", 28, 55);

        // ========== 5. 创建管理员用户 ==========
        SysUser admin = new SysUser();
        admin.setTenantId(tid);
        admin.setUsername("admin");
        admin.setPasswordHash(passwordEncoder.encode("admin123"));
        admin.setRealName("系统管理员");
        admin.setStatus("ACTIVE");
        admin = userRepository.save(admin);

        SysRole superAdminRole = roleRepository.findByRoleCode("SUPER_ADMIN").orElse(null);
        if (superAdminRole != null) {
            entityManager.createNativeQuery("INSERT INTO sys_user_role (user_id, role_id) VALUES (:uid, :rid)")
                    .setParameter("uid", admin.getId())
                    .setParameter("rid", superAdminRole.getId())
                    .executeUpdate();
        }

        System.out.println("========================================");
        System.out.println("初始数据加载完成！");
        System.out.println("组织架构：江西浔奉健康产业集团（40+部门）");
        System.out.println("示例岗位：7个");
        System.out.println("管理员账号：admin / admin123");
        System.out.println("========================================");
    }

    private Long createDept(Long tid, Long parentId, String code, String name) {
        Department dept = new Department();
        dept.setTenantId(tid);
        dept.setDeptCode(code);
        dept.setDeptName(name);
        dept.setParentId(parentId);
        dept.setStatus("ACTIVE");
        return departmentRepository.save(dept).getId();
    }

    private void createRole(Long tenantId, String code, String name, String description) {
        SysRole role = new SysRole();
        role.setTenantId(tenantId);
        role.setRoleCode(code);
        role.setRoleName(name);
        role.setDescription(description);
        roleRepository.save(role);
    }

    private void createJob(Long tid, String name, String jobType, String dept, String education,
                           int minYears, int maxYears, String mustSkills, String niceSkills,
                           String keywords, int minAge, int maxAge) {
        JobRequirement job = new JobRequirement();
        job.setTenantId(tid);
        job.setJobName(name);
        job.setJobType(jobType);
        job.setDepartment(dept);
        job.setMinEducation(education);
        job.setMinWorkYears(minYears);
        job.setMaxWorkYears(maxYears);
        job.setMustHaveSkills(mustSkills);
        job.setNiceToHaveSkills(niceSkills);
        job.setKeywords(keywords);
        job.setMinAge(minAge);
        job.setMaxAge(maxAge);
        job.setActive(true);
        jobRepository.save(job);
    }
}
