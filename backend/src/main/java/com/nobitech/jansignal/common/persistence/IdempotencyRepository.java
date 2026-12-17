package com.nobitech.jansignal.common.persistence;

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
public class IdempotencyRepository {

    private final DynamoDbTable<IdempotencyItem> table;

    public IdempotencyRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(IdempotencyItem.class));
    }

    public Optional<IdempotencyItem> findRecord(
            String tenantId, String venueIdOrNull, String operationType,
            String issuer, String subject, String idempotencyKey) {
        DynamoDbKey key = DynamoDbKeyFactory.idempotencyKey(
                tenantId, venueIdOrNull, operationType, issuer, subject, idempotencyKey);
        IdempotencyItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }
}
