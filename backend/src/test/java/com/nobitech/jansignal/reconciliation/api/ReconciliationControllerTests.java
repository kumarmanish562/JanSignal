package com.nobitech.jansignal.reconciliation.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.config.SecurityConfig;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReconciliationController.class)
@Import({SecurityConfig.class, AuthenticatedActorResolver.class})
class ReconciliationControllerTests {

    @Autowired private MockMvc mvc;
    @MockitoBean private ReconciliationDecisionService decisionService;

    private static final String BASE = "/api/v1/operator/tenants/t1/venues/v1/reconciliation";

    @Test
    void rejectsUnauthenticatedReconciliationRequests() throws Exception {
        mvc.perform(get(BASE + "/conflicts")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser
    void listsGetsAndResolvesConflicts() throws Exception {
        ReconciliationRecordItem item = new ReconciliationRecordItem();
        item.setReconciliationId("r1");
        item.setStatus("PENDING");
        when(decisionService.listPendingConflicts(any(), eq("t1"), eq("v1"), eq(20))).thenReturn(List.of(item));
        when(decisionService.getConflict(any(), eq("t1"), eq("v1"), eq("r1"))).thenReturn(item);

        mvc.perform(get(BASE + "/conflicts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reconciliationId").value("r1"));

        mvc.perform(get(BASE + "/conflicts/r1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        String resolveJson = """
                {
                  "resolutionType": "APPROVE_SUPERSESSION",
                  "selectedAnnouncementId": "ann-1",
                  "selectedVersion": 2,
                  "expectedPublicationRevision": 1,
                  "reason": "Confirmed"
                }
                """;
        mvc.perform(post(BASE + "/conflicts/r1/resolve")
                        .header("Idempotency-Key", "k-res")
                        .contentType(MediaType.APPLICATION_JSON).content(resolveJson))
                .andExpect(status().isOk());

        // Missing reason -> 400
        mvc.perform(post(BASE + "/conflicts/r1/resolve")
                        .header("Idempotency-Key", "k-bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolutionType\":\"APPROVE_SUPERSESSION\",\"selectedAnnouncementId\":\"ann-1\",\"selectedVersion\":2,\"expectedPublicationRevision\":1,\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
    }
}
