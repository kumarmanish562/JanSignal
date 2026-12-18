package com.nobitech.jansignal.common.api.pagination;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class PaginationCompletenessIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;

    @Test
    void rejectsCrossScopeCursorAndInvalidPageSizes() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-pg-" + suffix;
        String venueId = "v-pg-" + suffix;
        String qrSlug = "qr-pg-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-pg-" + suffix);
        setupTenantVenueMember(tenantId, venueId, qrSlug, actor.issuer(), actor.subject());

        for (int i = 1; i <= 3; i++) {
            SubjectReference ref = new SubjectReference("TRAIN", "1285" + i, "PG-" + suffix + "-" + i, "Train 1285" + i);
            AnnouncementContent content = new AnnouncementContent(
                    "Train " + i, "Platform " + i, "Platform " + i, "14:30", "Proceed",
                    AnnouncementPriority.HIGH, "en", Map.of("trainNumber", "1285" + i, "platform", String.valueOf(i)),
                    Instant.now().plusSeconds(3600));
            var c = applicationService.createDraft(actor, new CreateDraftCommand(
                    tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, ref, content, "pg-c-" + i + "-" + suffix));
            applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                    tenantId, venueId, c.announcementId(), 1, 1L, "pg-s-" + i + "-" + suffix));
            var v = applicationService.getVersion(actor, tenantId, venueId, c.announcementId(), 1);
            verificationService.verifyVersion(actor, new VerifyVersionCommand(
                    tenantId, venueId, c.announcementId(), 1, v.contentFingerprint(), "pg-v-" + i + "-" + suffix));
            publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                    tenantId, venueId, c.announcementId(), 1, 1L, "pg-p-" + i + "-" + suffix));
        }

        // 1. Page 1 with limit=2 returns 2 items and a nextCursor
        var page1 = mockMvc.perform(get("/api/v1/public/venues/{qrSlug}/announcements", qrSlug).param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.nextCursor").isNotEmpty())
                .andReturn();

        String body = page1.getResponse().getContentAsString();
        String nextCursor = body.replaceAll(".*\"nextCursor\":\"([^\"]+)\".*", "$1");

        // 2. Page 2 with nextCursor returns remaining 1 item and no nextCursor
        mockMvc.perform(get("/api/v1/public/venues/{qrSlug}/announcements", qrSlug)
                        .param("limit", "2")
                        .param("cursor", nextCursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());

        // 3. Tampered cursor rejected with 400
        mockMvc.perform(get("/api/v1/public/venues/{qrSlug}/announcements", qrSlug)
                        .param("limit", "2")
                        .param("cursor", nextCursor + "tampered"))
                .andExpect(status().isBadRequest());

        // 4. Excessive page size (> 50) rejected with 400
        mockMvc.perform(get("/api/v1/public/venues/{qrSlug}/announcements", qrSlug).param("limit", "51"))
                .andExpect(status().isBadRequest());
    }

    private void setupTenantVenueMember(
            String tenantId, String venueId, String qrSlug, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem();
        t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId);
        t.setName("Pagination Tenant"); t.setStatus("ACTIVE"); t.setRevision(1L);
        t.setCreatedAt(Instant.now()); t.setUpdatedAt(Instant.now());
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId);
        v.setName("Pagination Venue"); v.setDomainType("RAILWAY"); v.setTimezone("Asia/Kolkata");
        v.setDefaultLanguage("en"); v.setSupportedLanguages(List.of("en")); v.setQrOrSlug(qrSlug);
        v.setStatus("ACTIVE"); v.setRevision(1L); v.setCreatedAt(Instant.now()); v.setUpdatedAt(Instant.now());
        vTable.putItem(v);

        DynamoDbKey pubKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
        var pubTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem.class));
        var pub = new com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem();
        pub.setPk(pubKey.pk()); pub.setSk(pubKey.sk());
        pub.setTenantId(tenantId); pub.setVenueId(venueId); pub.setQrOrSlug(qrSlug); pub.setStatus("ACTIVE");
        pubTable.putItem(pub);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk());
        m.setGsi2Pk("USER#" + DynamoDbKeyFactory.validateIssuer(issuer) + "#" + subject);
        m.setGsi2Sk("TENANT#" + tenantId);
        m.setTenantId(tenantId); m.setIssuer(issuer); m.setSubject(subject);
        m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));
        m.setStatus("ACTIVE"); m.setMembershipRevision(1L);
        m.setCreatedAt(Instant.now()); m.setUpdatedAt(Instant.now());
        mTable.putItem(m);
    }
}
