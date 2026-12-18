package com.nobitech.jansignal.auth.api;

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
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class MultiTenantIsolationIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void enforcesTenantVenueIdempotencyAndPublicQrIsolation() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantA = "t-iso-a-" + suffix;
        String tenantB = "t-iso-b-" + suffix;
        String venueA1 = "v-a1-" + suffix;
        String venueA2 = "v-a2-" + suffix;
        String venueB1 = "v-b1-" + suffix;
        String qrA1 = "qr-a1-" + suffix;
        String qrB1 = "qr-b1-" + suffix;
        String issuer = "https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu";
        String subA = "op-a-" + suffix;
        String subB = "op-b-" + suffix;

        setupTenant(tenantA);
        setupTenant(tenantB);
        setupVenue(tenantA, venueA1, qrA1);
        setupVenue(tenantA, venueA2, "qr-a2-" + suffix);
        setupVenue(tenantB, venueB1, qrB1);
        setupMember(tenantA, issuer, subA, Set.of("OPERATOR", "VERIFIER"), Set.of(venueA1));
        setupMember(tenantB, issuer, subB, Set.of("OPERATOR", "VERIFIER"), Set.of(venueB1));

        var jwtA = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subA))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));
        var jwtB = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subB))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        String expiresAt = Instant.now().plusSeconds(3600).toString();
        String body = """
                {"category":"PLATFORM_CHANGE","subject":{"subjectType":"TRAIN","subjectIdentifier":"12855","occurrenceKey":"ISO-001","displayLabel":"Train 12855"},"content":{"title":"Train 12855","message":"Platform 2","location":"Platform 2","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"2"}}}
                """.formatted(expiresAt);

        // 1. Operator A succeeds in assigned venueA1
        MvcResult resA = mockMvc.perform(post("/api/v1/operator/tenants/" + tenantA + "/venues/" + venueA1 + "/announcements")
                        .with(jwtA).header("Idempotency-Key", "shared-idem-key-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        String annA1 = objectMapper.readTree(resA.getResponse().getContentAsString()).get("announcementId").asText();

        // 2. Operator A denied (403 Forbidden) in unassigned venueA2 (same tenant) and cross-tenant venueB1
        mockMvc.perform(post("/api/v1/operator/tenants/" + tenantA + "/venues/" + venueA2 + "/announcements")
                        .with(jwtA).header("Idempotency-Key", "a2-key-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/operator/tenants/" + tenantB + "/venues/" + venueB1 + "/announcements/" + annA1)
                        .with(jwtA))
                .andExpect(status().isForbidden());

        // 3. Operator B using the same Idempotency-Key in venueB1 creates its own announcement (no replay leak)
        mockMvc.perform(post("/api/v1/operator/tenants/" + tenantB + "/venues/" + venueB1 + "/announcements")
                        .with(jwtB).header("Idempotency-Key", "shared-idem-key-" + suffix)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        // 4. Public QR B1 cannot access venueA1's announcement
        mockMvc.perform(get("/api/v1/public/venues/" + qrB1 + "/announcements/" + annA1))
                .andExpect(status().isNotFound());
    }

    private void setupTenant(String tenantId) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        tTable.putItem(t);
    }

    private void setupVenue(String tenantId, String venueId, String qrSlug) {
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setDomainType("RAILWAY"); v.setQrOrSlug(qrSlug); v.setStatus("ACTIVE");
        vTable.putItem(v);
        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
        PublicVenueLookupItem l = new PublicVenueLookupItem(); l.setPk(lKey.pk()); l.setSk(lKey.sk()); l.setQrOrSlug(qrSlug); l.setTenantId(tenantId); l.setVenueId(venueId);
        lTable.putItem(l);
    }

    private void setupMember(String tenantId, String issuer, String subject, Set<String> roles, Set<String> venueIds) {
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(roles); m.setVenueIds(venueIds);
        mTable.putItem(m);
    }
}
