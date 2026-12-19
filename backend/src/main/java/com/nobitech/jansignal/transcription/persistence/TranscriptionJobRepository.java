package com.nobitech.jansignal.transcription.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;
import com.nobitech.jansignal.transcription.domain.TranscriptionStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class TranscriptionJobRepository {

    private final DynamoDbTable<TranscriptionJobItem> table;

    public TranscriptionJobRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TranscriptionJobItem.class));
    }

    public void save(TranscriptionJobRecord record) {
        TranscriptionJobItem item = new TranscriptionJobItem();
        item.setPk(partitionKey(record.tenantId(), record.venueId()));
        item.setSk(sortKey(record.transcriptionId()));
        item.setTranscriptionId(record.transcriptionId());
        item.setUploadId(record.uploadId());
        item.setTenantId(record.tenantId());
        item.setVenueId(record.venueId());
        item.setJobName(record.jobName());
        item.setOutputObjectKey(record.outputObjectKey());
        item.setLanguageCode(record.languageCode());
        item.setStatus(record.status().name());
        item.setTranscript(record.transcript());
        item.setCreatedAt(record.createdAt());
        item.setUpdatedAt(record.updatedAt());
        item.setFailureReason(record.failureReason());
        table.putItem(item);
    }

    public Optional<TranscriptionJobRecord> findById(String tenantId, String venueId, String transcriptionId) {
        Key key = Key.builder()
                .partitionValue(partitionKey(tenantId, venueId))
                .sortValue(sortKey(transcriptionId))
                .build();
        TranscriptionJobItem item = table.getItem(r -> r.key(key).consistentRead(true));
        if (item == null) {
            return Optional.empty();
        }
        return Optional.of(new TranscriptionJobRecord(
                item.getTranscriptionId(),
                item.getUploadId(),
                item.getTenantId(),
                item.getVenueId(),
                item.getJobName(),
                item.getOutputObjectKey(),
                item.getLanguageCode(),
                TranscriptionStatus.valueOf(item.getStatus()),
                item.getTranscript(),
                item.getCreatedAt(),
                item.getUpdatedAt(),
                item.getFailureReason()));
    }

    public static String partitionKey(String tenantId, String venueId) {
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        return "TENANT#" + t + "#VENUE#" + v;
    }

    public static String sortKey(String transcriptionId) {
        String id = DynamoDbKeyFactory.validateId(transcriptionId, "transcriptionId", 64);
        return "TRANSCRIPTION#" + id;
    }
}
