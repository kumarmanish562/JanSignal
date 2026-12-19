package com.nobitech.jansignal.speech.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.speech.domain.AnnouncementSpeechRecord;
import com.nobitech.jansignal.speech.domain.SpeechSynthesisStatus;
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
public class AnnouncementSpeechRepository {

    private final DynamoDbTable<AnnouncementSpeechItem> table;

    public AnnouncementSpeechRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(AnnouncementSpeechItem.class));
    }

    public static String speechSortKey(int versionNumber, String language) {
        return "SPEECH#V" + versionNumber + "#" + language.trim().toLowerCase(Locale.ROOT);
    }

    public void save(AnnouncementSpeechRecord record) {
        String pk = DynamoDbKeyFactory.announcementPk(record.tenantId(), record.venueId(), record.announcementId());
        String sk = speechSortKey(record.versionNumber(), record.language());
        AnnouncementSpeechItem item = new AnnouncementSpeechItem();
        item.setPk(pk);
        item.setSk(sk);
        item.setTenantId(record.tenantId());
        item.setVenueId(record.venueId());
        item.setAnnouncementId(record.announcementId());
        item.setVersionNumber(record.versionNumber());
        item.setLanguage(record.language());
        item.setVoiceId(record.voiceId());
        item.setEngine(record.engine());
        item.setSourceFingerprint(record.sourceFingerprint());
        item.setS3Key(record.s3Key());
        item.setStatus(record.status().name());
        item.setFailureReason(record.failureReason());
        item.setCreatedAt(record.createdAt());
        item.setUpdatedAt(record.updatedAt());
        table.putItem(item);
    }

    public Optional<AnnouncementSpeechRecord> findByVersionAndLanguage(
            String tenantId, String venueId, String announcementId, int versionNumber, String language) {
        String pk = DynamoDbKeyFactory.announcementPk(tenantId, venueId, announcementId);
        String sk = speechSortKey(versionNumber, language);
        AnnouncementSpeechItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(pk).sortValue(sk).build())
                .consistentRead(true));
        return Optional.ofNullable(item).map(AnnouncementSpeechRepository::toDomain);
    }

    private static AnnouncementSpeechRecord toDomain(AnnouncementSpeechItem item) {
        return new AnnouncementSpeechRecord(
                item.getTenantId(),
                item.getVenueId(),
                item.getAnnouncementId(),
                item.getVersionNumber() == null ? 1 : item.getVersionNumber(),
                item.getLanguage(),
                item.getVoiceId(),
                item.getEngine(),
                item.getSourceFingerprint(),
                item.getS3Key(),
                SpeechSynthesisStatus.valueOf(item.getStatus()),
                item.getFailureReason(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
