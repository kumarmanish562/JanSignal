package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementValidity;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.TenantRepository;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import com.nobitech.jansignal.venue.persistence.VenueRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class PublicAnnouncementService {

        private final PublicVenueLookupRepository lookupRepository;
        private final TenantRepository tenantRepository;
        private final VenueRepository venueRepository;
        private final CurrentPublicationRepository publicationRepository;
        private final Clock clock;

        @Autowired
        public PublicAnnouncementService(
                        PublicVenueLookupRepository lookupRepository,
                        TenantRepository tenantRepository,
                        VenueRepository venueRepository,
                        CurrentPublicationRepository publicationRepository) {
                this(lookupRepository, tenantRepository, venueRepository, publicationRepository, Clock.systemUTC());
        }

        public PublicAnnouncementService(
                        PublicVenueLookupRepository lookupRepository,
                        TenantRepository tenantRepository,
                        VenueRepository venueRepository,
                        CurrentPublicationRepository publicationRepository,
                        Clock clock) {
                this.lookupRepository = lookupRepository;
                this.tenantRepository = tenantRepository;
                this.venueRepository = venueRepository;
                this.publicationRepository = publicationRepository;
                this.clock = clock;
        }

        public List<CurrentPublication> getPublicFeedByQr(String qrOrSlug, int limit) {
                PublicVenueLookupItem lookup = lookupRepository.findByQrOrSlug(qrOrSlug)
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));
                TenantItem tenant = tenantRepository.findById(lookup.getTenantId())
                                .filter(t -> "ACTIVE".equals(t.getStatus()))
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));
                VenueItem venue = venueRepository.findById(tenant.getTenantId(), lookup.getVenueId())
                                .filter(v -> "ACTIVE".equals(v.getStatus()))
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));

                Instant now = clock.instant();
                PagedResult<CurrentPublicationItem> page = publicationRepository.listPublicFeed(
                                tenant.getTenantId(), venue.getVenueId(), now, limit, null);
                return page.items().stream().map(this::toPublicDomain).toList();
        }

        public CurrentPublication getCurrentPublication(String tenantId, String venueId, String announcementId) {
                Instant now = clock.instant();
                CurrentPublicationItem item = publicationRepository.findCurrent(tenantId, venueId, announcementId)
                                .filter(cp -> new AnnouncementValidity(cp.getExpiresAt()).isActiveAt(now))
                                .orElseThrow(() -> new ResourceNotFoundException("Current publication not found"));
                return toPublicDomain(item);
        }

        private CurrentPublication toPublicDomain(CurrentPublicationItem item) {
                AnnouncementPriority priority = item.getPriority() == null
                                ? AnnouncementPriority.NORMAL
                                : AnnouncementPriority.valueOf(item.getPriority());
                AnnouncementCategory category = item.getCategory() == null
                                ? AnnouncementCategory.GENERAL
                                : AnnouncementCategory.valueOf(item.getCategory());
                AnnouncementContent content = new AnnouncementContent(
                                item.getTitle(), item.getMessage(), item.getLocation(),
                                item.getScheduledTime(), item.getRequiredAction(),
                                priority, "en", item.getDomainAttributes(), item.getExpiresAt());
                return new CurrentPublication(
                                item.getAnnouncementId(), item.getTenantId(), item.getVenueId(),
                                item.getPublishedVersionNumber(), item.getPublicationRevision(),
                                category, content, AnnouncementMapper.toDomain(item.getSubjectReference()),
                                item.getSourceContentFingerprint(), item.getPublishedAt());
        }
}
