package com.hr.screener.candidate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ResumeAttachmentRepository extends JpaRepository<ResumeAttachment, Long> {

    Optional<ResumeAttachment> findByIdAndTenantId(Long id, Long tenantId);

    List<ResumeAttachment> findByTenantIdAndResumeV2Id(Long tenantId, Long resumeV2Id);

    List<ResumeAttachment> findByTenantIdAndResumeV2IdAndAttachmentType(
            Long tenantId, Long resumeV2Id, String attachmentType);

    Optional<ResumeAttachment> findByTenantIdAndResumeV2IdAndFileHash(
            Long tenantId, Long resumeV2Id, String fileHash);
}
