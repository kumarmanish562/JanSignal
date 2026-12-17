package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.application.AnnouncementWithdrawalService;
import com.nobitech.jansignal.announcement.application.command.WithdrawPublicationCommand;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://localhost:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class PublicAnnouncementApiIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;

    @Autowired
    private DynamoDbProperties properties;

    @Autowired
    private AnnouncementWithdrawalService withdrawalService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void fullPublicLifecycleRailwaySupersessionAndWithdrawal() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-pub-" + suffix;
        String venueId = "v-pub-" + suffix;
        String qrSlug = "demo-pub-" + suffix;
        String issuer = "https://cognito.example.com/pool";
        String subject = "op-pub-" + suffix;

        setupTenantVenueAndMember(tenantId, venueId, qrSlug, "Demo Central Station", "RAILWAY", "ACTIVE", "ACTIVE", issuer, subject);

        var jwtPost = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subject))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        // 1. Anonymous venue retrieval
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueName").value("Demo Central Station"))
                .andExpect(jsonPath("$.domainType").value("RAILWAY"))
                .andExpect(jsonPath("$.qrSlug").value(qrSlug));

        // 2. Initial public feed is empty
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        String baseOpUrl = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/announcements";
        String expiresAt = Instant.now().plusSeconds(3600).toString();
        String createBody = """
                {
                  "category": "PLATFORM_CHANGE",
                  "subject": {
                    "subjectType": "TRAIN",
                    "subjectIdentifier": "12855",
                    "occurrenceKey": "DEMO-001",
                    "displayLabel": "Train 12855"
                  },
                  "content": {
                    "title": "Platform information",
                    "message": "Train 12855 will arrive at Platform 2.",
                    "location": "Platform 2",
                    "requiredAction": "Proceed to Platform 2.",
                    "priority": "HIGH",
                    "sourceLanguage": "en",
                    "expiresAt": "%s",
                    "domainAttributes": {"trainNumber": "12855", "platform": "2"}
                  }
                }
                """.formatted(expiresAt);

        MvcResult createRes = mockMvc.perform(post(baseOpUrl)
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-create-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String announcementId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .get("announcementId").asText();

        // Draft is absent from public feed
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        // Submit V1
        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/1/submit")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-sub1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedDraftRevision\": 1}"))
                .andExpect(status().isOk());

        // Pending verification is absent from public feed
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        // Get V1 fingerprint and verify V1
        String v1Json = mockMvc.perform(get(baseOpUrl + "/" + announcementId + "/versions/1").with(jwtPost))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String v1Fp = objectMapper.readTree(v1Json).get("contentFingerprint").asText();

        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/1/verify")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-ver1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedContentFingerprint\": \"" + v1Fp + "\", \"reason\": \"Confirmed\"}"))
                .andExpect(status().isOk());

        // Verified but unpublished is absent from public feed
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        // Publish V1
        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/1/publish")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-pub1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedAggregateRevision\": 1}"))
                .andExpect(status().isOk());

        // Public feed now returns Platform 2
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].location").value("Platform 2"))
                .andExpect(jsonPath("$.items[0].publishedVersionNumber").value(1));

        // Current announcement detail returns V1
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements/" + announcementId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").value("Platform 2"))
                .andExpect(jsonPath("$.publishedVersionNumber").value(1));

        // Allocate V2 (Platform 4)
        String v2Body = """
                {
                  "expectedAggregateRevision": 2,
                  "content": {
                    "title": "Platform correction",
                    "message": "Train 12855 will now arrive at Platform 4.",
                    "location": "Platform 4",
                    "requiredAction": "Proceed to Platform 4.",
                    "priority": "HIGH",
                    "sourceLanguage": "en",
                    "expiresAt": "%s",
                    "domainAttributes": {"trainNumber": "12855", "platform": "4"}
                  }
                }
                """.formatted(expiresAt);
        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-v2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(v2Body))
                .andExpect(status().isCreated());

        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/2/submit")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-sub2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedDraftRevision\": 1}"))
                .andExpect(status().isOk());

        String v2Json = mockMvc.perform(get(baseOpUrl + "/" + announcementId + "/versions/2").with(jwtPost))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String v2Fp = objectMapper.readTree(v2Json).get("contentFingerprint").asText();

        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/2/verify")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-ver2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedContentFingerprint\": \"" + v2Fp + "\", \"reason\": \"Confirmed Platform 4\"}"))
                .andExpect(status().isOk());

        // Seed pending conflict & resolve for V2
        String reconId = "recon-pub-" + suffix;
        DynamoDbTable<ReconciliationRecordItem> rTable = enhancedClient.table(
                properties.getTableName(), TableSchema.fromBean(ReconciliationRecordItem.class));
        DynamoDbKey rKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId, reconId);
        ReconciliationRecordItem recon = new ReconciliationRecordItem();
        recon.setPk(rKey.pk());
        recon.setSk(rKey.sk());
        recon.setReconciliationId(reconId);
        recon.setTenantId(tenantId);
        recon.setVenueId(venueId);
        recon.setStatus("PENDING");
        recon.setCreatedAt(Instant.now());
        rTable.putItem(recon);

        String resolveUrl = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId
                + "/reconciliation/conflicts/" + reconId + "/resolve";
        mockMvc.perform(post(resolveUrl)
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-res-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "resolutionType": "APPROVE_SUPERSESSION",
                                  "selectedAnnouncementId": "%s",
                                  "selectedVersion": 2,
                                  "expectedPublicationRevision": 1,
                                  "reason": "Platform 4 confirmed."
                                }
                                """.formatted(announcementId)))
                .andExpect(status().isOk());

        // Platform 2 remains authoritative before supersession
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].location").value("Platform 2"));

        // Execute atomic supersession
        mockMvc.perform(post(baseOpUrl + "/" + announcementId + "/versions/2/supersede")
                        .with(jwtPost)
                        .header("Idempotency-Key", "pub-sup-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "reconciliationId": "%s",
                                  "expectedPublishedVersion": 1,
                                  "expectedPublicationRevision": 1,
                                  "expectedAggregateRevision": 3,
                                  "expectedContentFingerprint": "%s"
                                }
                                """.formatted(reconId, v2Fp)))
                .andExpect(status().isOk());

        // Public feed now returns Platform 4 (Platform 2 is excluded)
        MvcResult feedAfterSup = mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].location").value("Platform 4"))
                .andExpect(jsonPath("$.items[0].publishedVersionNumber").value(2))
                .andReturn();
        JsonNode items = objectMapper.readTree(feedAfterSup.getResponse().getContentAsString()).get("items");
        assertThat(items.size()).isEqualTo(1);

        // Current announcement detail returns V2
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements/" + announcementId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").value("Platform 4"))
                .andExpect(jsonPath("$.publishedVersionNumber").value(2));

        // Withdraw current announcement
        withdrawalService.withdrawPublished(
                new ActorIdentity(issuer, subject),
                new WithdrawPublicationCommand(
                        tenantId, venueId, announcementId, 2, 4L, 2L,
                        "Train departed", "pub-wd-" + suffix));

        // Public feed excludes withdrawn announcement; detail returns 404
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements/" + announcementId))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonRailwayHospitalScenarioAndTenantVenueIsolation() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantA = "t-hosp-" + suffix;
        String venueA = "v-hosp-" + suffix;
        String qrA = "hosp-opd-" + suffix;
        setupTenantVenueAndMember(tenantA, venueA, qrA, "City Hospital OPD", "HOSPITAL", "ACTIVE", "ACTIVE",
                "https://cognito.example.com/pool", "op-hosp-" + suffix);

        String tenantInactive = "t-inact-" + suffix;
        String venueInactive = "v-inact-" + suffix;
        String qrInactive = "inact-" + suffix;
        setupTenantVenueAndMember(tenantInactive, venueInactive, qrInactive, "Closed Venue", "FESTIVAL", "INACTIVE", "ACTIVE",
                "https://cognito.example.com/pool", "op-inact-" + suffix);

        mockMvc.perform(get("/api/v1/public/venues/" + qrA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domainType").value("HOSPITAL"))
                .andExpect(jsonPath("$.venueName").value("City Hospital OPD"));

        mockMvc.perform(get("/api/v1/public/venues/" + qrInactive))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/public/venues/" + qrInactive + "/announcements"))
                .andExpect(status().isNotFound());
    }

    private void setupTenantVenueAndMember(
            String tenantId, String venueId, String qrSlug,
            String venueName, String domainType, String tenantStatus, String venueStatus,
            String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem tenant = new TenantItem();
        tenant.setPk(tKey.pk());
        tenant.setSk(tKey.sk());
        tenant.setTenantId(tenantId);
        tenant.setName("Tenant " + tenantId);
        tenant.setStatus(tenantStatus);
        tenant.setCreatedAt(Instant.now());
        tTable.putItem(tenant);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem venue = new VenueItem();
        venue.setPk(vKey.pk());
        venue.setSk(vKey.sk());
        venue.setTenantId(tenantId);
        venue.setVenueId(venueId);
        venue.setName(venueName);
        venue.setDomainType(domainType);
        venue.setQrOrSlug(qrSlug);
        venue.setStatus(venueStatus);
        venue.setCreatedAt(Instant.now());
        vTable.putItem(venue);

        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
        PublicVenueLookupItem lookup = new PublicVenueLookupItem();
        lookup.setPk(lKey.pk());
        lookup.setSk(lKey.sk());
        lookup.setQrOrSlug(qrSlug);
        lookup.setTenantId(tenantId);
        lookup.setVenueId(venueId);
        lookup.setCreatedAt(Instant.now());
        lTable.putItem(lookup);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk());
        m.setSk(mKey.sk());
        m.setTenantId(tenantId);
        m.setStatus("ACTIVE");
        m.setMembershipRevision(1L);
        m.setRoles(Set.of("OPERATOR", "VERIFIER"));
        m.setVenueIds(Set.of(venueId));
        m.setCreatedAt(Instant.now());
        mTable.putItem(m);
    }
}
