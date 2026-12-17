package com.nobitech.jansignal.announcement.validation;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.venue.domain.DomainType;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class DomainPolicyRegistry {

    private final Map<String, DomainPolicy> policies = new HashMap<>();

    public DomainPolicyRegistry() {
        registerDefaults();
    }

    private void registerDefaults() {
        Set<AnnouncementCategory> allCats = EnumSet.allOf(AnnouncementCategory.class);
        Set<AnnouncementCategory> strictOps = EnumSet.of(
                AnnouncementCategory.DELAY, AnnouncementCategory.GATE_CHANGE,
                AnnouncementCategory.PLATFORM_CHANGE, AnnouncementCategory.SCHEDULE_UPDATE,
                AnnouncementCategory.CANCELLATION, AnnouncementCategory.QUEUE_UPDATE);

        policies.put("RAILWAY", new DomainPolicy(
                "RAILWAY", Set.of("TRAIN", "GENERAL"), allCats, strictOps,
                Map.of(AnnouncementCategory.PLATFORM_CHANGE, Set.of("trainNumber", "platform"))));

        policies.put("AIRPORT", new DomainPolicy(
                "AIRPORT", Set.of("FLIGHT", "GENERAL"), allCats, strictOps,
                Map.of(AnnouncementCategory.GATE_CHANGE, Set.of("flight", "gate"))));

        policies.put("HOSPITAL", new DomainPolicy(
                "HOSPITAL", Set.of("CLINIC", "TOKEN", "GENERAL"), allCats, strictOps,
                Map.of(AnnouncementCategory.QUEUE_UPDATE, Set.of("department"))));

        policies.put("UNIVERSITY", new DomainPolicy(
                "UNIVERSITY", Set.of("COURSE", "EXAM", "GENERAL"), allCats, strictOps,
                Map.of(AnnouncementCategory.SCHEDULE_UPDATE, Set.of("courseCode"))));

        policies.put("WEDDING", new DomainPolicy(
                "WEDDING", Set.of("CEREMONY", "EVENT", "GENERAL"), allCats, strictOps,
                Map.of()));

        policies.put("FESTIVAL", new DomainPolicy(
                "FESTIVAL", Set.of("STAGE", "PERFORMANCE", "GENERAL"), allCats, strictOps,
                Map.of(AnnouncementCategory.SCHEDULE_UPDATE, Set.of("stageName"))));
    }

    public void registerCustomPolicy(String customDomainKey, DomainPolicy policy) {
        if (customDomainKey == null || customDomainKey.isBlank()) {
            throw new IllegalArgumentException("customDomainKey must not be blank");
        }
        policies.put("CUSTOM:" + customDomainKey.trim().toUpperCase(Locale.ROOT), policy);
    }

    public DomainPolicy resolve(DomainType domainType, String customDomainKey) {
        if (domainType == null) {
            throw new IllegalArgumentException("domainType must not be null");
        }
        String key = domainType == DomainType.CUSTOM
                ? "CUSTOM:" + (customDomainKey == null ? "" : customDomainKey.trim().toUpperCase(Locale.ROOT))
                : domainType.name();
        DomainPolicy policy = policies.get(key);
        if (policy == null) {
            throw new IllegalArgumentException("Unsupported domain policy: " + key);
        }
        return policy;
    }
}
