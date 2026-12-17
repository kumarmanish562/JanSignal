package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.config.SecurityConfig;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicAnnouncementController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jansignal.dynamodb.enabled=true")
class PublicAnnouncementControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PublicAnnouncementService publicAnnouncementService;

    @MockitoBean
    private CursorCodec cursorCodec;

    @Test
    void anonymousPublicVenueRetrievalSucceeds() throws Exception {
        when(publicAnnouncementService.getPublicVenueByQr("demo-central"))
                .thenReturn(new PublicAnnouncementService.PublicVenueInfo(
                        "Demo Central Station", DomainType.RAILWAY, "demo-central", List.of("en")));

        mockMvc.perform(get("/api/v1/public/venues/demo-central"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.venueName").value("Demo Central Station"))
                .andExpect(jsonPath("$.domainType").value("RAILWAY"))
                .andExpect(jsonPath("$.qrSlug").value("demo-central"))
                .andExpect(jsonPath("$.supportedLanguages[0]").value("en"));
    }

    @Test
    void anonymousPublicFeedAndCurrentAnnouncementSucceedAndExcludeInternalFields() throws Exception {
        CurrentPublication pub = new CurrentPublication(
                "ann-001", "tenant-001", "venue-001",
                2, 2L, AnnouncementCategory.PLATFORM_CHANGE,
                new AnnouncementContent(
                        "Platform correction", "Train 12855 will now arrive at Platform 4.",
                        "Platform 4", null, "Proceed to Platform 4.",
                        AnnouncementPriority.HIGH, "en", Map.of(), Instant.parse("2026-12-20T15:30:00Z")),
                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"),
                "fp-secret-123",
                Instant.parse("2026-12-17T13:30:00Z"));

        when(publicAnnouncementService.getPublicFeedPageByQr("demo-central", 20, null, cursorCodec))
                .thenReturn(new PageResponse<>(List.of(pub), null));
        when(publicAnnouncementService.getCurrentPublicationByQr("demo-central", "ann-001")).thenReturn(pub);

        mockMvc.perform(get("/api/v1/public/venues/demo-central/announcements"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].announcementId").value("ann-001"))
                .andExpect(jsonPath("$.items[0].location").value("Platform 4"))
                .andExpect(jsonPath("$.items[0].publishedVersionNumber").value(2))
                .andExpect(jsonPath("$.items[0].tenantId").doesNotExist())
                .andExpect(jsonPath("$.items[0].venueId").doesNotExist())
                .andExpect(jsonPath("$.items[0].sourceContentFingerprint").doesNotExist());

        mockMvc.perform(get("/api/v1/public/venues/demo-central/announcements/ann-001"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.announcementId").value("ann-001"))
                .andExpect(jsonPath("$.location").value("Platform 4"))
                .andExpect(jsonPath("$.tenantId").doesNotExist());
    }

    @Test
    void emptyFeedReturnsOkAndUnknownOrMissingReturnsNotFound() throws Exception {
        when(publicAnnouncementService.getPublicFeedPageByQr("empty-venue", 20, null, cursorCodec))
                .thenReturn(new PageResponse<>(List.of(), null));
        when(publicAnnouncementService.getPublicVenueByQr("unknown-qr"))
                .thenThrow(new ResourceNotFoundException("Public venue not found"));
        when(publicAnnouncementService.getCurrentPublicationByQr("demo-central", "missing-ann"))
                .thenThrow(new ResourceNotFoundException("Current publication not found"));

        mockMvc.perform(get("/api/v1/public/venues/empty-venue/announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(get("/api/v1/public/venues/unknown-qr"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/public/venues/demo-central/announcements/missing-ann"))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidLimitRejectedAndProtectedOrMutatingRoutesRequireAuth() throws Exception {
        mockMvc.perform(get("/api/v1/public/venues/demo-central/announcements").param("limit", "0"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/public/venues/demo-central/announcements").param("limit", "100"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/public/venues/demo-central/announcements"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/operator/tenants/t1/venues/v1/announcements/ann-1"))
                .andExpect(status().isUnauthorized());
    }
}
