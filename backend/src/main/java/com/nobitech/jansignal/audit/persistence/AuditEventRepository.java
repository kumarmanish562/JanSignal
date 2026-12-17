package com.nobitech.jansignal.audit.persistence;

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

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AuditEventRepository {

    private final DynamoDbTable<AuditEventItem> table;
    private final DynamoDbIndex<AuditEventItem> gsi1;

    public AuditEventRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AuditEventItem.class));
        this.gsi1 = table.index("GSI1");
    }

    public PagedResult<AuditEventItem> listByAnnouncement(
            String tenantId, String venueId, String announcementId,
            boolean ascending, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String pk = DynamoDbKeyFactory.announcementPk(tenantId, venueId, announcementId);
        Page<AuditEventItem> page = table.query(r -> r
                .queryConditional(
                        QueryConditional.sortBeginsWith(Key.builder().partitionValue(pk).sortValue("AUDIT#").build()))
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

    public PagedResult<AuditEventItem> listByVenue(
            String tenantId, String venueId, boolean ascending, int limit,
            Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        String gsi1Pk = "AUDIT#" + t + "#" + v;
        Page<AuditEventItem> page = gsi1.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi1Pk).build()))
                .scanIndexForward(ascending)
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
