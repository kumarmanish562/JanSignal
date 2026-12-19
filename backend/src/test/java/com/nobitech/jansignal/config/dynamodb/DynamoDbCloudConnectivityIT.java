package com.nobitech.jansignal.config.dynamodb;

import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableResponse;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndexDescription;
import software.amazon.awssdk.services.dynamodb.model.IndexStatus;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.TableStatus;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-cloud")
@SpringBootTest
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.reconciliation.worker.enabled=false"
})
class DynamoDbCloudConnectivityIT {

    @Autowired
    private DynamoDbClient dynamoDbClient;

    @Autowired
    private DynamoDbEnhancedClient dynamoDbEnhancedClient;

    @Autowired
    private DynamoDbProperties dynamoDbProperties;

    @Autowired
    private AwsServicesProperties awsServicesProperties;

    @Autowired
    private AwsCredentialsProvider awsCredentialsProvider;

    @Test
    void connectsToCloudDynamoDbAndVerifiesCoreTableSchema() {
        assertThat(dynamoDbClient).isNotNull();
        assertThat(dynamoDbEnhancedClient).isNotNull();
        assertThat(awsServicesProperties.getEnvironment()).isEqualTo(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        assertThat(awsServicesProperties.getProfile()).isEqualTo("jansignal-dev");
        assertThat(dynamoDbProperties.getMode()).isEqualTo(DynamoDbProperties.ConnectionMode.CLOUD);
        assertThat(dynamoDbProperties.getRegion()).isEqualTo("ap-south-1");
        assertThat(dynamoDbProperties.getTableName()).isEqualTo("jansignal-dev-core");
        assertThat(dynamoDbProperties.getEndpoint()).isNull();
        assertThat(awsCredentialsProvider).isInstanceOf(ProfileCredentialsProvider.class);

        DescribeTableResponse response = dynamoDbClient.describeTable(
                req -> req.tableName(dynamoDbProperties.getTableName()));

        assertThat(response.table().tableName()).isEqualTo("jansignal-dev-core");
        assertThat(response.table().tableStatus()).isEqualTo(TableStatus.ACTIVE);
        assertThat(response.table().billingModeSummary().billingMode()).isEqualTo(BillingMode.PAY_PER_REQUEST);
        assertThat(response.table().keySchema())
                .extracting(KeySchemaElement::attributeName)
                .containsExactly("PK", "SK");

        GlobalSecondaryIndexDescription gsi1 = response.table().globalSecondaryIndexes().stream()
                .filter(g -> "GSI1".equals(g.indexName()))
                .findFirst()
                .orElseThrow();
        assertThat(gsi1.indexStatus()).isEqualTo(IndexStatus.ACTIVE);
        assertThat(gsi1.keySchema()).extracting(KeySchemaElement::attributeName).containsExactly("GSI1PK", "GSI1SK");
        assertThat(gsi1.projection().projectionType()).isEqualTo(ProjectionType.INCLUDE);
        assertThat(gsi1.projection().nonKeyAttributes()).hasSize(15);

        GlobalSecondaryIndexDescription gsi2 = response.table().globalSecondaryIndexes().stream()
                .filter(g -> "GSI2".equals(g.indexName()))
                .findFirst()
                .orElseThrow();
        assertThat(gsi2.indexStatus()).isEqualTo(IndexStatus.ACTIVE);
        assertThat(gsi2.keySchema()).extracting(KeySchemaElement::attributeName).containsExactly("GSI2PK", "GSI2SK");
        assertThat(gsi2.projection().projectionType()).isEqualTo(ProjectionType.INCLUDE);
        assertThat(gsi2.projection().nonKeyAttributes()).hasSize(6);
    }
}
