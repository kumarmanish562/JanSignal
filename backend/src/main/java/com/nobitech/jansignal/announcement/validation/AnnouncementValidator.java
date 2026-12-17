package com.nobitech.jansignal.announcement.validation;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementValidity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AnnouncementValidator {

    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final int MAX_DOMAIN_ATTRS = 20;

    public ValidationResult validate(
            DomainPolicy policy,
            AnnouncementCategory category,
            SubjectReference subjectRef,
            AnnouncementContent content,
            ValidationStage stage,
            Instant now) {

        List<ValidationViolation> violations = new ArrayList<>();
        if (policy == null) {
            violations.add(new ValidationViolation("POLICY_MISSING", "domainPolicy", "Domain policy is required"));
            return new ValidationResult(violations);
        }
        if (content == null) {
            violations.add(new ValidationViolation("CONTENT_MISSING", "content", "Announcement content is required"));
            return new ValidationResult(violations);
        }

        if (content.title().length() > MAX_TITLE_LENGTH) {
            violations.add(new ValidationViolation("TITLE_TOO_LONG", "title",
                    "Title exceeds " + MAX_TITLE_LENGTH + " characters"));
        }
        if (content.message().length() > MAX_MESSAGE_LENGTH) {
            violations.add(new ValidationViolation("MESSAGE_TOO_LONG", "message",
                    "Message exceeds " + MAX_MESSAGE_LENGTH + " characters"));
        }
        if (content.domainAttributes().size() > MAX_DOMAIN_ATTRS) {
            violations.add(new ValidationViolation("TOO_MANY_DOMAIN_ATTRIBUTES", "domainAttributes",
                    "At most " + MAX_DOMAIN_ATTRS + " attributes allowed"));
        }
        for (Map.Entry<String, String> entry : content.domainAttributes().entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getKey().length() > 64) {
                violations.add(
                        new ValidationViolation("INVALID_ATTRIBUTE_KEY", "domainAttributes", "Invalid attribute key"));
            }
            if (entry.getValue() != null && entry.getValue().length() > 256) {
                violations.add(new ValidationViolation("INVALID_ATTRIBUTE_VALUE", "domainAttributes." + entry.getKey(),
                        "Attribute value exceeds 256 characters"));
            }
        }

        if (stage == ValidationStage.DRAFT) {
            return new ValidationResult(violations);
        }

        // SUBMISSION stage rules
        if (category == null || !policy.allowedCategories().contains(category)) {
            violations.add(new ValidationViolation("UNSUPPORTED_CATEGORY", "category",
                    "Category is not supported for domain " + policy.domainNamespace()));
        }
        if (subjectRef == null) {
            violations.add(new ValidationViolation("SUBJECT_MISSING", "subjectReference",
                    "SubjectReference is required for submission"));
        } else if (!subjectRef.isGeneral()
                && !policy.allowedSubjectTypes().contains(subjectRef.subjectType().toUpperCase(Locale.ROOT))) {
            violations.add(new ValidationViolation("UNSUPPORTED_SUBJECT_TYPE", "subjectReference.subjectType",
                    "Subject type " + subjectRef.subjectType() + " is not supported for " + policy.domainNamespace()));
        }

        if (now != null && !new AnnouncementValidity(content.expiresAt()).isActiveAt(now)) {
            violations.add(new ValidationViolation("ANNOUNCEMENT_EXPIRED", "expiresAt",
                    "Announcement expiration must be in the future"));
        }

        if (category != null) {
            if ((category == AnnouncementCategory.PLATFORM_CHANGE || category == AnnouncementCategory.GATE_CHANGE)
                    && (content.location() == null || content.location().isBlank())) {
                violations.add(new ValidationViolation("LOCATION_REQUIRED", "location",
                        "Destination location is required for " + category));
            }
            if (category == AnnouncementCategory.SCHEDULE_UPDATE
                    && (content.scheduledTime() == null || content.scheduledTime().isBlank())) {
                violations.add(new ValidationViolation("SCHEDULED_TIME_REQUIRED", "scheduledTime",
                        "Scheduled time is required for SCHEDULE_UPDATE"));
            }
            if (category == AnnouncementCategory.SAFETY_ADVISORY
                    && (content.requiredAction() == null || content.requiredAction().isBlank())) {
                violations.add(new ValidationViolation("REQUIRED_ACTION_MISSING", "requiredAction",
                        "Required action is required for SAFETY_ADVISORY"));
            }
            if ((category == AnnouncementCategory.DELAY || category == AnnouncementCategory.CANCELLATION)
                    && (subjectRef == null || subjectRef.isGeneral())) {
                violations.add(new ValidationViolation("SUBJECT_REQUIRED_FOR_CATEGORY", "subjectReference",
                        category + " requires a non-GENERAL subject"));
            }

            Set<String> reqAttrs = policy.requiredDomainAttributesByCategory().getOrDefault(category, Set.of());
            for (String reqAttr : reqAttrs) {
                String val = content.domainAttributes().get(reqAttr);
                if (val == null || val.isBlank()) {
                    violations.add(new ValidationViolation("MISSING_DOMAIN_ATTRIBUTE", "domainAttributes." + reqAttr,
                            "Required domain attribute missing: " + reqAttr));
                }
            }
        }

        return new ValidationResult(violations);
    }
}
