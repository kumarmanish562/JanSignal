package com.nobitech.jansignal.announcement.validation;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.SubjectReference;

import java.util.Map;
import java.util.Set;

public record DomainPolicy(
        String domainNamespace,
        Set<String> allowedSubjectTypes,
        Set<AnnouncementCategory> allowedCategories,
        Set<AnnouncementCategory> strictSubjectLockCategories,
        Map<AnnouncementCategory, Set<String>> requiredDomainAttributesByCategory) {
    public DomainPolicy {
        allowedSubjectTypes = allowedSubjectTypes == null ? Set.of() : Set.copyOf(allowedSubjectTypes);
        allowedCategories = allowedCategories == null ? Set.of() : Set.copyOf(allowedCategories);
        strictSubjectLockCategories = strictSubjectLockCategories == null ? Set.of()
                : Set.copyOf(strictSubjectLockCategories);
        requiredDomainAttributesByCategory = requiredDomainAttributesByCategory == null ? Map.of()
                : Map.copyOf(requiredDomainAttributesByCategory);
    }

    public boolean requiresSubjectLock(AnnouncementCategory category, SubjectReference subjectRef) {
        if (subjectRef == null || subjectRef.isGeneral()) {
            return false;
        }
        return strictSubjectLockCategories.contains(category);
    }
}
