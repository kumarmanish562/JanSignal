package com.nobitech.jansignal.common.persistence;

import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class DynamoDbLocalMappingIT {

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;

    @Autowired
    private DynamoDbProperties properties;

    @Test
    void persistsAndDeletesIsolatedCurrentPublicationFixture() {
        DynamoDbTable<CurrentPublicationItem> table = enhancedClient.table(
                properties.getTableName(),
                TableSchema.fromBean(CurrentPublicationItem.class));

        String annId = UUID.randomUUID().toString();
        DynamoDbKey key = DynamoDbKeyFactory.currentPublicationKey("map-tenant", "map-venue", annId);

        CurrentPublicationItem item = new CurrentPublicationItem();
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setAnnouncementId(annId);
        item.setTenantId("map-tenant");
        item.setVenueId("map-venue");
        item.setPublishedVersionNumber(1);
        item.setPublicationRevision(1L);
        item.setTitle("Mapping Fixture");
        item.setDomainAttributes(Map.of("gate", "B12"));
        item.setPublishedAt(Instant.now());

        table.putItem(item);
        try {
            CurrentPublicationItem loaded = table.getItem(Key.builder()
                    .partitionValue(key.pk())
                    .sortValue(key.sk())
                    .build());

            assertThat(loaded).isNotNull();
            assertThat(loaded.getPk()).isEqualTo(key.pk());
            assertThat(loaded.getSk()).isEqualTo("CURRENT");
            assertThat(loaded.getDomainAttributes()).containsEntry("gate", "B12");
        } finally {
            table.deleteItem(Key.builder()
                    .partitionValue(key.pk())
                    .sortValue(key.sk())
                    .build());
        }
    }
}
