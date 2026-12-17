package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.config.SecurityConfig;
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

@WebMvcTest({AnnouncementLifecycleController.class, VerificationQueueController.class})
@Import({SecurityConfig.class, AuthenticatedActorResolver.class})
class AnnouncementLifecycleControllerTests {

    @Autowired private MockMvc mvc;
    @MockitoBean private AnnouncementApplicationService applicationService;
    @MockitoBean private AnnouncementVerificationService verificationService;
    @MockitoBean private AnnouncementPublicationService publicationService;
    @MockitoBean private com.nobitech.jansignal.announcement.application.AnnouncementWithdrawalService withdrawalService;
    @MockitoBean private com.nobitech.jansignal.common.api.pagination.CursorCodec cursorCodec;

    private static final String BASE = "/api/v1/operator/tenants/t1/venues/v1";

    @Test
    void rejectsUnauthenticatedLifecycleAndQueueRequests() throws Exception {
        mvc.perform(post(BASE + "/announcements/a1/versions/1/submit").contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/verification-queue"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser
    void executesSubmitVerifyRejectPublishAndQueueEndpoints() throws Exception {
        when(applicationService.submitForVerification(any(), any()))
                .thenReturn(new AnnouncementOperationResult("a1", 1, VerificationStatus.PENDING_VERIFICATION, PublicationStatus.NOT_PUBLISHED, 1L, false));
        mvc.perform(post(BASE + "/announcements/a1/versions/1/submit")
                        .header("Idempotency-Key", "k-sub")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedDraftRevision\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("PENDING_VERIFICATION"));

        when(verificationService.verifyVersion(any(), any()))
                .thenReturn(new AnnouncementOperationResult("a1", 1, VerificationStatus.VERIFIED, PublicationStatus.NOT_PUBLISHED, 0L, false));
        mvc.perform(post(BASE + "/announcements/a1/versions/1/verify")
                        .header("Idempotency-Key", "k-ver")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedContentFingerprint\":\"fp1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"));

        // Missing rejection reason -> 400
        mvc.perform(post(BASE + "/announcements/a1/versions/1/reject")
                        .header("Idempotency-Key", "k-rej")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());

        when(publicationService.publishInitial(any(), any()))
                .thenThrow(new BusinessConflictException("Unverified"));
        mvc.perform(post(BASE + "/announcements/a1/versions/1/publish")
                        .header("Idempotency-Key", "k-pub")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedAggregateRevision\":1}"))
                .andExpect(status().isConflict());

        when(applicationService.listPendingVerification(any(), eq("t1"), eq("v1"), eq(20), any()))
                .thenReturn(new PagedResult<>(List.of(), null));
        mvc.perform(get(BASE + "/verification-queue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }
}
