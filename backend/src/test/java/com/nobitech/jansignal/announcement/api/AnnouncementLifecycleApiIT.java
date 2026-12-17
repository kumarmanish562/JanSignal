package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("dynamodb-local")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class AnnouncementLifecycleApiIT {

    @Autowired private MockMvc mvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private CurrentPublicationRepository publicationRepository;

    @Test
    void executesFullHttpSubmitVerifyPublishAndRejectWorkflows() throws Exception {
        String tenantId = "lc-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String issuer = "https://cognito.local/pool1";
        String subject = "op-lc";
        String expiresAt = Instant.now().plusSeconds(3600).toString();

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);

        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setDomainType("RAILWAY"); v.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));

        tTable.putItem(t); vTable.putItem(v); mTable.putItem(m);

        var jwtPost = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subject))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        String base = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/announcements";

        try {
            String createJson = """
                    {
                      "category": "PLATFORM_CHANGE",
                      "subject": { "subjectType": "TRAIN", "subjectIdentifier": "12855", "occurrenceKey": "DEMO-001", "displayLabel": "Train 12855" },
                      "content": { "title": "Train 12855", "message": "Platform 2", "location": "Platform 2", "priority": "HIGH", "sourceLanguage": "en", "expiresAt": "%s", "domainAttributes": {"trainNumber": "12855", "platform": "2"} }
                    }
                    """.formatted(expiresAt);

            MvcResult cRes = mvc.perform(post(base).with(jwtPost).header("Idempotency-Key", "lc-c1")
                            .contentType(MediaType.APPLICATION_JSON).content(createJson))
                    .andExpect(status().isCreated()).andReturn();
            String annId = cRes.getResponse().getContentAsString().replaceAll(".*\"announcementId\":\"([^\"]+)\".*", "$1");

            // Submit
            mvc.perform(post(base + "/" + annId + "/versions/1/submit").with(jwtPost).header("Idempotency-Key", "lc-s1")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.verificationStatus").value("PENDING_VERIFICATION"));

            // Get version 1 to read exact contentFingerprint
            MvcResult vRes = mvc.perform(get(base + "/" + annId + "/versions/1").with(jwtPost))
                    .andExpect(status().isOk()).andReturn();
            String fp = vRes.getResponse().getContentAsString().replaceAll(".*\"contentFingerprint\":\"([^\"]+)\".*", "$1");

            // Verify
            mvc.perform(post(base + "/" + annId + "/versions/1/verify").with(jwtPost).header("Idempotency-Key", "lc-v1")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                    .andExpect(jsonPath("$.publicationStatus").value("NOT_PUBLISHED"));

            // Publish
            mvc.perform(post(base + "/" + annId + "/versions/1/publish").with(jwtPost).header("Idempotency-Key", "lc-p1")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.publicationStatus").value("PUBLISHED"));

            assertThat(publicationRepository.findCurrent(tenantId, venueId, annId)).isPresent();

            // Idempotent replay
            mvc.perform(post(base + "/" + annId + "/versions/1/publish").with(jwtPost).header("Idempotency-Key", "lc-p1")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.idempotentReplay").value(true));

            // Rejection workflow
            String rejJson = """
                    {
                      "category": "GENERAL",
                      "subject": { "subjectType": "GENERAL", "occurrenceKey": "2026-12-17", "displayLabel": "General" },
                      "content": { "title": "Notice", "message": "Unconfirmed", "priority": "NORMAL", "sourceLanguage": "en", "expiresAt": "%s", "domainAttributes": {} }
                    }
                    """.formatted(expiresAt);
            MvcResult rRes = mvc.perform(post(base).with(jwtPost).header("Idempotency-Key", "lc-c2")
                            .contentType(MediaType.APPLICATION_JSON).content(rejJson))
                    .andExpect(status().isCreated()).andReturn();
            String rejAnnId = rRes.getResponse().getContentAsString().replaceAll(".*\"announcementId\":\"([^\"]+)\".*", "$1");

            mvc.perform(post(base + "/" + rejAnnId + "/versions/1/submit").with(jwtPost).header("Idempotency-Key", "lc-s2")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}"))
                    .andExpect(status().isOk());

            mvc.perform(post(base + "/" + rejAnnId + "/versions/1/reject").with(jwtPost).header("Idempotency-Key", "lc-r2")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Unconfirmed\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.verificationStatus").value("REJECTED"));

            mvc.perform(post(base + "/" + rejAnnId + "/versions/1/publish").with(jwtPost).header("Idempotency-Key", "lc-p2")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}"))
                    .andExpect(status().isConflict());
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
        }
    }
}
