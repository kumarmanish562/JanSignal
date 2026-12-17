package com.nobitech.jansignal.common.persistence;

import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbIndex;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.GetItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.enhanced.dynamodb.model.PageIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RepositoryUnitTests {

    @SuppressWarnings("unchecked")
    @Test
    void tenantRepositoryReturnsEmptyWhenMissingAndPropagatesDbFailure() {
        DynamoDbEnhancedClient client = mock(DynamoDbEnhancedClient.class);
        DynamoDbTable<TenantItem> table = mock(DynamoDbTable.class);
        when(client.table(eq("jansignal-local-core"), any(TableSchema.class))).thenReturn(table);

        DynamoDbProperties props = new DynamoDbProperties();
        props.setTableName("jansignal-local-core");
        TenantRepository repo = new TenantRepository(client, props);

        when(table.getItem(any(Consumer.class))).thenReturn(null);
        assertThat(repo.findById("t1")).isEmpty();

        when(table.getItem(any(Consumer.class))).thenThrow(DynamoDbException.builder().message("Unavailable").build());
        assertThatThrownBy(() -> repo.findById("t1")).isInstanceOf(DynamoDbException.class);
    }

    @SuppressWarnings("unchecked")
    @Test
    void publicFeedRevalidatesCandidatesAndExcludesExpiredOrMissingCurrent() {
        DynamoDbEnhancedClient client = mock(DynamoDbEnhancedClient.class);
        DynamoDbTable<CurrentPublicationItem> table = mock(DynamoDbTable.class);
        DynamoDbIndex<CurrentPublicationItem> gsi1 = mock(DynamoDbIndex.class);
        when(client.table(eq("jansignal-local-core"), any(TableSchema.class))).thenReturn(table);
        when(table.index("GSI1")).thenReturn(gsi1);

        DynamoDbProperties props = new DynamoDbProperties();
        props.setTableName("jansignal-local-core");
        CurrentPublicationRepository repo = new CurrentPublicationRepository(client, props);

        CurrentPublicationItem c1 = new CurrentPublicationItem();
        c1.setAnnouncementId("a1");
        CurrentPublicationItem c2 = new CurrentPublicationItem();
        c2.setAnnouncementId("a2");
        CurrentPublicationItem c3 = new CurrentPublicationItem();
        c3.setAnnouncementId("a3");

        Page<CurrentPublicationItem> page = Page.create(List.of(c1, c2, c3));
        PageIterable<CurrentPublicationItem> iterable = mock(PageIterable.class);
        when(iterable.stream()).thenReturn(Stream.of(page));
        when(gsi1.query(any(Consumer.class))).thenReturn(iterable);

        Instant now = Instant.parse("2026-12-17T12:00:00Z");
        CurrentPublicationItem valid = new CurrentPublicationItem();
        valid.setAnnouncementId("a1");
        valid.setTitle("Authoritative");
        valid.setExpiresAt(now.plusSeconds(3600));

        CurrentPublicationItem expired = new CurrentPublicationItem();
        expired.setAnnouncementId("a2");
        expired.setExpiresAt(now.minusSeconds(10));

        when(table.getItem(any(Consumer.class))).thenReturn(valid, expired, null);

        PagedResult<CurrentPublicationItem> result = repo.listPublicFeed("t1", "v1", now, 20, null);
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().getTitle()).isEqualTo("Authoritative");
    }
}
