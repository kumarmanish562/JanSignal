package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.request.AnnouncementContentRequestDto;
import com.nobitech.jansignal.announcement.api.dto.request.CreateAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.EditDraftRequest;
import com.nobitech.jansignal.announcement.api.dto.request.SubjectRequestDto;
import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnnouncementApiFoundationTests {

        private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        private final AuthenticatedActorResolver actorResolver = new AuthenticatedActorResolver();

        @Test
        void validatesRequestsAndUnicodeContent() {
                var validContent = new AnnouncementContentRequestDto(
                                "यात्री ध्यान दें", "ट्रेन 12855 प्लेटफॉर्म 4 पर आएगी।", "Platform 4", "10:30", "Board",
                                AnnouncementPriority.HIGH, "hi", Instant.now().plusSeconds(3600),
                                Map.of("platform", "4"));
                var validReq = new CreateAnnouncementRequest(
                                AnnouncementCategory.PLATFORM_CHANGE,
                                new SubjectRequestDto("TRAIN", "12855", "DEMO-001", "Train 12855"),
                                validContent);
                assertThat(validator.validate(validReq)).isEmpty();

                var invalidReq = new CreateAnnouncementRequest(
                                AnnouncementCategory.PLATFORM_CHANGE,
                                new SubjectRequestDto(" ", "12855", "DEMO-001", null),
                                new AnnouncementContentRequestDto(" ", "", null, null, null, null, "en", null, null));
                assertThat(validator.validate(invalidReq)).isNotEmpty();

                var badEdit = new EditDraftRequest(0L, validContent);
                assertThat(validator.validate(badEdit)).isNotEmpty();
        }

        @Test
        void mapsCommandsAndPublicSafeResponses() {
                Instant now = Instant.now();
                var req = new CreateAnnouncementRequest(
                                AnnouncementCategory.GATE_CHANGE,
                                new SubjectRequestDto("FLIGHT", "AI-402", "2026-12-17", "AI-402"),
                                new AnnouncementContentRequestDto("Gate B12", "Boarding at B12", "Gate B12", "11:00",
                                                "Board",
                                                AnnouncementPriority.HIGH, "en", now.plusSeconds(3600),
                                                Map.of("gate", "B12")));
                var cmd = AnnouncementApiMapper.toCommand("t1", "v1", "idem-1", req);
                assertThat(cmd.tenantId()).isEqualTo("t1");
                assertThat(cmd.idempotencyKey()).isEqualTo("idem-1");

                var opRes = AnnouncementApiMapper.toResponse(new AnnouncementOperationResult("a1", 1,
                                VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED, 1L, false));
                assertThat(opRes.announcementId()).isEqualTo("a1");

                CurrentPublication pub = new CurrentPublication(
                                "a1", "t1", "v1", 2, 2L, AnnouncementCategory.GATE_CHANGE,
                                new AnnouncementContent("Gate B12", "Boarding at B12", "Gate B12", "11:00", "Board",
                                                AnnouncementPriority.HIGH, "en", Map.of("gate", "B12"),
                                                now.plusSeconds(3600)),
                                new SubjectReference("FLIGHT", "AI-402", "2026-12-17", "AI-402"), "fp-2", now);
                PublicAnnouncementResponse publicDto = AnnouncementApiMapper.toPublicResponse(pub);
                assertThat(publicDto.publishedVersionNumber()).isEqualTo(2);
                assertThat(publicDto.domainAttributes()).containsEntry("gate", "B12");

                PageResponse<PublicAnnouncementResponse> page = new PageResponse<>(java.util.List.of(publicDto), null);
                assertThat(page.items()).hasSize(1);
        }

        @Test
        void resolvesJwtActorAndRejectsMissingOrAnonymousAuth() {
                assertThatThrownBy(() -> actorResolver.resolve(null))
                                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
                var anon = new AnonymousAuthenticationToken("key", "anon",
                                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
                assertThatThrownBy(() -> actorResolver.resolve(anon))
                                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

                Jwt jwt = Jwt.withTokenValue("tok")
                                .header("alg", "RS256")
                                .issuer("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_pool1")
                                .subject("sub-123")
                                .build();
                ActorIdentity actor = actorResolver.resolve(
                                new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList("ROLE_USER")));
                assertThat(actor.issuer()).isEqualTo("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_pool1");
                assertThat(actor.subject()).isEqualTo("sub-123");
        }
}
