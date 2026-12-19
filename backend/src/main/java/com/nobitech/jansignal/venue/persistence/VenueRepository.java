package com.nobitech.jansignal.venue.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.util.Map;
import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class VenueRepository {

    private final DynamoDbTable<VenueItem> table;

    public VenueRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
    }

    public Optional<VenueItem> findById(String tenantId, String venueId) {
        DynamoDbKey key = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public PagedResult<VenueItem> listByTenant(String tenantId, int limit,
            Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String pk = "TENANT#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        Page<VenueItem> page = table.query(r -> r
                .queryConditional(
                        QueryConditional.sortBeginsWith(Key.builder().partitionValue(pk).sortValue("VENUE#").build()))
                .limit(boundedLimit)
                .exclusiveStartKey(exclusiveStartKey)
                .consistentRead(true))
                .stream()
                .findFirst()
                .orElse(null);
        if (page == null) {
            return new PagedResult<>(java.util.List.of(), null);
        }
        return new PagedResult<>(page.items(), page.lastEvaluatedKey());
    }

    public void save(VenueItem item) {
        table.putItem(item);
    }
}
