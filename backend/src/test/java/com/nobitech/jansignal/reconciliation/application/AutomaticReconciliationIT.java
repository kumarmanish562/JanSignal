package com.nobitech.jansignal.reconciliation.application;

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
class AutomaticReconciliationIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void platform2ToPlatform4AutomaticallyGeneratesConflictResolvesAndSupersedes() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-auto-" + suffix;
        String venueId = "v-auto-" + suffix;
        String qrSlug = "qr-auto-" + suffix;
        String issuer = "https://cognito.example.com/pool";
        String subject = "op-auto-" + suffix;

        setupTenantVenueMember(tenantId, venueId, qrSlug, issuer, subject);
        var jwtPost = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subject))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        String annBase = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/announcements";
        String recBase = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/reconciliation";
        String expiresAt = Instant.now().plusSeconds(3600).toString();

        // 1. Create, submit, verify, publish V1 (Platform 2)
        String c1 = """
                {"category":"PLATFORM_CHANGE","subject":{"subjectType":"TRAIN","subjectIdentifier":"12855","occurrenceKey":"DEMO-001","displayLabel":"Train 12855"},"content":{"title":"Train 12855","message":"Platform 2","location":"Platform 2","requiredAction":"Proceed to Platform 2","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"2"}}}
                """.formatted(expiresAt);
        MvcResult r1 = mockMvc.perform(post(annBase).with(jwtPost).header("Idempotency-Key", "ar-c1-" + suffix).contentType(MediaType.APPLICATION_JSON).content(c1))
                .andExpect(status().isCreated()).andReturn();
        String annId = objectMapper.readTree(r1.getResponse().getContentAsString()).get("announcementId").asText();

        mockMvc.perform(post(annBase + "/" + annId + "/versions/1/submit").with(jwtPost).header("Idempotency-Key", "ar-s1-" + suffix).contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}")).andExpect(status().isOk());
        String fp1 = objectMapper.readTree(mockMvc.perform(get(annBase + "/" + annId + "/versions/1").with(jwtPost)).andReturn().getResponse().getContentAsString()).get("contentFingerprint").asText();
        mockMvc.perform(post(annBase + "/" + annId + "/versions/1/verify").with(jwtPost).header("Idempotency-Key", "ar-v1-" + suffix).contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp1 + "\"}")).andExpect(status().isOk());
        mockMvc.perform(post(annBase + "/" + annId + "/versions/1/publish").with(jwtPost).header("Idempotency-Key", "ar-p1-" + suffix).contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}")).andExpect(status().isOk());

        // Public feed shows Platform 2
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].location").value("Platform 2"));

        // 2. Allocate, submit, verify V2 (Platform 4) -> AUTOMATICALLY creates PENDING conflict!
        String c2 = """
                {"expectedAggregateRevision":2,"content":{"title":"Train 12855","message":"Platform 4","location":"Platform 4","requiredAction":"Proceed to Platform 4","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"4"}}}
                """.formatted(expiresAt);
        mockMvc.perform(post(annBase + "/" + annId + "/versions").with(jwtPost).header("Idempotency-Key", "ar-c2-" + suffix).contentType(MediaType.APPLICATION_JSON).content(c2)).andExpect(status().isCreated());
        mockMvc.perform(post(annBase + "/" + annId + "/versions/2/submit").with(jwtPost).header("Idempotency-Key", "ar-s2-" + suffix).contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}")).andExpect(status().isOk());
        String fp2 = objectMapper.readTree(mockMvc.perform(get(annBase + "/" + annId + "/versions/2").with(jwtPost)).andReturn().getResponse().getContentAsString()).get("contentFingerprint").asText();
        mockMvc.perform(post(annBase + "/" + annId + "/versions/2/verify").with(jwtPost).header("Idempotency-Key", "ar-v2-" + suffix).contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp2 + "\"}")).andExpect(status().isOk());

        // 3. Retrieve automatically created PENDING conflict from queue (NO manual fixture!)
        MvcResult queueRes = mockMvc.perform(get(recBase + "/conflicts").with(jwtPost))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(queueRes.getResponse().getContentAsString()).get("items");
        assertThat(items.size()).isGreaterThanOrEqualTo(1);
        String reconId = items.get(0).get("reconciliationId").asText();

        // 4. Resolve & supersede atomically
        mockMvc.perform(post(recBase + "/conflicts/" + reconId + "/resolve").with(jwtPost).header("Idempotency-Key", "ar-res-" + suffix).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resolutionType":"APPROVE_SUPERSESSION","selectedAnnouncementId":"%s","selectedVersion":2,"expectedPublicationRevision":1,"reason":"Platform 4 confirmed."}
                                """.formatted(annId)))
                .andExpect(status().isOk());

        mockMvc.perform(post(annBase + "/" + annId + "/versions/2/supersede").with(jwtPost).header("Idempotency-Key", "ar-sup-" + suffix).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reconciliationId":"%s","expectedPublishedVersion":1,"expectedPublicationRevision":1,"expectedAggregateRevision":3,"expectedContentFingerprint":"%s"}
                                """.formatted(reconId, fp2)))
                .andExpect(status().isOk());

        // 5. Public feed now shows Platform 4
        mockMvc.perform(get("/api/v1/public/venues/" + qrSlug + "/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].location").value("Platform 4"))
                .andExpect(jsonPath("$.items[0].publishedVersionNumber").value(2));
    }

    private void setupTenantVenueMember(String tenantId, String venueId, String qrSlug, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setDomainType("RAILWAY"); v.setQrOrSlug(qrSlug); v.setStatus("ACTIVE");
        vTable.putItem(v);

        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
        PublicVenueLookupItem l = new PublicVenueLookupItem(); l.setPk(lKey.pk()); l.setSk(lKey.sk()); l.setQrOrSlug(qrSlug); l.setTenantId(tenantId); l.setVenueId(venueId);
        lTable.putItem(l);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));
        mTable.putItem(m);
    }
}
