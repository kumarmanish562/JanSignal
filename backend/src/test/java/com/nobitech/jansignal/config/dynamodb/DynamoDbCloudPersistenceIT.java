package com.nobitech.jansignal.config.dynamodb;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dynamodb-cloud")
@EnabledIfSystemProperty(named = "jansignal.cloud.it.enabled", matches = "true")
@SpringBootTest
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.reconciliation.worker.enabled=false"
})
class DynamoDbCloudPersistenceIT {

    @Autowired
    private DynamoDbClient dynamoDbClient;

    @Autowired
    private DynamoDbProperties properties;

    @Test
    void verifiesCloudCrudConditionalWritesTransactionsAndCleanup() {
        String table = properties.getTableName();
        String runId = UUID.randomUUID().toString().substring(0, 8);
        String pk = "TENANT#cloud-it-" + runId;
        List<DynamoDbKey> createdKeys = new ArrayList<>();

        try {
            // 1. PutItem & GetItem (consistent read)
            String skCrud = "CRUD#ITEM1";
            createdKeys.add(new DynamoDbKey(pk, skCrud));
            dynamoDbClient.putItem(req -> req.tableName(table)
                    .item(Map.of(
                            "PK", AttributeValue.fromS(pk),
                            "SK", AttributeValue.fromS(skCrud),
                            "status", AttributeValue.fromS("CREATED"),
                            "version", AttributeValue.fromN("1")))
                    .conditionExpression("attribute_not_exists(PK)"));

            GetItemResponse getRes = dynamoDbClient.getItem(req -> req.tableName(table)
                    .key(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skCrud)))
                    .consistentRead(true));
            assertThat(getRes.hasItem()).isTrue();
            assertThat(getRes.item().get("status").s()).isEqualTo("CREATED");

            // 2. UpdateItem & Conditional UpdateItem rejection
            dynamoDbClient.updateItem(req -> req.tableName(table)
                    .key(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skCrud)))
                    .updateExpression("SET #s = :newStatus, #v = :v2")
                    .conditionExpression("#v = :v1")
                    .expressionAttributeNames(Map.of("#s", "status", "#v", "version"))
                    .expressionAttributeValues(Map.of(
                            ":newStatus", AttributeValue.fromS("UPDATED"),
                            ":v1", AttributeValue.fromN("1"),
                            ":v2", AttributeValue.fromN("2")))
                    .returnValues(ReturnValue.ALL_NEW));

            assertThatThrownBy(() -> dynamoDbClient.updateItem(req -> req.tableName(table)
                    .key(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skCrud)))
                    .updateExpression("SET #s = :bad")
                    .conditionExpression("#v = :stale")
                    .expressionAttributeNames(Map.of("#s", "status", "#v", "version"))
                    .expressionAttributeValues(Map.of(
                            ":bad", AttributeValue.fromS("STALE"),
                            ":stale", AttributeValue.fromN("1")))))
                    .isInstanceOf(ConditionalCheckFailedException.class);

            // 3. Base-table Query
            var queryRes = dynamoDbClient.query(req -> req.tableName(table)
                    .keyConditionExpression("PK = :pk AND begins_with(SK, :prefix)")
                    .expressionAttributeValues(Map.of(
                            ":pk", AttributeValue.fromS(pk),
                            ":prefix", AttributeValue.fromS("CRUD#")))
                    .consistentRead(true));
            assertThat(queryRes.items()).hasSize(1);

            // 4. TransactWriteItems atomic success & atomic rollback
            String skTx1 = "TX#1";
            String skTx2 = "TX#2";
            createdKeys.add(new DynamoDbKey(pk, skTx1));
            createdKeys.add(new DynamoDbKey(pk, skTx2));

            dynamoDbClient.transactWriteItems(req -> req.transactItems(
                    TransactWriteItem.builder().put(Put.builder()
                            .tableName(table)
                            .item(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skTx1)))
                            .conditionExpression("attribute_not_exists(PK)")
                            .build()).build(),
                    TransactWriteItem.builder().put(Put.builder()
                            .tableName(table)
                            .item(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skTx2)))
                            .conditionExpression("attribute_not_exists(PK)")
                            .build()).build()));

            String skTxRollback = "TX#ROLLBACK";
            assertThatThrownBy(() -> dynamoDbClient.transactWriteItems(req -> req.transactItems(
                    TransactWriteItem.builder().put(Put.builder()
                            .tableName(table)
                            .item(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skTxRollback)))
                            .build()).build(),
                    TransactWriteItem.builder().put(Put.builder()
                            .tableName(table)
                            .item(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skTx1)))
                            .conditionExpression("attribute_not_exists(PK)")
                            .build()).build())))
                    .isInstanceOf(TransactionCanceledException.class);

            GetItemResponse rolledBack = dynamoDbClient.getItem(req -> req.tableName(table)
                    .key(Map.of("PK", AttributeValue.fromS(pk), "SK", AttributeValue.fromS(skTxRollback)))
                    .consistentRead(true));
            assertThat(rolledBack.hasItem()).isFalse();
        } finally {
            for (DynamoDbKey key : createdKeys) {
                dynamoDbClient.deleteItem(req -> req.tableName(table)
                        .key(Map.of("PK", AttributeValue.fromS(key.pk()), "SK", AttributeValue.fromS(key.sk()))));
            }
        }
    }
}
