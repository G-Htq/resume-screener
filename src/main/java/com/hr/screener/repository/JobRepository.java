package com.hr.screener.repository;

import com.hr.screener.entity.JobRequirement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface JobRepository extends JpaRepository<JobRequirement, Long> {
    List<JobRequirement> findByActiveTrue();
    List<JobRequirement> findByJobNameContainingIgnoreCase(String keyword);
    List<JobRequirement> findByTenantId(Long tenantId);
    List<JobRequirement> findByTenantIdAndActiveTrue(Long tenantId);

    /** 按关键词+租户搜索（防止跨租户搜索） */
    List<JobRequirement> findByTenantIdAndJobNameContainingIgnoreCase(Long tenantId, String keyword);

    /** 按ID+租户查询（防止跨租户访问） */
    Optional<JobRequirement> findByIdAndTenantId(Long id, Long tenantId);

    /**
     * 多条件筛选岗位列表（所有参数可选，null 表示不过滤）
     * - department: 部门精确匹配
     * - active: 是否启用
     * - jobType: 岗位类型精确匹配
     * - minEducation: 最低学历要求精确匹配
     * - keywords: 关键词字段模糊匹配（contains）
     */
    @Query("SELECT j FROM JobRequirement j WHERE j.tenantId = :tid " +
            "AND (:department IS NULL OR j.department = :department) " +
            "AND (:active IS NULL OR j.active = :active) " +
            "AND (:jobType IS NULL OR j.jobType = :jobType) " +
            "AND (:minEducation IS NULL OR j.minEducation = :minEducation) " +
            "AND (:keywords IS NULL OR j.keywords LIKE %:keywords%) " +
            "ORDER BY j.id DESC")
    List<JobRequirement> findByFilters(@Param("tid") Long tid,
                                       @Param("department") String department,
                                       @Param("active") Boolean active,
                                       @Param("jobType") String jobType,
                                       @Param("minEducation") String minEducation,
                                       @Param("keywords") String keywords);
}
