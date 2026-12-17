package com.nobitech.jansignal.announcement.validation;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnnouncementValidatorTests {

        private final DomainPolicyRegistry registry = new DomainPolicyRegistry();
        private final AnnouncementValidator validator = new AnnouncementValidator();
        private final Instant now = Instant.parse("2026-12-17T10:00:00Z");

        @Test
        void validatesAllSixDomainsAtSubmission() {
                Instant exp = now.plusSeconds(3600);

                assertThat(validator.validate(registry.resolve(DomainType.RAILWAY, null),
                                AnnouncementCategory.PLATFORM_CHANGE,
                                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"),
                                new AnnouncementContent("Platform Change", "Departing from Platform 4", "Platform 4",
                                                "10:30", "Board", AnnouncementPriority.HIGH, "en",
                                                Map.of("trainNumber", "12855", "platform", "4"), exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();

                assertThat(validator.validate(registry.resolve(DomainType.AIRPORT, null),
                                AnnouncementCategory.GATE_CHANGE,
                                new SubjectReference("FLIGHT", "AI-402", "2026-12-17", "Flight AI-402"),
                                new AnnouncementContent("Gate Change", "Now at Gate B12", "Gate B12", "11:00", "Board",
                                                AnnouncementPriority.HIGH, "en",
                                                Map.of("flight", "AI-402", "gate", "B12"), exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();

                assertThat(validator.validate(registry.resolve(DomainType.HOSPITAL, null),
                                AnnouncementCategory.QUEUE_UPDATE,
                                new SubjectReference("TOKEN", "Q102", "2026-12-17-AM", "Token Q102"),
                                new AnnouncementContent("OPD Update", "Room 204", "Room 204", "10:15", "Proceed",
                                                AnnouncementPriority.NORMAL, "en", Map.of("department", "Orthopedics"),
                                                exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();

                assertThat(validator.validate(registry.resolve(DomainType.UNIVERSITY, null),
                                AnnouncementCategory.SCHEDULE_UPDATE,
                                new SubjectReference("EXAM", "CS101", "2026-12-17-AM", "CS101"),
                                new AnnouncementContent("Exam Hall", "Moved to LT-3", "LT-3", "14:00", "Report",
                                                AnnouncementPriority.HIGH, "en", Map.of("courseCode", "CS101"), exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();

                assertThat(validator.validate(registry.resolve(DomainType.WEDDING, null),
                                AnnouncementCategory.SCHEDULE_UPDATE,
                                new SubjectReference("CEREMONY", "SANGEET", "2026-12-17", "Sangeet"),
                                new AnnouncementContent("Sangeet", "Starts at 7:30 PM", "Garden", "19:30", "Join",
                                                AnnouncementPriority.NORMAL, "en", Map.of(), exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();

                assertThat(validator.validate(registry.resolve(DomainType.FESTIVAL, null),
                                AnnouncementCategory.SCHEDULE_UPDATE,
                                new SubjectReference("STAGE", "MAIN", "2026-12-17-NIGHT", "Main Stage"),
                                new AnnouncementContent("Stage Update", "Rescheduled to 9 PM", "Main Stage", "21:00",
                                                "Enjoy", AnnouncementPriority.NORMAL, "en", Map.of("stageName", "Main"),
                                                exp),
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = DomainType.class, names = { "RAILWAY", "AIRPORT", "HOSPITAL", "UNIVERSITY", "WEDDING",
                        "FESTIVAL" })
        void supportsGeneralAnnouncementsAndExcludesStrictLock(DomainType domain) {
                DomainPolicy policy = registry.resolve(domain, null);
                SubjectReference general = new SubjectReference("GENERAL", null, "2026-12-17", "General");
                AnnouncementContent content = new AnnouncementContent(
                                "यात्री ध्यान दें", "पीने का पानी गेट 3 के पास उपलब्ध है।", "Gate 3", null, "Note",
                                AnnouncementPriority.NORMAL, "hi", Map.of(), now.plusSeconds(3600));

                assertThat(validator.validate(policy, AnnouncementCategory.GENERAL, general, content,
                                ValidationStage.SUBMISSION, now).isValid()).isTrue();
                assertThat(policy.requiresSubjectLock(AnnouncementCategory.GENERAL, general)).isFalse();
        }

        @Test
        void rejectsInvalidSubmissionAndSupportsDraftStageAndCustomDomains() {
                DomainPolicy railway = registry.resolve(DomainType.RAILWAY, null);
                AnnouncementContent missingLoc = new AnnouncementContent("Platform", "Changed", null, "10:00", "Board",
                                AnnouncementPriority.HIGH, "en", Map.of(), now.minusSeconds(1));

                assertThat(validator.validate(railway, AnnouncementCategory.PLATFORM_CHANGE, null, missingLoc,
                                ValidationStage.DRAFT, now).isValid()).isTrue();

                ValidationResult subResult = validator.validate(railway, AnnouncementCategory.PLATFORM_CHANGE,
                                new SubjectReference("FLIGHT", "AI-402", "2026-12-17", "Flight"), missingLoc,
                                ValidationStage.SUBMISSION, now);
                assertThat(subResult.isValid()).isFalse();
                assertThat(subResult.violations()).extracting(ValidationViolation::code)
                                .contains("UNSUPPORTED_SUBJECT_TYPE", "ANNOUNCEMENT_EXPIRED", "LOCATION_REQUIRED",
                                                "MISSING_DOMAIN_ATTRIBUTE");
                assertThatThrownBy(() -> subResult.violations().add(new ValidationViolation("X", "y", "z")))
                                .isInstanceOf(UnsupportedOperationException.class);

                assertThatThrownBy(() -> registry.resolve(DomainType.CUSTOM, "UNKNOWN"))
                                .isInstanceOf(IllegalArgumentException.class);
                registry.registerCustomPolicy("METRO",
                                new DomainPolicy("CUSTOM:METRO", Set.of("METRO_LINE", "GENERAL"),
                                                Set.of(AnnouncementCategory.DELAY, AnnouncementCategory.GENERAL),
                                                Set.of(AnnouncementCategory.DELAY), Map.of()));
                assertThat(registry.resolve(DomainType.CUSTOM, "metro").domainNamespace()).isEqualTo("CUSTOM:METRO");
        }
}
