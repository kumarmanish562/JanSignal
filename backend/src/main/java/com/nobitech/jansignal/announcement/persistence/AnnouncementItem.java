package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

import java.time.Instant;

@DynamoDbBean
public class AnnouncementItem {
    private String pk;
    private String sk;
    private String announcementId;
    private String tenantId;
    private String venueId;
    private String domainType;
    private String category;
    private SubjectReferenceEmbeddable subjectReference;
    private Integer latestCreatedVersion;
    private Integer latestVerifiedVersion;
    private Integer currentlyPublishedVersion;
    private Long aggregateRevision;
    private Long publicationSequence;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;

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

    public String getAnnouncementId() {
        return announcementId;
    }

    public void setAnnouncementId(String announcementId) {
        this.announcementId = announcementId;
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

    public String getDomainType() {
        return domainType;
    }

    public void setDomainType(String domainType) {
        this.domainType = domainType;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public SubjectReferenceEmbeddable getSubjectReference() {
        return subjectReference;
    }

    public void setSubjectReference(SubjectReferenceEmbeddable subjectReference) {
        this.subjectReference = subjectReference;
    }

    public Integer getLatestCreatedVersion() {
        return latestCreatedVersion;
    }

    public void setLatestCreatedVersion(Integer latestCreatedVersion) {
        this.latestCreatedVersion = latestCreatedVersion;
    }

    public Integer getLatestVerifiedVersion() {
        return latestVerifiedVersion;
    }

    public void setLatestVerifiedVersion(Integer latestVerifiedVersion) {
        this.latestVerifiedVersion = latestVerifiedVersion;
    }

    public Integer getCurrentlyPublishedVersion() {
        return currentlyPublishedVersion;
    }

    public void setCurrentlyPublishedVersion(Integer currentlyPublishedVersion) {
        this.currentlyPublishedVersion = currentlyPublishedVersion;
    }

    public Long getAggregateRevision() {
        return aggregateRevision;
    }

    public void setAggregateRevision(Long aggregateRevision) {
        this.aggregateRevision = aggregateRevision;
    }

    public Long getPublicationSequence() {
        return publicationSequence;
    }

    public void setPublicationSequence(Long publicationSequence) {
        this.publicationSequence = publicationSequence;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
