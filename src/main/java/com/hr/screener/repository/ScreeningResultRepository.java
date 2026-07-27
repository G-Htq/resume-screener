package com.hr.screener.repository;

import com.hr.screener.entity.ScreeningResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, Long> {
    List<ScreeningResult> findByResumeId(Long resumeId);
    List<ScreeningResult> findByJobId(Long jobId);
    List<ScreeningResult> findByResumeIdAndJobId(Long resumeId, Long jobId);
    List<ScreeningResult> findByResumeIdAndJobIdAndTenantId(Long resumeId, Long jobId, Long tenantId);
    List<ScreeningResult> findAllByOrderByTotalScoreDesc();
    void deleteByResumeId(Long resumeId);
    @Query("SELECT s FROM ScreeningResult s WHERE s.tenantId = :tid " +
            "AND s.resume.lifecycleStatus = 'ACTIVE'")
    List<ScreeningResult> findByTenantId(@Param("tid") Long tenantId);

    @Query("SELECT s FROM ScreeningResult s WHERE s.tenantId = :tid " +
            "AND s.resume.lifecycleStatus = 'ACTIVE' ORDER BY s.totalScore DESC")
    List<ScreeningResult> findByTenantIdOrderByTotalScoreDesc(@Param("tid") Long tenantId);

    /** 按简历ID+租户查询（防止跨租户访问） */
    @Query("SELECT s FROM ScreeningResult s WHERE s.resume.id = :resumeId AND s.tenantId = :tid " +
            "AND s.resume.lifecycleStatus = 'ACTIVE'")
    List<ScreeningResult> findByResumeIdAndTenantId(@Param("resumeId") Long resumeId,
                                                     @Param("tid") Long tenantId);

    /** 按岗位ID+租户查询（防止跨租户访问） */
    @Query("SELECT s FROM ScreeningResult s WHERE s.job.id = :jobId AND s.tenantId = :tid " +
            "AND s.resume.lifecycleStatus = 'ACTIVE'")
    List<ScreeningResult> findByJobIdAndTenantId(@Param("jobId") Long jobId,
                                                  @Param("tid") Long tenantId);

    @Query("SELECT s FROM ScreeningResult s WHERE s.id = :id AND s.tenantId = :tid " +
            "AND s.resume.lifecycleStatus = 'ACTIVE'")
    Optional<ScreeningResult> findByIdAndTenantId(@Param("id") Long id,
                                                   @Param("tid") Long tenantId);
}
