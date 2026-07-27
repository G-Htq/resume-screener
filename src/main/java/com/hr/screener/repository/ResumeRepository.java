package com.hr.screener.repository;

import com.hr.screener.entity.Resume;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ResumeRepository extends JpaRepository<Resume, Long> {
    @Query("SELECT r FROM Resume r WHERE r.status = :status AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByStatus(@Param("status") String status);

    @Query("SELECT r FROM Resume r WHERE LOWER(r.candidateName) LIKE LOWER(CONCAT('%', :name, '%')) " +
            "AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByCandidateNameContainingIgnoreCase(@Param("name") String name);

    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantId(@Param("tid") Long tid);

    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.lifecycleStatus = 'ACTIVE' ORDER BY r.createdAt DESC")
    List<Resume> findByTenantIdOrderByCreatedAtDesc(@Param("tid") Long tid);

    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.status = :status " +
            "AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantIdAndStatus(@Param("tid") Long tenantId,
                                         @Param("status") String status);

    /** 按ID+租户查询活动简历（防止跨租户访问及回收站数据泄漏） */
    @Query("SELECT r FROM Resume r WHERE r.id = :id AND r.tenantId = :tid AND r.lifecycleStatus = 'ACTIVE'")
    Optional<Resume> findByIdAndTenantId(@Param("id") Long id, @Param("tid") Long tenantId);

    /** 回收站按租户倒序 */
    @Query(value = "SELECT * FROM resumes WHERE tenant_id = :tid AND lifecycle_status = 'DELETED' ORDER BY deleted_at DESC", nativeQuery = true)
    List<Resume> findTrashByTenantId(@Param("tid") Long tid);

    /** 回收站按 id+租户，跳过 @SQLRestriction 精确查找 DELETED */
    @Query(value = "SELECT * FROM resumes WHERE id = :id AND tenant_id = :tid", nativeQuery = true)
    Optional<Resume> findByIdAndTenantIdIncludingDeleted(@Param("id") Long id, @Param("tid") Long tid);

    /** 去重查询：精确匹配姓名+手机号 */
    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.candidateName = :name " +
            "AND r.phone = :phone AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantIdAndCandidateNameAndPhone(@Param("tid") Long tenantId,
                                                        @Param("name") String name,
                                                        @Param("phone") String phone);

    /** 去重查询：姓名模糊匹配 */
    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid " +
            "AND LOWER(r.candidateName) LIKE LOWER(CONCAT('%', :name, '%')) " +
            "AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantIdAndCandidateNameContainingIgnoreCase(@Param("tid") Long tenantId,
                                                                    @Param("name") String name);

    /** 去重查询：姓名 + 邮箱 */
    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.candidateName = :name " +
            "AND r.email = :email AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantIdAndCandidateNameAndEmail(@Param("tid") Long tenantId,
                                                        @Param("name") String name,
                                                        @Param("email") String email);

    /** 去重查询：姓名 + 院校 */
    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.candidateName = :name " +
            "AND r.school = :school AND r.lifecycleStatus = 'ACTIVE'")
    List<Resume> findByTenantIdAndCandidateNameAndSchool(@Param("tid") Long tenantId,
                                                         @Param("name") String name,
                                                         @Param("school") String school);

    // ===== 多条件筛选查询（Issue 4: 列表 API 过滤） =====

    /**
     * 多条件筛选简历列表（所有参数可选，null 表示不过滤）
     */
    @Query("SELECT r FROM Resume r WHERE r.tenantId = :tid AND r.lifecycleStatus = 'ACTIVE' " +
            "AND (:education IS NULL OR r.education = :education) " +
            "AND (:major IS NULL OR r.major LIKE %:major%) " +
            "AND (:status IS NULL OR r.status = :status) " +
            "AND (:dedupStatus IS NULL OR r.dedupStatus = :dedupStatus) " +
            "AND (:candidateName IS NULL OR r.candidateName LIKE %:candidateName%) " +
            "AND (:minWorkYears IS NULL OR r.workYears >= :minWorkYears) " +
            "ORDER BY r.id DESC")
    List<Resume> findByFilters(@Param("tid") Long tid,
                               @Param("education") String education,
                               @Param("major") String major,
                               @Param("status") String status,
                               @Param("dedupStatus") String dedupStatus,
                               @Param("candidateName") String candidateName,
                               @Param("minWorkYears") Double minWorkYears);
}
