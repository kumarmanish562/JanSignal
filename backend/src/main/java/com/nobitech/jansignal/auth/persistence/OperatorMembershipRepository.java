package com.nobitech.jansignal.auth.persistence;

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
public class OperatorMembershipRepository {

    private final DynamoDbTable<OperatorMembershipItem> table;
    private final DynamoDbIndex<OperatorMembershipItem> gsi2;

    public OperatorMembershipRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(OperatorMembershipItem.class));
        this.gsi2 = table.index("GSI2");
    }

    public Optional<OperatorMembershipItem> findMembership(String tenantId, String issuer, String subject) {
        DynamoDbKey key = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public PagedResult<OperatorMembershipItem> listTenantsForUser(
            String issuer, String subject, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String iss = DynamoDbKeyFactory.validateIssuer(issuer);
        String sub = DynamoDbKeyFactory.validateId(subject, "subject", 128);
        String gsi2Pk = "USER#" + iss + "#" + sub;
        Page<OperatorMembershipItem> page = gsi2.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi2Pk).build()))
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

    public PagedResult<OperatorMembershipItem> listByTenant(
            String tenantId, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String pk = "TENANT#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        Page<OperatorMembershipItem> page = table.query(r -> r
                .queryConditional(
                        QueryConditional.sortBeginsWith(Key.builder().partitionValue(pk).sortValue("OP#").build()))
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

    public void save(OperatorMembershipItem item) {
        table.putItem(item);
    }
}
