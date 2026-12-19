package com.nobitech.jansignal.translation.persistence;

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

import java.time.Instant;

@DynamoDbBean
public class AnnouncementTranslationItem {

    private String pk;
    private String sk;
    private String entityType = "ANNOUNCEMENT_TRANSLATION";
    private String tenantId;
    private String venueId;
    private String announcementId;
    private int versionNumber;
    private String sourceLanguage;
    private String targetLanguage;
    private String sourceFingerprint;
    private String translatedTitle;
    private String translatedMessage;
    private String translatedRequiredAction;
    private String translatedLocation;
    private String status;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("PK")
    public String getPk() { return pk; }
    public void setPk(String pk) { this.pk = pk; }

    @DynamoDbSortKey
    @DynamoDbAttribute("SK")
    public String getSk() { return sk; }
    public void setSk(String sk) { this.sk = sk; }

    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }

    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }

    public String getVenueId() { return venueId; }
    public void setVenueId(String venueId) { this.venueId = venueId; }

    public String getAnnouncementId() { return announcementId; }
    public void setAnnouncementId(String announcementId) { this.announcementId = announcementId; }

    public int getVersionNumber() { return versionNumber; }
    public void setVersionNumber(int versionNumber) { this.versionNumber = versionNumber; }

    public String getSourceLanguage() { return sourceLanguage; }
    public void setSourceLanguage(String sourceLanguage) { this.sourceLanguage = sourceLanguage; }

    public String getTargetLanguage() { return targetLanguage; }
    public void setTargetLanguage(String targetLanguage) { this.targetLanguage = targetLanguage; }

    public String getSourceFingerprint() { return sourceFingerprint; }
    public void setSourceFingerprint(String sourceFingerprint) { this.sourceFingerprint = sourceFingerprint; }

    public String getTranslatedTitle() { return translatedTitle; }
    public void setTranslatedTitle(String translatedTitle) { this.translatedTitle = translatedTitle; }

    public String getTranslatedMessage() { return translatedMessage; }
    public void setTranslatedMessage(String translatedMessage) { this.translatedMessage = translatedMessage; }

    public String getTranslatedRequiredAction() { return translatedRequiredAction; }
    public void setTranslatedRequiredAction(String translatedRequiredAction) { this.translatedRequiredAction = translatedRequiredAction; }

    public String getTranslatedLocation() { return translatedLocation; }
    public void setTranslatedLocation(String translatedLocation) { this.translatedLocation = translatedLocation; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
