package com.nobitech.jansignal.announcement.api;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("dynamodb-local")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class AnnouncementManagementApiIT {

    @Autowired private MockMvc mvc;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;

    @Test
    void executesHttpToDynamoDbManagementWorkflow() throws Exception {
        String tenantId = "api-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String issuer = "https://cognito.local/pool1";
        String subject = "op-api";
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
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR")); m.setVenueIds(Set.of(venueId));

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

            MvcResult createRes = mvc.perform(post(base).with(jwtPost)
                            .header("Idempotency-Key", "http-create-1")
                            .contentType(MediaType.APPLICATION_JSON).content(createJson))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionNumber").value(1))
                    .andReturn();

            String body = createRes.getResponse().getContentAsString();
            String annId = body.replaceAll(".*\"announcementId\":\"([^\"]+)\".*", "$1");
            assertThat(annId).isNotBlank();

            // Idempotent replay
            mvc.perform(post(base).with(jwtPost)
                            .header("Idempotency-Key", "http-create-1")
                            .contentType(MediaType.APPLICATION_JSON).content(createJson))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.announcementId").value(annId))
                    .andExpect(jsonPath("$.idempotentReplay").value(true));

            // GET announcement & version 1
            mvc.perform(get(base + "/" + annId).with(jwtPost))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.latestCreatedVersion").value(1));

            mvc.perform(get(base + "/" + annId + "/versions/1").with(jwtPost))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.location").value("Platform 2"));

            // PATCH edit draft
            String editJson = """
                    {
                      "expectedDraftRevision": 1,
                      "content": { "title": "Train 12855", "message": "Platform 2 Updated", "location": "Platform 2", "priority": "HIGH", "sourceLanguage": "en", "expiresAt": "%s", "domainAttributes": {"trainNumber": "12855", "platform": "2"} }
                    }
                    """.formatted(expiresAt);
            mvc.perform(patch(base + "/" + annId + "/versions/1").with(jwtPost)
                            .header("Idempotency-Key", "http-edit-1")
                            .contentType(MediaType.APPLICATION_JSON).content(editJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.revision").value(2));

            // Stale PATCH -> 409
            mvc.perform(patch(base + "/" + annId + "/versions/1").with(jwtPost)
                            .header("Idempotency-Key", "http-edit-stale")
                            .contentType(MediaType.APPLICATION_JSON).content(editJson))
                    .andExpect(status().isConflict());

            // POST correction -> 201
            String corrJson = """
                    {
                      "expectedAggregateRevision": 1,
                      "content": { "title": "Train 12855", "message": "Platform 4", "location": "Platform 4", "priority": "HIGH", "sourceLanguage": "en", "expiresAt": "%s", "domainAttributes": {"trainNumber": "12855", "platform": "4"} }
                    }
                    """.formatted(expiresAt);
            mvc.perform(post(base + "/" + annId + "/versions").with(jwtPost)
                            .header("Idempotency-Key", "http-corr-1")
                            .contentType(MediaType.APPLICATION_JSON).content(corrJson))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.versionNumber").value(2));
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
        }
    }
}
