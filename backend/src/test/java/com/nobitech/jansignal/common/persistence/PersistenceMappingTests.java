package com.nobitech.jansignal.common.persistence;

import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PersistenceMappingTests {

    @Test
    void mapsCurrentPublicationAndOmitsNullSparseGsiKeys() {
        TableSchema<CurrentPublicationItem> schema = TableSchema.fromBean(CurrentPublicationItem.class);
        CurrentPublicationItem item = new CurrentPublicationItem();
        item.setPk("TENANT#apollo#VENUE#delhi#ANN#a1");
        item.setSk("CURRENT");
        item.setPublishedVersionNumber(2);
        item.setPublicationRevision(3L);
        item.setTitle("OPD Room Change");
        item.setDomainAttributes(Map.of("department", "Orthopedics", "room", "204"));
        item.setPublishedAt(Instant.parse("2026-12-17T10:00:00Z"));

        Map<String, AttributeValue> map = schema.itemToMap(item, true);
        assertThat(map).containsKey("PK").containsKey("SK");
        assertThat(map).doesNotContainKey("GSI1PK").doesNotContainKey("GSI2PK");
        assertThat(map.get("publicationRevision").n()).isEqualTo("3");

        CurrentPublicationItem roundTrip = schema.mapToItem(map);
        assertThat(roundTrip.getTitle()).isEqualTo("OPD Room Change");
        assertThat(roundTrip.getDomainAttributes()).containsEntry("room", "204");
    }

    @Test
    void mapsAnnouncementVersionWithSparseGsi1() {
        TableSchema<AnnouncementVersionItem> schema = TableSchema.fromBean(AnnouncementVersionItem.class);
        AnnouncementVersionItem version = new AnnouncementVersionItem();
        version.setPk("TENANT#igia#VENUE#t3#ANN#a2");
        version.setSk("VERSION#000001");
        version.setGsi1Pk("VERIFYQ#igia#t3");
        version.setGsi1Sk("2026-12-17T10:00:00.000Z#a2#000001");
        version.setDraftRevision(1L);

        Map<String, AttributeValue> map = schema.itemToMap(version, true);
        assertThat(map.get("GSI1PK").s()).isEqualTo("VERIFYQ#igia#t3");
        assertThat(map.get("draftRevision").n()).isEqualTo("1");
    }
}
