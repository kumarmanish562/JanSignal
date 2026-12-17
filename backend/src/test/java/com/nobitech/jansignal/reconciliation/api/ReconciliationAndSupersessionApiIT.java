package com.nobitech.jansignal.reconciliation.api;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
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
class ReconciliationAndSupersessionApiIT {

    @Autowired private MockMvc mvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private CurrentPublicationRepository publicationRepository;

    @Test
    void enforcesExactCandidateVersionBindingDuringHttpSupersession() throws Exception {
        String tenantId = "rec-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String reconId = UUID.randomUUID().toString();
        String issuer = "https://cognito.local/pool1";
        String subject = "op-rec";
        String expiresAt = Instant.now().plusSeconds(3600).toString();

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbTable<ReconciliationRecordItem> rTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(ReconciliationRecordItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        DynamoDbKey rKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId, reconId);

        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setDomainType("RAILWAY"); v.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));

        tTable.putItem(t); vTable.putItem(v); mTable.putItem(m);

        var jwtPost = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuer).subject(subject))
                .authorities(AuthorityUtils.createAuthorityList("ROLE_USER"));

        String annBase = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/announcements";
        String recBase = "/api/v1/operator/tenants/" + tenantId + "/venues/" + venueId + "/reconciliation";

        try {
            // Create, submit, verify, publish v1 (Platform 2)
            String c1 = """
                    {"category":"PLATFORM_CHANGE","subject":{"subjectType":"TRAIN","subjectIdentifier":"12855","occurrenceKey":"DEMO-001","displayLabel":"Train 12855"},"content":{"title":"Train 12855","message":"Platform 2","location":"Platform 2","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"2"}}}
                    """.formatted(expiresAt);
            MvcResult r1 = mvc.perform(post(annBase).with(jwtPost).header("Idempotency-Key", "rs-c1").contentType(MediaType.APPLICATION_JSON).content(c1))
                    .andExpect(status().isCreated()).andReturn();
            String annId = r1.getResponse().getContentAsString().replaceAll(".*\"announcementId\":\"([^\"]+)\".*", "$1");

            mvc.perform(post(annBase + "/" + annId + "/versions/1/submit").with(jwtPost).header("Idempotency-Key", "rs-s1").contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}")).andExpect(status().isOk());
            String fp1 = mvc.perform(get(annBase + "/" + annId + "/versions/1").with(jwtPost)).andReturn().getResponse().getContentAsString().replaceAll(".*\"contentFingerprint\":\"([^\"]+)\".*", "$1");
            mvc.perform(post(annBase + "/" + annId + "/versions/1/verify").with(jwtPost).header("Idempotency-Key", "rs-v1").contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp1 + "\"}")).andExpect(status().isOk());
            mvc.perform(post(annBase + "/" + annId + "/versions/1/publish").with(jwtPost).header("Idempotency-Key", "rs-p1").contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}")).andExpect(status().isOk());

            // Create, submit, verify v2 (Platform 4) and v3 (Platform 5)
            String c2 = """
                    {"expectedAggregateRevision":2,"content":{"title":"Train 12855","message":"Platform 4","location":"Platform 4","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"4"}}}
                    """.formatted(expiresAt);
            mvc.perform(post(annBase + "/" + annId + "/versions").with(jwtPost).header("Idempotency-Key", "rs-c2").contentType(MediaType.APPLICATION_JSON).content(c2)).andExpect(status().isCreated());
            mvc.perform(post(annBase + "/" + annId + "/versions/2/submit").with(jwtPost).header("Idempotency-Key", "rs-s2").contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}")).andExpect(status().isOk());
            String fp2 = mvc.perform(get(annBase + "/" + annId + "/versions/2").with(jwtPost)).andReturn().getResponse().getContentAsString().replaceAll(".*\"contentFingerprint\":\"([^\"]+)\".*", "$1");
            mvc.perform(post(annBase + "/" + annId + "/versions/2/verify").with(jwtPost).header("Idempotency-Key", "rs-v2").contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp2 + "\"}")).andExpect(status().isOk());

            String c3 = """
                    {"expectedAggregateRevision":3,"content":{"title":"Train 12855","message":"Platform 5","location":"Platform 5","priority":"HIGH","sourceLanguage":"en","expiresAt":"%s","domainAttributes":{"trainNumber":"12855","platform":"5"}}}
                    """.formatted(expiresAt);
            mvc.perform(post(annBase + "/" + annId + "/versions").with(jwtPost).header("Idempotency-Key", "rs-c3").contentType(MediaType.APPLICATION_JSON).content(c3)).andExpect(status().isCreated());
            mvc.perform(post(annBase + "/" + annId + "/versions/3/submit").with(jwtPost).header("Idempotency-Key", "rs-s3").contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}")).andExpect(status().isOk());
            String fp3 = mvc.perform(get(annBase + "/" + annId + "/versions/3").with(jwtPost)).andReturn().getResponse().getContentAsString().replaceAll(".*\"contentFingerprint\":\"([^\"]+)\".*", "$1");
            mvc.perform(post(annBase + "/" + annId + "/versions/3/verify").with(jwtPost).header("Idempotency-Key", "rs-v3").contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"" + fp3 + "\"}")).andExpect(status().isOk());

            // Insert PENDING conflict & resolve for Version 2 ONLY
            ReconciliationRecordItem rec = new ReconciliationRecordItem();
            rec.setPk(rKey.pk()); rec.setSk(rKey.sk()); rec.setReconciliationId(reconId);
            rec.setTenantId(tenantId); rec.setVenueId(venueId); rec.setStatus("PENDING");
            rTable.putItem(rec);

            mvc.perform(get(recBase + "/conflicts/" + reconId).with(jwtPost))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING"));

            String resolveJson = """
                    {"resolutionType":"APPROVE_SUPERSESSION","selectedAnnouncementId":"%s","selectedVersion":2,"expectedPublicationRevision":1,"reason":"Platform 4 confirmed"}
                    """.formatted(annId);
            mvc.perform(post(recBase + "/conflicts/" + reconId + "/resolve").with(jwtPost).header("Idempotency-Key", "rs-res")
                            .contentType(MediaType.APPLICATION_JSON).content(resolveJson))
                    .andExpect(status().isOk());

            // Attempt supersession of Version 3 using Version 2's approval -> 409 Conflict!
            String supJson = """
                    {"reconciliationId":"%s","expectedPublicationRevision":1,"expectedAggregateRevision":4}
                    """.formatted(reconId);
            mvc.perform(post(annBase + "/" + annId + "/versions/3/supersede").with(jwtPost).header("Idempotency-Key", "rs-sup3")
                            .contentType(MediaType.APPLICATION_JSON).content(supJson))
                    .andExpect(status().isConflict());
            assertThat(publicationRepository.findCurrent(tenantId, venueId, annId).orElseThrow().getPublishedVersionNumber()).isEqualTo(1);

            // Execute approved Version 2 supersession -> 200 OK
            mvc.perform(post(annBase + "/" + annId + "/versions/2/supersede").with(jwtPost).header("Idempotency-Key", "rs-sup2")
                            .contentType(MediaType.APPLICATION_JSON).content(supJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.versionNumber").value(2))
                    .andExpect(jsonPath("$.publicationStatus").value("PUBLISHED"));

            assertThat(publicationRepository.findCurrent(tenantId, venueId, annId).orElseThrow().getPublishedVersionNumber()).isEqualTo(2);

            // Idempotent replay
            mvc.perform(post(annBase + "/" + annId + "/versions/2/supersede").with(jwtPost).header("Idempotency-Key", "rs-sup2")
                            .contentType(MediaType.APPLICATION_JSON).content(supJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.idempotentReplay").value(true));
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
            rTable.deleteItem(Key.builder().partitionValue(rKey.pk()).sortValue(rKey.sk()).build());
        }
    }
}
