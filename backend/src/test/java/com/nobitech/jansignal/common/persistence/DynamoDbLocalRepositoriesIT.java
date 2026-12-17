package com.nobitech.jansignal.common.persistence;

import com.nobitech.jansignal.announcement.persistence.AnnouncementItem;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
import com.nobitech.jansignal.audit.persistence.AuditEventItem;
import com.nobitech.jansignal.audit.persistence.AuditEventRepository;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class DynamoDbLocalRepositoriesIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private TenantRepository tenantRepo;
    @Autowired private VenueRepository venueRepo;
    @Autowired private PublicVenueLookupRepository lookupRepo;
    @Autowired private OperatorMembershipRepository membershipRepo;
    @Autowired private AnnouncementRepository announcementRepo;
    @Autowired private CurrentPublicationRepository publicationRepo;
    @Autowired private AuditEventRepository auditRepo;

    @Test
    void verifiesScopedRepositoryOperationsAgainstDynamoDbLocal() {
        String tenantId = "t-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String annId = UUID.randomUUID().toString();
        String slug = "qr-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbTable<AnnouncementItem> aTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AnnouncementItem.class));
        DynamoDbTable<AnnouncementVersionItem> avTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AnnouncementVersionItem.class));
        DynamoDbTable<CurrentPublicationItem> cpTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(CurrentPublicationItem.class));
        DynamoDbTable<AuditEventItem> auTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(AuditEventItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(slug);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, "https://cognito.local/pool1", "user-1");
        DynamoDbKey aKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, annId);
        DynamoDbKey avKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, annId, 1);
        DynamoDbKey cpKey = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, annId);
        DynamoDbKey auKey = DynamoDbKeyFactory.auditEventKey(tenantId, venueId, annId, now, "evt-1");

        try {
            TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
            tTable.putItem(t);

            VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setStatus("ACTIVE");
            vTable.putItem(v);

            PublicVenueLookupItem l = new PublicVenueLookupItem(); l.setPk(lKey.pk()); l.setSk(lKey.sk()); l.setTenantId(tenantId); l.setVenueId(venueId); l.setQrOrSlug(slug);
            lTable.putItem(l);

            OperatorMembershipItem m = new OperatorMembershipItem(); m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE"); m.setRoles(Set.of("VERIFIER"));
            mTable.putItem(m);

            AnnouncementItem a = new AnnouncementItem(); a.setPk(aKey.pk()); a.setSk(aKey.sk()); a.setAnnouncementId(annId); a.setLatestCreatedVersion(1);
            aTable.putItem(a);

            AnnouncementVersionItem av = new AnnouncementVersionItem(); av.setPk(avKey.pk()); av.setSk(avKey.sk()); av.setAnnouncementId(annId); av.setVersionNumber(1);
            avTable.putItem(av);

            CurrentPublicationItem cp = new CurrentPublicationItem(); cp.setPk(cpKey.pk()); cp.setSk(cpKey.sk()); cp.setAnnouncementId(annId); cp.setTitle("Live"); cp.setExpiresAt(now.plusSeconds(600));
            cp.setGsi1Pk("PUBFEED#" + tenantId + "#" + venueId); cp.setGsi1Sk("1#" + DynamoDbKeyFactory.formatUtcTimestamp(now) + "#" + annId);
            cpTable.putItem(cp);

            AuditEventItem au = new AuditEventItem(); au.setPk(auKey.pk()); au.setSk(auKey.sk()); au.setEventId("evt-1"); au.setAction("ANNOUNCEMENT_PUBLISHED");
            auTable.putItem(au);

            assertThat(tenantRepo.findById(tenantId)).isPresent();
            assertThat(venueRepo.findById(tenantId, venueId)).isPresent();
            assertThat(venueRepo.listByTenant(tenantId, 10, null).items()).hasSize(1);
            assertThat(lookupRepo.findByQrOrSlug(slug)).isPresent();
            assertThat(membershipRepo.findMembership(tenantId, "https://cognito.local/pool1", "user-1")).isPresent();
            assertThat(announcementRepo.findMeta(tenantId, venueId, annId)).isPresent();
            assertThat(announcementRepo.findVersion(tenantId, venueId, annId, 1)).isPresent();
            assertThat(announcementRepo.listVersionHistory(tenantId, venueId, annId, true, 10, null).items()).hasSize(1);
            assertThat(publicationRepo.findCurrent(tenantId, venueId, annId)).isPresent();
            assertThat(publicationRepo.listPublicFeed(tenantId, venueId, now, 10, null).items()).hasSize(1);
            assertThat(auditRepo.listByAnnouncement(tenantId, venueId, annId, true, 10, null).items()).hasSize(1);
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            lTable.deleteItem(Key.builder().partitionValue(lKey.pk()).sortValue(lKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
            aTable.deleteItem(Key.builder().partitionValue(aKey.pk()).sortValue(aKey.sk()).build());
            avTable.deleteItem(Key.builder().partitionValue(avKey.pk()).sortValue(avKey.sk()).build());
            cpTable.deleteItem(Key.builder().partitionValue(cpKey.pk()).sortValue(cpKey.sk()).build());
            auTable.deleteItem(Key.builder().partitionValue(auKey.pk()).sortValue(auKey.sk()).build());
        }
    }
}
