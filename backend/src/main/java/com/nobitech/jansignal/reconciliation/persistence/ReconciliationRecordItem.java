package com.nobitech.jansignal.reconciliation.persistence;

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

import java.time.Instant;
import java.util.List;

@DynamoDbBean
public class ReconciliationRecordItem {
    private String pk;
    private String sk;
    private String gsi1Pk;
    private String gsi1Sk;
    private String reconciliationId;
    private String tenantId;
    private String venueId;
    private String incomingSourceId;
    private String matchOutcome;
    private String status;
    private List<String> candidateAnnouncementIds;
    private String selectedAnnouncementId;
    private Integer selectedVersion;
    private String resolutionType;
    private Long expectedPublicationRevision;
    private String resolvedBy;
    private Instant createdAt;
    private Instant resolvedAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("PK")
    public String getPk() {
        return pk;
    }

    public void setPk(String pk) {
        this.pk = pk;
    }

    @DynamoDbSortKey
    @DynamoDbAttribute("SK")
    public String getSk() {
        return sk;
    }

    public void setSk(String sk) {
        this.sk = sk;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = "GSI1")
    @DynamoDbAttribute("GSI1PK")
    public String getGsi1Pk() {
        return gsi1Pk;
    }

    public void setGsi1Pk(String gsi1Pk) {
        this.gsi1Pk = gsi1Pk;
    }

    @DynamoDbSecondarySortKey(indexNames = "GSI1")
    @DynamoDbAttribute("GSI1SK")
    public String getGsi1Sk() {
        return gsi1Sk;
    }

    public void setGsi1Sk(String gsi1Sk) {
        this.gsi1Sk = gsi1Sk;
    }

    public String getReconciliationId() {
        return reconciliationId;
    }

    public void setReconciliationId(String reconciliationId) {
        this.reconciliationId = reconciliationId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getVenueId() {
        return venueId;
    }

    public void setVenueId(String venueId) {
        this.venueId = venueId;
    }

    public String getIncomingSourceId() {
        return incomingSourceId;
    }

    public void setIncomingSourceId(String incomingSourceId) {
        this.incomingSourceId = incomingSourceId;
    }

    public String getMatchOutcome() {
        return matchOutcome;
    }

    public void setMatchOutcome(String matchOutcome) {
        this.matchOutcome = matchOutcome;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public List<String> getCandidateAnnouncementIds() {
        return candidateAnnouncementIds;
    }

    public void setCandidateAnnouncementIds(List<String> candidateAnnouncementIds) {
        this.candidateAnnouncementIds = candidateAnnouncementIds;
    }

    public String getSelectedAnnouncementId() {
        return selectedAnnouncementId;
    }

    public void setSelectedAnnouncementId(String selectedAnnouncementId) {
        this.selectedAnnouncementId = selectedAnnouncementId;
    }

    public Integer getSelectedVersion() {
        return selectedVersion;
    }

    public void setSelectedVersion(Integer selectedVersion) {
        this.selectedVersion = selectedVersion;
    }

    public String getResolutionType() {
        return resolutionType;
    }

    public void setResolutionType(String resolutionType) {
        this.resolutionType = resolutionType;
    }

    public Long getExpectedPublicationRevision() {
        return expectedPublicationRevision;
    }

    public void setExpectedPublicationRevision(Long expectedPublicationRevision) {
        this.expectedPublicationRevision = expectedPublicationRevision;
    }

    public String getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(String resolvedBy) {
        this.resolvedBy = resolvedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }
}
