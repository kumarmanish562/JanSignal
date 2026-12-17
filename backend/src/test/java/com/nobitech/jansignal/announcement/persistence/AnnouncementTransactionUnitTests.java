package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.IdempotencyRepository;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnnouncementTransactionUnitTests {

    @Test
    void contentFingerprintIsDeterministicRegardlessOfMapOrder() {
        SubjectReferenceEmbeddable subj = new SubjectReferenceEmbeddable();
        subj.setSubjectType("TRAIN");
        subj.setSubjectIdentifier("12855");
        subj.setOccurrenceKey("DEMO-001");
        Instant exp = Instant.parse("2026-12-17T18:00:00Z");

        String fp1 = FingerprintUtils.contentFingerprint(
                "Title", "Msg", "Platform 2", "10:00", "Board", "DELAY", "HIGH",
                Map.of("a", "1", "b", "2"), subj, exp);
        String fp2 = FingerprintUtils.contentFingerprint(
                "Title", "Msg", "Platform 2", "10:00", "Board", "DELAY", "HIGH",
                Map.of("b", "2", "a", "1"), subj, exp);

        assertThat(fp1).isEqualTo(fp2).hasSize(64);
    }

    @Test
    void mapsTransactionCanceledExceptionToBusinessConflict() {
        DynamoDbClient client = mock(DynamoDbClient.class);
        IdempotencyRepository idemRepo = mock(IdempotencyRepository.class);
        when(idemRepo.findRecord(any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder().message("Canceled").build());

        DynamoDbProperties props = new DynamoDbProperties();
        props.setTableName("jansignal-local-core");
        AnnouncementTransactionRepository repo = new AnnouncementTransactionRepository(client, props, idemRepo);

        var actor = new AnnouncementTransactionRepository.ActorContext("iss", "sub", 1L, "OPERATOR");
        assertThatThrownBy(() -> repo.createInitialDraft(
                "t1", "v1", "a1", "RAILWAY", "DELAY", null,
                "T", "M", "L", "10:00", "Act", "HIGH", "en", Map.of(),
                Instant.now().plusSeconds(3600), actor, "k1", "hash1", Instant.now()))
                .isInstanceOf(BusinessConflictException.class);
    }
}
