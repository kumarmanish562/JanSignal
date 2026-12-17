package com.nobitech.jansignal.reconciliation.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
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
public class SubjectLockRepository {

    private final DynamoDbTable<SubjectLockItem> table;

    public SubjectLockRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(SubjectLockItem.class));
    }

    public Optional<SubjectLockItem> findLock(
            String tenantId, String venueId, String domainType,
            String subjectType, String subjectIdentifier, String occurrenceKey, String category) {
        DynamoDbKey key = DynamoDbKeyFactory.subjectLockKey(
                tenantId, venueId, domainType, subjectType, subjectIdentifier, occurrenceKey, category);
        SubjectLockItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }
}
