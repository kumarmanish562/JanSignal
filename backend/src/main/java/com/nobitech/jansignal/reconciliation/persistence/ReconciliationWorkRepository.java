package com.nobitech.jansignal.reconciliation.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbIndex;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationWorkRepository {

    private final DynamoDbTable<ReconciliationWorkItem> table;
    private final DynamoDbIndex<ReconciliationWorkItem> gsi1;

    public ReconciliationWorkRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(ReconciliationWorkItem.class));
        this.gsi1 = table.index("GSI1");
    }

    public List<ReconciliationWorkItem> findDueWork(Instant now, int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String upperBound = DynamoDbKeyFactory.formatUtcTimestamp(now) + "~";
        List<ReconciliationWorkItem> due = new ArrayList<>();
        gsi1.query(r -> r
                .queryConditional(QueryConditional.sortLessThanOrEqualTo(
                        Key.builder().partitionValue("RECONWORK#DUE").sortValue(upperBound).build()))
                .limit(boundedLimit))
                .stream()
                .findFirst()
                .ifPresent(page -> {
                    for (ReconciliationWorkItem candidate : page.items()) {
                        if (candidate.getTenantId() != null && candidate.getVenueId() != null && candidate.getWorkId() != null) {
                            findById(candidate.getTenantId(), candidate.getVenueId(), candidate.getWorkId())
                                    .ifPresent(due::add);
                        }
                    }
                });
        return due;
    }

    public Optional<ReconciliationWorkItem> findById(String tenantId, String venueId, String workId) {
        DynamoDbKey key = DynamoDbKeyFactory.reconciliationWorkKey(tenantId, venueId, workId);
        ReconciliationWorkItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public void updateWithRevision(ReconciliationWorkItem item, long expectedWorkRevision) {
        table.updateItem(r -> r
                .item(item)
                .conditionExpression(Expression.builder()
                        .expression("workRevision = :expected")
                        .expressionValues(Map.of(":expected", AttributeValue.fromN(String.valueOf(expectedWorkRevision))))
                        .build()));
    }

    public boolean tryClaimWork(
            ReconciliationWorkItem item, long expectedWorkRevision, String workerId,
            String claimId, java.time.Instant now, java.time.Instant leaseExpiresAt) {
        item.setStatus("PROCESSING");
        item.setLeaseOwner(workerId);
        item.setClaimId(claimId);
        item.setLeaseExpiresAt(leaseExpiresAt);
        item.setUpdatedAt(now);
        item.setWorkRevision(expectedWorkRevision + 1);
        try {
            table.updateItem(r -> r
                    .item(item)
                    .conditionExpression(Expression.builder()
                            .expression("workRevision = :expected AND (#st IN (:pending, :retryable) OR (#st = :processing AND leaseExpiresAt <= :now))")
                            .expressionNames(Map.of("#st", "status"))
                            .expressionValues(Map.of(
                                    ":expected", AttributeValue.fromN(String.valueOf(expectedWorkRevision)),
                                    ":pending", AttributeValue.fromS("PENDING"),
                                    ":retryable", AttributeValue.fromS("RETRYABLE"),
                                    ":processing", AttributeValue.fromS("PROCESSING"),
                                    ":now", AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now))))
                            .build()));
            return true;
        } catch (software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException ex) {
            return false;
        }
    }

    public void updateWithClaim(ReconciliationWorkItem item, long expectedWorkRevision, String expectedClaimId) {
        table.updateItem(r -> r
                .item(item)
                .conditionExpression(Expression.builder()
                        .expression("workRevision = :expected AND claimId = :claim")
                        .expressionValues(Map.of(
                                ":expected", AttributeValue.fromN(String.valueOf(expectedWorkRevision)),
                                ":claim", AttributeValue.fromS(expectedClaimId)))
                        .build()));
    }
}
