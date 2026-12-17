package com.nobitech.jansignal.publication.persistence;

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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class CurrentPublicationRepository {

    private final DynamoDbTable<CurrentPublicationItem> table;
    private final DynamoDbIndex<CurrentPublicationItem> gsi1;

    public CurrentPublicationRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(CurrentPublicationItem.class));
        this.gsi1 = table.index("GSI1");
    }

    public Optional<CurrentPublicationItem> findCurrent(String tenantId, String venueId, String announcementId) {
        DynamoDbKey key = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, announcementId);
        CurrentPublicationItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public PagedResult<CurrentPublicationItem> listPublicFeed(
            String tenantId, String venueId, Instant now, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        String gsi1Pk = "PUBFEED#" + t + "#" + v;

        Page<CurrentPublicationItem> page = gsi1.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi1Pk).build()))
                .limit(boundedLimit)
                .exclusiveStartKey(exclusiveStartKey))
                .stream()
                .findFirst()
                .orElse(null);

        if (page == null) {
            return new PagedResult<>(List.of(), null);
        }

        List<CurrentPublicationItem> validated = new ArrayList<>();
        Set<String> seenAnnouncementIds = new LinkedHashSet<>();
        for (CurrentPublicationItem candidate : page.items()) {
            if (candidate.getAnnouncementId() == null || !seenAnnouncementIds.add(candidate.getAnnouncementId())) {
                continue;
            }
            Optional<CurrentPublicationItem> authoritative = findCurrent(t, v, candidate.getAnnouncementId());
            if (authoritative.isPresent()) {
                CurrentPublicationItem current = authoritative.get();
                if (current.getExpiresAt() == null || current.getExpiresAt().isAfter(now)) {
                    validated.add(current);
                }
            }
        }
        return new PagedResult<>(validated, page.lastEvaluatedKey());
    }
}
