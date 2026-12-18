package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class ReconciliationWorkerLeasingIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private ReconciliationWorkRepository workRepository;

    @Test
    void atomicClaimLeaseExpirationAndStaleWorkerFencing() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-wl-" + suffix;
        String venueId = "v-wl-" + suffix;
        String workId = DynamoDbKeyFactory.reconciliationWorkId(
                tenantId, venueId, "ann-" + suffix, 1, "fp-" + suffix, "RECONCILE_VERIFIED_VERSION");
        DynamoDbKey key = DynamoDbKeyFactory.reconciliationWorkKey(tenantId, venueId, workId);

        DynamoDbTable<ReconciliationWorkItem> table = enhancedClient.table(
                properties.getTableName(), TableSchema.fromBean(ReconciliationWorkItem.class));
        Instant now = Instant.now();

        ReconciliationWorkItem item = new ReconciliationWorkItem();
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setWorkId(workId);
        item.setTenantId(tenantId);
        item.setVenueId(venueId);
        item.setAnnouncementId("ann-" + suffix);
        item.setVersionNumber(1);
        item.setContentFingerprint("fp-" + suffix);
        item.setWorkType("RECONCILE_VERIFIED_VERSION");
        item.setStatus("PENDING");
        item.setAttemptCount(0);
        item.setWorkRevision(1L);
        item.setCreatedAt(now);
        item.setUpdatedAt(now);
        table.putItem(item);

        // 1. Worker 1 claims with an already-expired lease
        ReconciliationWorkItem w1Copy = workRepository.findById(tenantId, venueId, workId).orElseThrow();
        assertThat(workRepository.tryClaimWork(w1Copy, 1L, "worker-1", "claim-1", now, now.minusSeconds(5))).isTrue();

        // 2. Worker 2 cannot claim with stale revision 1
        ReconciliationWorkItem staleCopy = workRepository.findById(tenantId, venueId, workId).orElseThrow();
        assertThat(workRepository.tryClaimWork(staleCopy, 1L, "worker-2", "claim-bad", now, now.plusSeconds(60))).isFalse();

        // 3. Worker 2 recovers expired lease at revision 2
        ReconciliationWorkItem w2Copy = workRepository.findById(tenantId, venueId, workId).orElseThrow();
        assertThat(workRepository.tryClaimWork(w2Copy, 2L, "worker-2", "claim-2", now, now.plusSeconds(60))).isTrue();

        // 4. Stale Worker 1 cannot overwrite Worker 2's claim
        w1Copy.setStatus("COMPLETED");
        assertThatThrownBy(() -> workRepository.updateWithClaim(w1Copy, 2L, "claim-1"))
                .isInstanceOf(ConditionalCheckFailedException.class);
    }
}
