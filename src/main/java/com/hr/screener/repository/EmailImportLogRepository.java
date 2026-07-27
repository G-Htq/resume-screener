package com.hr.screener.repository;

import com.hr.screener.entity.EmailImportLog;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.time.LocalDateTime;

public interface EmailImportLogRepository extends JpaRepository<EmailImportLog, Long> {

    /** 幂等检查：同一租户下某封邮件的某附件是否已导入过 */
    boolean existsByTenantIdAndMessageUidAndAttachmentName(Long tenantId, long messageUid, String attachmentName);

    /** 导入历史（按创建时间倒序，取最新 100 条） */
    List<EmailImportLog> findTop100ByTenantIdOrderByCreatedAtDesc(Long tenantId);

    /** 统计某租户已成功导入的简历数 */
    long countByTenantIdAndImportStatus(Long tenantId, String importStatus);

    /** 重新处理时按租户加悲观写锁，防止双击/并发请求重复创建 Resume。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM EmailImportLog e WHERE e.id = :id AND e.tenantId = :tenantId")
    Optional<EmailImportLog> findByIdAndTenantIdForUpdate(@Param("id") Long id,
                                                          @Param("tenantId") Long tenantId);

    Optional<EmailImportLog> findFirstByImportStatusInAndNextAttemptAtLessThanEqualOrderByMessageDateAscIdAsc(
            Collection<String> statuses, LocalDateTime readyAt);

    /** 查找创建超过截止时间仍为 CHECKING 的崩溃占位记录。 */
    List<EmailImportLog> findTop50ByImportStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
            String status, LocalDateTime cutoff);

    /** 查找人工复核且超过保留期限的记录，用于隐私/磁盘清理。 */
    List<EmailImportLog> findTop50ByTenantIdAndImportStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
            Long tenantId, String status, LocalDateTime cutoff);

    default Optional<EmailImportLog> findNextReady(Collection<String> statuses, LocalDateTime readyAt) {
        return findFirstByImportStatusInAndNextAttemptAtLessThanEqualOrderByMessageDateAscIdAsc(statuses, readyAt);
    }
}
