package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbIndex;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementRepository {

    private final DynamoDbTable<AnnouncementItem> metaTable;
    private final DynamoDbTable<AnnouncementVersionItem> versionTable;
    private final DynamoDbIndex<AnnouncementVersionItem> gsi1;

    public AnnouncementRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.metaTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AnnouncementItem.class));
        this.versionTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(AnnouncementVersionItem.class));
        this.gsi1 = versionTable.index("GSI1");
    }

    public Optional<AnnouncementItem> findMeta(String tenantId, String venueId, String announcementId) {
        DynamoDbKey key = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
        AnnouncementItem item = metaTable.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public Optional<AnnouncementVersionItem> findVersion(String tenantId, String venueId, String announcementId,
            int versionNumber) {
        DynamoDbKey key = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId, versionNumber);
        AnnouncementVersionItem item = versionTable.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public PagedResult<AnnouncementVersionItem> listVersionHistory(
            String tenantId, String venueId, String announcementId,
            boolean ascending, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String pk = DynamoDbKeyFactory.announcementPk(tenantId, venueId, announcementId);
        Page<AnnouncementVersionItem> page = versionTable.query(r -> r
                .queryConditional(
                        QueryConditional.sortBeginsWith(Key.builder().partitionValue(pk).sortValue("VERSION#").build()))
                .scanIndexForward(ascending)
                .limit(boundedLimit)
                .exclusiveStartKey(exclusiveStartKey)
                .consistentRead(true))
                .stream()
                .findFirst()
                .orElse(null);
        if (page == null) {
            return new PagedResult<>(List.of(), null);
        }
        return new PagedResult<>(page.items(), page.lastEvaluatedKey());
    }

    public PagedResult<AnnouncementVersionItem> listPendingVerification(
            String tenantId, String venueId, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        String gsi1Pk = "VERIFYQ#" + t + "#" + v;
        Page<AnnouncementVersionItem> page = gsi1.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi1Pk).build()))
                .limit(boundedLimit)
                .exclusiveStartKey(exclusiveStartKey))
                .stream()
                .findFirst()
                .orElse(null);
        if (page == null) {
            return new PagedResult<>(List.of(), null);
        }
        return new PagedResult<>(page.items(), page.lastEvaluatedKey());
    }
}
