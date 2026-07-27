package com.hr.screener.integration.model;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

@Entity
@Table(name = "external_record_mapping",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_external_record_identity",
                columnNames = {"tenant_id", "connector_type", "object_type", "external_id"}),
        indexes = @Index(name = "idx_external_mapping_local",
                columnList = "tenant_id,local_type,local_id"))
public class ExternalRecordMapping extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connector_type", nullable = false, length = 40)
    private String connectorType;

    @Column(name = "object_type", nullable = false, length = 40)
    private String objectType;

    @Column(name = "external_id", nullable = false, length = 200)
    private String externalId;

    @Column(name = "external_version", length = 200)
    private String externalVersion;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "local_type", nullable = false, length = 40)
    private String localType;

    @Column(name = "local_id", nullable = false)
    private Long localId;

    @Column(nullable = false)
    private boolean tombstone;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getConnectorType() { return connectorType; }
    public void setConnectorType(String connectorType) { this.connectorType = connectorType; }
    public String getObjectType() { return objectType; }
    public void setObjectType(String objectType) { this.objectType = objectType; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getExternalVersion() { return externalVersion; }
    public void setExternalVersion(String externalVersion) { this.externalVersion = externalVersion; }
    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    public String getLocalType() { return localType; }
    public void setLocalType(String localType) { this.localType = localType; }
    public Long getLocalId() { return localId; }
    public void setLocalId(Long localId) { this.localId = localId; }
    public boolean isTombstone() { return tombstone; }
    public void setTombstone(boolean tombstone) { this.tombstone = tombstone; }
}
