package com.nobitech.jansignal.config.dynamodb;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

import static org.assertj.core.api.Assertions.assertThat;

class DynamoDbConfigTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(UserConfigurations.of(DynamoDbConfig.class));

    @Test
    void doesNotCreateBeansWhenDisabled() {
        contextRunner
                .withPropertyValues("jansignal.dynamodb.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DynamoDbClient.class);
                    assertThat(context).doesNotHaveBean(DynamoDbEnhancedClient.class);
                });
    }

    @Test
    void createsClientsForValidLocalConfiguration() {
        contextRunner
                .withPropertyValues(
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=http://localhost:8000"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(DynamoDbClient.class);
                    assertThat(context).hasSingleBean(DynamoDbEnhancedClient.class);
                });
    }

    @Test
    void failsWhenLocalEndpointIsMissing() {
        contextRunner
                .withPropertyValues(
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWhenLocalEndpointIsNonLoopback() {
        contextRunner
                .withPropertyValues(
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=https://dynamodb.ap-south-1.amazonaws.com"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWhenRegionIsMissing() {
        contextRunner
                .withPropertyValues(
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=http://localhost:8000"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWhenTableNameIsMissing() {
        contextRunner
                .withPropertyValues(
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.endpoint=http://localhost:8000"
                )
                .run(context -> assertThat(context).hasFailed());
    }
}
