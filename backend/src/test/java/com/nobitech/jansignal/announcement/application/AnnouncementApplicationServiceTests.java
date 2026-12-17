package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.auth.application.AuthorizedContext;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.IdempotencyRepository;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnnouncementApplicationServiceTests {

        private final Instant now = Instant.parse("2026-12-17T10:00:00Z");
        private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        private final ActorIdentity actor = new ActorIdentity("https://cognito.local/pool1", "op-1");

        @Test
        void createsDraftWhenAuthorizedAndRejectsUnauthorizedActor() {
                VenueAuthorizationService auth = mock(VenueAuthorizationService.class);
                AnnouncementRepository repo = mock(AnnouncementRepository.class);
                AnnouncementTransactionRepository txRepo = mock(AnnouncementTransactionRepository.class);
                IdempotencyRepository idemRepo = mock(IdempotencyRepository.class);

                AnnouncementApplicationService service = new AnnouncementApplicationService(
                                auth, repo, txRepo, idemRepo,
                                new com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry(),
                                new com.nobitech.jansignal.announcement.lifecycle.AnnouncementLifecyclePolicy(
                                                new com.nobitech.jansignal.announcement.validation.AnnouncementValidator()),
                                clock);

                AuthorizedContext ctx = new AuthorizedContext(actor, "t1", "v1", DomainType.RAILWAY, null,
                                Set.of("OPERATOR"), 1L);
                when(auth.authorize(actor, "t1", "v1", "OPERATOR")).thenReturn(ctx);
                when(idemRepo.findRecord(any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
                when(txRepo.createInitialDraft(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                                any(), any(), any(), any(), any(), any(), any(), any(), any()))
                                .thenReturn(new AnnouncementTransactionRepository.TxResult("ann-1", 1, 1L, false));

                CreateDraftCommand cmd = new CreateDraftCommand(
                                "t1", "v1", AnnouncementCategory.PLATFORM_CHANGE,
                                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"),
                                new AnnouncementContent("Platform 4", "Departing from Platform 4", "Platform 4",
                                                "10:30", "Board",
                                                AnnouncementPriority.HIGH, "en",
                                                Map.of("trainNumber", "12855", "platform", "4"), now.plusSeconds(3600)),
                                "idem-1");

                AnnouncementOperationResult res = service.createDraft(actor, cmd);
                assertThat(res.announcementId()).isEqualTo("ann-1");
                assertThat(res.verificationStatus()).isEqualTo(VerificationStatus.DRAFT);

                when(auth.authorize(actor, "t1", "v-unauth", "OPERATOR"))
                                .thenThrow(new BusinessConflictException("Operator is not assigned to venue"));
                CreateDraftCommand badCmd = new CreateDraftCommand("t1", "v-unauth", cmd.category(),
                                cmd.subjectReference(), cmd.content(), "idem-2");
                assertThatThrownBy(() -> service.createDraft(actor, badCmd))
                                .isInstanceOf(BusinessConflictException.class);
                verify(txRepo, never()).editDraft(any(), any(), any(), any(Integer.class), any(Long.class), any(),
                                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        }
}
