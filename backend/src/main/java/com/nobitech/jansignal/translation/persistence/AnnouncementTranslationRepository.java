package com.nobitech.jansignal.translation.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.util.Locale;
import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementTranslationRepository {

    private final DynamoDbTable<AnnouncementTranslationItem> table;

    public AnnouncementTranslationRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AnnouncementTranslationItem.class));
    }

    public void save(AnnouncementTranslationRecord record) {
        AnnouncementTranslationItem item = new AnnouncementTranslationItem();
        item.setPk(DynamoDbKeyFactory.announcementPk(record.tenantId(), record.venueId(), record.announcementId()));
        item.setSk(sortKey(record.versionNumber(), record.targetLanguage()));
        item.setTenantId(record.tenantId());
        item.setVenueId(record.venueId());
        item.setAnnouncementId(record.announcementId());
        item.setVersionNumber(record.versionNumber());
        item.setSourceLanguage(record.sourceLanguage());
        item.setTargetLanguage(record.targetLanguage().toLowerCase(Locale.ROOT));
        item.setSourceFingerprint(record.sourceFingerprint());
        item.setTranslatedTitle(record.translatedTitle());
        item.setTranslatedMessage(record.translatedMessage());
        item.setTranslatedRequiredAction(record.translatedRequiredAction());
        item.setTranslatedLocation(record.translatedLocation());
        item.setStatus(record.status().name());
        item.setFailureReason(record.failureReason());
        item.setCreatedAt(record.createdAt());
        item.setUpdatedAt(record.updatedAt());
        table.putItem(item);
    }

    public Optional<AnnouncementTranslationRecord> findByVersionAndLanguage(
            String tenantId, String venueId, String announcementId, int versionNumber, String targetLanguage) {
        Key key = Key.builder()
                .partitionValue(DynamoDbKeyFactory.announcementPk(tenantId, venueId, announcementId))
                .sortValue(sortKey(versionNumber, targetLanguage))
                .build();
        AnnouncementTranslationItem item = table.getItem(r -> r.key(key).consistentRead(true));
        if (item == null) {
            return Optional.empty();
        }
        return Optional.of(new AnnouncementTranslationRecord(
                item.getTenantId(),
                item.getVenueId(),
                item.getAnnouncementId(),
                item.getVersionNumber(),
                item.getSourceLanguage(),
                item.getTargetLanguage(),
                item.getSourceFingerprint(),
                item.getTranslatedTitle(),
                item.getTranslatedMessage(),
                item.getTranslatedRequiredAction(),
                item.getTranslatedLocation(),
                TranslationStatus.valueOf(item.getStatus()),
                item.getFailureReason(),
                item.getCreatedAt(),
                item.getUpdatedAt()));
    }

    public static String sortKey(int versionNumber, String targetLanguage) {
        String lang = DynamoDbKeyFactory.normalizeLowerId(targetLanguage, "targetLanguage", 16);
        return "TRANS#" + DynamoDbKeyFactory.formatVersion(versionNumber) + "#" + lang;
    }
}
