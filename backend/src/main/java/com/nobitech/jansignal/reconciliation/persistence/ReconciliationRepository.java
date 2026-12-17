package com.nobitech.jansignal.reconciliation.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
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
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationRepository {

    private final DynamoDbTable<ReconciliationRecordItem> reconTable;
    private final DynamoDbIndex<ReconciliationRecordItem> gsi1;
    private final DynamoDbIndex<CurrentPublicationItem> gsi2Subject;

    public ReconciliationRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.reconTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(ReconciliationRecordItem.class));
        this.gsi1 = reconTable.index("GSI1");
        DynamoDbTable<CurrentPublicationItem> pubTable = enhancedClient.table(
                properties.getTableName(), TableSchema.fromBean(CurrentPublicationItem.class));
        this.gsi2Subject = pubTable.index("GSI2");
    }

    public Optional<ReconciliationRecordItem> findById(String tenantId, String venueId, String reconId) {
        DynamoDbKey key = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId, reconId);
        ReconciliationRecordItem item = reconTable.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public List<CurrentPublicationItem> findSubjectCandidates(
            String tenantId, String venueId, String subjectType, String subjectIdentifierOrNull, String occurrenceKey) {
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        String st = DynamoDbKeyFactory.validateId(subjectType, "subjectType", 32).toUpperCase(Locale.ROOT);
        String si = (subjectIdentifierOrNull == null || subjectIdentifierOrNull.isBlank())
                ? "NONE"
                : DynamoDbKeyFactory.validateId(subjectIdentifierOrNull, "subjectIdentifier", 64);
        String occ = DynamoDbKeyFactory.validateId(occurrenceKey, "occurrenceKey", 64);
        String gsi2Pk = "SUBJ#" + t + "#" + v + "#" + st + "#" + si + "#" + occ;

        Page<CurrentPublicationItem> page = gsi2Subject.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi2Pk).build()))
                .limit(25))
                .stream()
                .findFirst()
                .orElse(null);
        return page == null ? List.of() : page.items();
    }

    public PagedResult<ReconciliationRecordItem> listConflictQueue(
            String tenantId, String venueId, int limit, Map<String, AttributeValue> exclusiveStartKey) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        String t = DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36);
        String v = DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
        String gsi1Pk = "CONFLICTQ#" + t + "#" + v;
        Page<ReconciliationRecordItem> page = gsi1.query(r -> r
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(gsi1Pk).build()))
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
}
