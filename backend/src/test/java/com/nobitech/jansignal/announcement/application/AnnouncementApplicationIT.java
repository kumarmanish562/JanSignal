package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.EditDraftCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class AnnouncementApplicationIT {

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;
    @Autowired
    private DynamoDbProperties properties;
    @Autowired
    private AnnouncementApplicationService appService;

    @Test
    void executesEndToEndApplicationDraftEditSubmitAndCorrectionWorkflow() {
        String tenantId = "app-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String unauthVenue = "vu-" + UUID.randomUUID().toString().substring(0, 8);
        ActorIdentity actor = new ActorIdentity("https://cognito.local/pool1", "op-app");
        Instant exp = Instant.now().plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey vuKey = DynamoDbKeyFactory.venueKey(tenantId, unauthVenue);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, actor.issuer(), actor.subject());

        TenantItem t = new TenantItem();
        t.setPk(tKey.pk());
        t.setSk(tKey.sk());
        t.setTenantId(tenantId);
        t.setStatus("ACTIVE");
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk());
        v.setSk(vKey.sk());
        v.setTenantId(tenantId);
        v.setVenueId(venueId);
        v.setDomainType("HOSPITAL");
        v.setStatus("ACTIVE");
        VenueItem vu = new VenueItem();
        vu.setPk(vuKey.pk());
        vu.setSk(vuKey.sk());
        vu.setTenantId(tenantId);
        vu.setVenueId(unauthVenue);
        vu.setDomainType("HOSPITAL");
        vu.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk());
        m.setSk(mKey.sk());
        m.setTenantId(tenantId);
        m.setStatus("ACTIVE");
        m.setMembershipRevision(1L);
        m.setRoles(Set.of("OPERATOR"));
        m.setVenueIds(Set.of(venueId));

        tTable.putItem(t);
        vTable.putItem(v);
        vTable.putItem(vu);
        mTable.putItem(m);

        try {
            SubjectReference subj = new SubjectReference("TOKEN", "Q102", "2026-12-17-AM", "Token Q102");
            AnnouncementContent c1 = new AnnouncementContent("OPD Delay", "Room 201", "Room 201", "10:00", "Wait",
                    AnnouncementPriority.NORMAL, "en", Map.of("department", "Orthopedics"), exp);

            // Unauthorized venue rejected
            assertThatThrownBy(() -> appService.createDraft(actor,
                    new CreateDraftCommand(tenantId, unauthVenue, AnnouncementCategory.QUEUE_UPDATE, subj, c1,
                            "k-unauth")))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);

            // 1. Create Draft
            AnnouncementOperationResult created = appService.createDraft(actor,
                    new CreateDraftCommand(tenantId, venueId, AnnouncementCategory.QUEUE_UPDATE, subj, c1, "k-1"));
            assertThat(created.versionNumber()).isEqualTo(1);

            // 2. Edit Draft
            AnnouncementContent c1Edited = new AnnouncementContent("OPD Room Change", "Moved to Room 204", "Room 204",
                    "10:15", "Proceed", AnnouncementPriority.HIGH, "en", Map.of("department", "Orthopedics"), exp);
            AnnouncementOperationResult edited = appService.editDraft(actor,
                    new EditDraftCommand(tenantId, venueId, created.announcementId(), 1, 1L, c1Edited, "k-2"));
            assertThat(edited.revision()).isEqualTo(2L);
            assertThat(
                    appService.getVersion(actor, tenantId, venueId, created.announcementId(), 1).content().location())
                    .isEqualTo("Room 204");

            // 3. Submit for Verification
            AnnouncementOperationResult submitted = appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, created.announcementId(), 1, 2L, "k-3"));
            assertThat(submitted.verificationStatus()).isEqualTo(VerificationStatus.PENDING_VERIFICATION);

            // 4. Allocate Correction Version
            AnnouncementContent c2 = new AnnouncementContent("OPD Room 205", "Moved to Room 205", "Room 205", "10:30",
                    "Proceed", AnnouncementPriority.HIGH, "en", Map.of("department", "Orthopedics"), exp);
            AnnouncementOperationResult corr = appService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, created.announcementId(), 1L, c2, "k-4"));
            assertThat(corr.versionNumber()).isEqualTo(2);
            assertThat(appService.listVersionHistory(actor, tenantId, venueId, created.announcementId(), true, 10, null)
                    .items()).hasSize(2);
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vuKey.pk()).sortValue(vuKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
        }
    }
}
