package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.config.SecurityConfig;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AnnouncementController.class)
@Import({SecurityConfig.class, AuthenticatedActorResolver.class})
class AnnouncementControllerTests {

    @Autowired private MockMvc mvc;
    @MockitoBean private AnnouncementApplicationService applicationService;
    @MockitoBean private CursorCodec cursorCodec;

    private static final String BASE = "/api/v1/operator/tenants/t1/venues/v1/announcements";

    @Test
    void rejectsUnauthenticatedRequests() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser
    void createsAnnouncementAndValidatesInputs() throws Exception {
        when(applicationService.createDraft(any(), any()))
                .thenReturn(new AnnouncementOperationResult("ann-1", 1, VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED, 1L, false));

        String validBody = """
                {
                  "category": "PLATFORM_CHANGE",
                  "subject": { "subjectType": "TRAIN", "subjectIdentifier": "12855", "occurrenceKey": "DEMO-001", "displayLabel": "Train 12855" },
                  "content": { "title": "Platform 2", "message": "Arriving at Platform 2", "location": "Platform 2", "priority": "HIGH", "sourceLanguage": "en", "domainAttributes": {} }
                }
                """;

        mvc.perform(post(BASE)
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", BASE + "/ann-1"))
                .andExpect(jsonPath("$.announcementId").value("ann-1"))
                .andExpect(jsonPath("$.verificationStatus").value("DRAFT"));

        // Missing Idempotency-Key -> 400
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isBadRequest());

        // Blank title -> 400
        mvc.perform(post(BASE)
                        .header("Idempotency-Key", "idem-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"GENERAL\",\"content\":{\"title\":\" \",\"message\":\"m\",\"priority\":\"NORMAL\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser
    void retrievesEditsAndCreatesCorrections() throws Exception {
        Instant now = Instant.now();
        SubjectReference subj = new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855");
        when(applicationService.getAnnouncement(any(), eq("t1"), eq("v1"), eq("ann-1")))
                .thenReturn(new Announcement("ann-1", "t1", "v1", DomainType.RAILWAY, AnnouncementCategory.PLATFORM_CHANGE, subj, 1, 0, 0, 1L, 0L, "op-1", now, now));

        mvc.perform(get(BASE + "/ann-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.announcementId").value("ann-1"));

        AnnouncementContent content = new AnnouncementContent("Platform 2", "Msg", "Platform 2", "10:00", "Board", AnnouncementPriority.HIGH, "en", Map.of(), now.plusSeconds(3600));
        when(applicationService.getVersion(any(), eq("t1"), eq("v1"), eq("ann-1"), eq(1)))
                .thenReturn(new AnnouncementVersion("ann-1", 1, content, VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED, null, 1L, null, "op-1", now));

        mvc.perform(get(BASE + "/ann-1/versions/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(1));

        when(applicationService.editDraft(any(), any()))
                .thenThrow(new BusinessConflictException("Stale draftRevision"));

        String editBody = """
                {
                  "expectedDraftRevision": 1,
                  "content": { "title": "Updated", "message": "Msg", "location": "Platform 2", "priority": "HIGH", "sourceLanguage": "en", "domainAttributes": {} }
                }
                """;
        mvc.perform(patch(BASE + "/ann-1/versions/1")
                        .header("Idempotency-Key", "idem-edit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(editBody))
                .andExpect(status().isConflict());
    }
}
