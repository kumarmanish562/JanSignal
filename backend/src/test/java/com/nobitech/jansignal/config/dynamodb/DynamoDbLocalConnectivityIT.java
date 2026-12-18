package com.nobitech.jansignal.config.dynamodb;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableResponse;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.TableStatus;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = "jansignal.reconciliation.worker.enabled=false")
class DynamoDbLocalConnectivityIT {

    @Autowired
    private DynamoDbClient dynamoDbClient;

    @Autowired
    private DynamoDbEnhancedClient dynamoDbEnhancedClient;

    @Autowired
    private DynamoDbProperties properties;

    @Test
    void connectsToLocalDynamoDbAndVerifiesCoreTableSchema() {
        assertThat(dynamoDbClient).isNotNull();
        assertThat(dynamoDbEnhancedClient).isNotNull();

        DescribeTableResponse response = dynamoDbClient.describeTable(
                req -> req.tableName(properties.getTableName()));

        assertThat(response.table().tableName()).isEqualTo("jansignal-local-core");
        assertThat(response.table().tableStatus()).isEqualTo(TableStatus.ACTIVE);
        assertThat(response.table().keySchema())
                .extracting(KeySchemaElement::attributeName)
                .containsExactly("PK", "SK");
        assertThat(response.table().globalSecondaryIndexes())
                .extracting(gsi -> gsi.indexName())
                .containsExactlyInAnyOrder("GSI1", "GSI2");
    }
}
