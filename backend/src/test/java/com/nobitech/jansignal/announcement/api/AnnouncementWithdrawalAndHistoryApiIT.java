package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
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
class AnnouncementWithdrawalAndHistoryApiIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;

    @Autowired
    private DynamoDbProperties properties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void draftWithdrawalPublishedWithdrawalAndVersionHistoryPagination() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-wd-" + suffix;
        String venueId = "v-wd-" + suffix;
        String qrSlug = "qr-wd-" + suffix;
        String issuer = "https://cognito.example.com/pool";
        String subject = "op-wd-" + suffix;

        setupTenantVenueAndMember(tenantId, venueId, qrSlug, issuer, subject);
        var jwtPost = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subject))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        String baseOpUrl = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/announcements";
        String expiresAt = Instant.now().plusSeconds(3600).toString();
        String createBody = """
                {
                  "category": "PLATFORM_CHANGE",
                  "subject": {
                    "subjectType": "TRAIN",
                    "subjectIdentifier": "12855",
                    "occurrenceKey": "WD-001",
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
                        .header("Idempotency-Key", "wd-c1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String annId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("announcementId").asText();

        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/1/submit")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-s1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedDraftRevision\": 1}"))
                .andExpect(status().isOk());

        String fp1 = objectMapper.readTree(mockMvc.perform(get(baseOpUrl + "/" + annId + "/versions/1").with(jwtPost))
                .andReturn().getResponse().getContentAsString()).get("contentFingerprint").asText();

        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/1/verify")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-v1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedContentFingerprint\": \"" + fp1 + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/1/publish")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-p1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedAggregateRevision\": 1}"))
                .andExpect(status().isOk());

        // Scenario A: Create V2 draft and withdraw draft
        String v2Body = """
                {
                  "expectedAggregateRevision": 2,
                  "content": {
                    "title": "Platform correction",
                    "message": "Train 12855 will arrive at Platform 4.",
                    "location": "Platform 4",
                    "requiredAction": "Proceed to Platform 4.",
                    "priority": "HIGH",
                    "sourceLanguage": "en",
                    "expiresAt": "%s",
                    "domainAttributes": {"trainNumber": "12855", "platform": "4"}
                  }
                }
                """.formatted(expiresAt);
        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-c2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(v2Body))
                .andExpect(status().isCreated());

        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/2/withdraw-draft")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-dr2-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedDraftRevision\": 1, \"reason\": \"Draft no longer needed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("WITHDRAWN"))
                .andExpect(jsonPath("$.publicationStatus").value("NOT_PUBLISHED"));

        // V1 remains authoritative on public feed
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].publishedVersionNumber").value(1));

        // Scenario C: Version history pagination (limit=1)
        MvcResult page1Res = mockMvc.perform(get(baseOpUrl + "/" + annId + "/versions")
                        .param("limit", "1")
                        .with(jwtPost))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andReturn();
        JsonNode page1Json = objectMapper.readTree(page1Res.getResponse().getContentAsString());
        String nextCursor = page1Json.get("nextCursor").asText();
        assertThat(nextCursor).isNotBlank();

        // Cross-announcement cursor is rejected (400)
        mockMvc.perform(get(baseOpUrl + "/other-ann-id/versions")
                        .param("limit", "1")
                        .param("cursor", nextCursor)
                        .with(jwtPost))
                .andExpect(status().isBadRequest());

        // Valid continuation returns page 2
        mockMvc.perform(get(baseOpUrl + "/" + annId + "/versions")
                        .param("limit", "1")
                        .param("cursor", nextCursor)
                        .with(jwtPost))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // Scenario B: Withdraw published V1 via HTTP + idempotent replay
        String withdrawBody = "{\"expectedAggregateRevision\": 3, \"expectedPublicationRevision\": 1, \"reason\": \"Train departed\"}";
        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/1/withdraw")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-pub1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicationStatus").value("WITHDRAWN"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        mockMvc.perform(post(baseOpUrl + "/" + annId + "/versions/1/withdraw")
                        .with(jwtPost)
                        .header("Idempotency-Key", "wd-pub1-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));

        // Public feed excludes withdrawn announcement
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    private void setupTenantVenueAndMember(
            String tenantId, String venueId, String qrSlug, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem tenant = new TenantItem();
        tenant.setPk(tKey.pk()); tenant.setSk(tKey.sk()); tenant.setTenantId(tenantId);
        tenant.setName("Tenant " + tenantId); tenant.setStatus("ACTIVE"); tenant.setCreatedAt(Instant.now());
        tTable.putItem(tenant);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem venue = new VenueItem();
        venue.setPk(vKey.pk()); venue.setSk(vKey.sk()); venue.setTenantId(tenantId); venue.setVenueId(venueId);
        venue.setName("Demo Station"); venue.setDomainType("RAILWAY"); venue.setQrOrSlug(qrSlug);
        venue.setStatus("ACTIVE"); venue.setCreatedAt(Instant.now());
        vTable.putItem(venue);

        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
        PublicVenueLookupItem lookup = new PublicVenueLookupItem();
        lookup.setPk(lKey.pk()); lookup.setSk(lKey.sk()); lookup.setQrOrSlug(qrSlug);
        lookup.setTenantId(tenantId); lookup.setVenueId(venueId); lookup.setCreatedAt(Instant.now());
        lTable.putItem(lookup);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));
        m.setCreatedAt(Instant.now());
        mTable.putItem(m);
    }
}
