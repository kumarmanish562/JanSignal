package com.nobitech.jansignal.auth.api;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipRepository;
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Tag("dynamodb-local")
class AuthApiIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;

    @Autowired
    private DynamoDbProperties dynamoDbProperties;

    @Autowired
    private OperatorMembershipRepository membershipRepository;

    @Test
    void anonymousRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void corsPreflightAllowsConfiguredOriginAndRejectsDisallowedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/auth/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mockMvc.perform(options("/api/v1/auth/me")
                .header("Origin", "https://evil.example.com")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void discoversActiveMembershipsTenantsVenuesAndEffectivePermissions() throws Exception {
        String id = UUID.randomUUID().toString().substring(0, 8);
        String issuerA = "https://cognito-idp.ap-south-1.amazonaws.com/pool-a-" + id;
        String issuerB = "https://cognito-idp.ap-south-1.amazonaws.com/pool-b-" + id;
        String subject = "op-" + id;

        String activeTenant = "ten-act-" + id;
        String suspendedTenant = "ten-sus-" + id;
        String revokedTenant = "ten-rev-" + id;
        String inactiveTenant = "ten-ina-" + id;
        String otherIssuerTenant = "ten-oth-" + id;

        String activeVenue = "ven-act-" + id;
        String unassignedVenue = "ven-una-" + id;
        String inactiveVenue = "ven-ina-" + id;

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(
                dynamoDbProperties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(
                dynamoDbProperties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(
                dynamoDbProperties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        tTable.putItem(tenant(activeTenant, "Central Railway Hub", "ACTIVE"));
        tTable.putItem(tenant(suspendedTenant, "Suspended Hub", "ACTIVE"));
        tTable.putItem(tenant(revokedTenant, "Revoked Hub", "ACTIVE"));
        tTable.putItem(tenant(inactiveTenant, "Inactive Hub", "INACTIVE"));
        tTable.putItem(tenant(otherIssuerTenant, "Other Issuer Hub", "ACTIVE"));

        vTable.putItem(venue(activeTenant, activeVenue, "Platform Concourse", "ACTIVE", "qr-act-" + id));
        vTable.putItem(venue(activeTenant, unassignedVenue, "Unassigned Concourse", "ACTIVE", "qr-una-" + id));
        vTable.putItem(venue(activeTenant, inactiveVenue, "Closed Concourse", "INACTIVE", "qr-ina-" + id));

        mTable.putItem(membership(activeTenant, issuerA, subject, Set.of("OPERATOR"), Set.of(activeVenue, inactiveVenue), "ACTIVE"));
        mTable.putItem(membership(suspendedTenant, issuerA, subject, Set.of("OPERATOR"), Set.of(activeVenue), "SUSPENDED"));
        mTable.putItem(membership(revokedTenant, issuerA, subject, Set.of("OPERATOR"), Set.of(activeVenue), "REVOKED"));
        mTable.putItem(membership(inactiveTenant, issuerA, subject, Set.of("OPERATOR"), Set.of(activeVenue), "ACTIVE"));
        mTable.putItem(membership(otherIssuerTenant, issuerB, subject, Set.of("OPERATOR"), Set.of(activeVenue), "ACTIVE"));

        var jwt = SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.issuer(issuerA).subject(subject).claim("name", "Asha Operator"));

        // Bounded condition-based polling for GSI2 eventual consistency in DynamoDB Local
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            if (!membershipRepository.listTenantsForUser(issuerA, subject, 10, null).items().isEmpty()) {
                break;
            }
            Thread.sleep(100);
        }

        try {
            mockMvc.perform(get("/api/v1/auth/me").with(jwt))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", containsString("no-store")))
                    .andExpect(jsonPath("$.subject").value(subject))
                    .andExpect(jsonPath("$.issuer").value(issuerA))
                    .andExpect(jsonPath("$.authenticated").value(true))
                    .andExpect(jsonPath("$.hasActiveMembership").value(true))
                    .andExpect(jsonPath("$.displayName").value("Asha Operator"))
                    .andExpect(jsonPath("$", not(org.hamcrest.Matchers.hasKey("pk"))));

            mockMvc.perform(get("/api/v1/auth/memberships").with(jwt))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", containsString("no-store")))
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].tenantId").value(activeTenant));

            mockMvc.perform(get("/api/v1/auth/tenants").with(jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].tenantId").value(activeTenant))
                    .andExpect(jsonPath("$[0].name").value("Central Railway Hub"));

            mockMvc.perform(get("/api/v1/auth/tenants/{tenantId}/venues", activeTenant).with(jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].venueId").value(activeVenue));

            mockMvc.perform(get("/api/v1/auth/tenants/{tenantId}/venues", suspendedTenant).with(jwt))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/v1/auth/tenants/{tenantId}/venues/{venueId}/permissions", activeTenant, activeVenue).with(jwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.roles[0]").value("OPERATOR"))
                    .andExpect(jsonPath("$.permissions").isArray());

            mockMvc.perform(get("/api/v1/auth/tenants/{tenantId}/venues/{venueId}/permissions", activeTenant, unassignedVenue).with(jwt))
                    .andExpect(status().isForbidden());

            var noMembershipJwt = SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(j -> j.issuer(issuerA).subject("unknown-" + id));
            mockMvc.perform(get("/api/v1/auth/me").with(noMembershipJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasActiveMembership").value(false));
            mockMvc.perform(get("/api/v1/auth/tenants").with(noMembershipJwt))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
        } finally {
            for (String t : List.of(activeTenant, suspendedTenant, revokedTenant, inactiveTenant, otherIssuerTenant)) {
                DynamoDbKey tk = DynamoDbKeyFactory.tenantKey(t);
                tTable.deleteItem(Key.builder().partitionValue(tk.pk()).sortValue(tk.sk()).build());
            }
            for (String v : List.of(activeVenue, unassignedVenue, inactiveVenue)) {
                DynamoDbKey vk = DynamoDbKeyFactory.venueKey(activeTenant, v);
                vTable.deleteItem(Key.builder().partitionValue(vk.pk()).sortValue(vk.sk()).build());
            }
            for (String t : List.of(activeTenant, suspendedTenant, revokedTenant, inactiveTenant)) {
                DynamoDbKey mk = DynamoDbKeyFactory.operatorMembershipKey(t, issuerA, subject);
                mTable.deleteItem(Key.builder().partitionValue(mk.pk()).sortValue(mk.sk()).build());
            }
            DynamoDbKey mkOther = DynamoDbKeyFactory.operatorMembershipKey(otherIssuerTenant, issuerB, subject);
            mTable.deleteItem(Key.builder().partitionValue(mkOther.pk()).sortValue(mkOther.sk()).build());
        }
    }

    private static TenantItem tenant(String id, String name, String status) {
        TenantItem item = new TenantItem();
        DynamoDbKey key = DynamoDbKeyFactory.tenantKey(id);
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setTenantId(id);
        item.setName(name);
        item.setStatus(status);
        item.setRevision(1L);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        return item;
    }

    private static VenueItem venue(String tenantId, String venueId, String name, String status, String qrSlug) {
        VenueItem item = new VenueItem();
        DynamoDbKey key = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setTenantId(tenantId);
        item.setVenueId(venueId);
        item.setName(name);
        item.setDomainType("RAILWAY");
        item.setTimezone("Asia/Kolkata");
        item.setDefaultLanguage("en");
        item.setSupportedLanguages(List.of("en", "hi"));
        item.setQrOrSlug(qrSlug);
        item.setStatus(status);
        item.setRevision(1L);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        return item;
    }

    private static OperatorMembershipItem membership(
            String tenantId, String issuer, String subject, Set<String> roles, Set<String> venueIds, String status) {
        OperatorMembershipItem item = new OperatorMembershipItem();
        DynamoDbKey key = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setGsi2Pk("USER#" + DynamoDbKeyFactory.validateIssuer(issuer) + "#" + subject);
        item.setGsi2Sk("TENANT#" + tenantId);
        item.setTenantId(tenantId);
        item.setIssuer(issuer);
        item.setSubject(subject);
        item.setRoles(roles);
        item.setVenueIds(venueIds);
        item.setStatus(status);
        item.setMembershipRevision(1L);
        item.setCreatedAt(Instant.now());
        item.setUpdatedAt(Instant.now());
        return item;
    }
}
