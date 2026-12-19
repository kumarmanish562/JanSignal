package com.nobitech.jansignal.audio.persistence;

import com.nobitech.jansignal.audio.domain.AudioFormat;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AudioUploadRepository {

    private final DynamoDbTable<AudioUploadItem> table;

    public AudioUploadRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AudioUploadItem.class));
    }

    public void save(AudioUploadRecord record) {
        AudioUploadItem item = new AudioUploadItem();
        item.setPk(partitionKey(record.tenantId(), record.venueId()));
        item.setSk(sortKey(record.uploadId()));
        item.setUploadId(record.uploadId());
        item.setTenantId(record.tenantId());
        item.setVenueId(record.venueId());
        item.setAudioFormat(record.audioFormat().name());
        item.setContentType(record.contentType());
        item.setFileSizeBytes(record.fileSizeBytes());
        item.setObjectKey(record.objectKey());
        item.setStatus(record.status());
        item.setCreatedAt(record.createdAt());
        table.putItem(item);
    }

    public Optional<AudioUploadRecord> findById(String tenantId, String venueId, String uploadId) {
        Key key = Key.builder()
                .partitionValue(partitionKey(tenantId, venueId))
                .sortValue(sortKey(uploadId))
                .build();
        AudioUploadItem item = table.getItem(r -> r.key(key).consistentRead(true));
        if (item == null) {
            return Optional.empty();
        }
        return Optional.of(new AudioUploadRecord(
                item.getUploadId(),
                item.getTenantId(),
                item.getVenueId(),
                AudioFormat.valueOf(item.getAudioFormat()),
                item.getContentType(),
                item.getFileSizeBytes(),
                item.getObjectKey(),
                item.getStatus(),
                item.getCreatedAt()));
    }

    public static String partitionKey(String tenantId, String venueId) {
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        return "TENANT#" + t + "#VENUE#" + v;
    }

    public static String sortKey(String uploadId) {
        String u = DynamoDbKeyFactory.validateId(uploadId, "uploadId", 36);
        return "AUDIO#" + u;
    }
}
