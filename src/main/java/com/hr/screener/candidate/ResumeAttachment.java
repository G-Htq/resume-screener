package com.hr.screener.candidate;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

/**
 * 简历附件 — 一份简历可关联多个附件（原始 PDF、转码 DOCX、签名版等）。
 *
 * <p>attachment_type：ORIGINAL / CONVERTED / SIGNED / OTHER
 */
@Entity
@Table(name = "hr_resume_attachment")
public class ResumeAttachment extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resume_v2_id", nullable = false)
    private Long resumeV2Id;

    /** ORIGINAL / CONVERTED / SIGNED / OTHER */
    @Column(name = "attachment_type", nullable = false, length = 20)
    private String attachmentType = "ORIGINAL";

    @Column(name = "file_name", nullable = false, length = 500)
    private String fileName;

    @Column(name = "file_path", nullable = false, length = 1000)
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "file_hash", length = 100)
    private String fileHash;

    @Column(name = "mime_type", length = 100)
    private String mimeType;

    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_by")
    private Long createdBy;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getResumeV2Id() { return resumeV2Id; }
    public void setResumeV2Id(Long resumeV2Id) { this.resumeV2Id = resumeV2Id; }
    public String getAttachmentType() { return attachmentType; }
    public void setAttachmentType(String attachmentType) { this.attachmentType = attachmentType; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public String getFileHash() { return fileHash; }
    public void setFileHash(String fileHash) { this.fileHash = fileHash; }
    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
}
