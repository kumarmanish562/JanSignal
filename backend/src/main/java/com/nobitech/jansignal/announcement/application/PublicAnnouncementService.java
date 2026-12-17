package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementValidity;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.common.api.pagination.CursorContext;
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

        public PublicVenueInfo getPublicVenueByQr(String qrOrSlug) {
                VenueItem venue = resolveActiveVenue(qrOrSlug);
                DomainType domainType = venue.getDomainType() == null
                                ? DomainType.CUSTOM
                                : DomainType.valueOf(venue.getDomainType());
                // Only advertise languages actually supported by the current implementation (English).
                List<String> supportedLanguages = List.of("en");
                return new PublicVenueInfo(
                                venue.getName(),
                                domainType,
                                venue.getQrOrSlug() != null ? venue.getQrOrSlug() : qrOrSlug,
                                supportedLanguages);
        }

        public PageResponse<CurrentPublication> getPublicFeedPageByQr(
                        String qrOrSlug, int limit, String cursor, CursorCodec cursorCodec) {
                VenueItem venue = resolveActiveVenue(qrOrSlug);
                CursorContext ctx = CursorContext.publicFeed(venue.getTenantId(), venue.getVenueId());
                var startKey = cursorCodec.decode(cursor, ctx);
                Instant now = clock.instant();
                PagedResult<CurrentPublicationItem> page = publicationRepository.listPublicFeed(
                                venue.getTenantId(), venue.getVenueId(), now, limit, startKey);
                List<CurrentPublication> items = page.items().stream().map(this::toPublicDomain).toList();
                String nextCursor = cursorCodec.encode(page.lastEvaluatedKey(), ctx);
                return new PageResponse<>(items, nextCursor);
        }

        public List<CurrentPublication> getPublicFeedByQr(String qrOrSlug, int limit) {
                VenueItem venue = resolveActiveVenue(qrOrSlug);
                Instant now = clock.instant();
                PagedResult<CurrentPublicationItem> page = publicationRepository.listPublicFeed(
                                venue.getTenantId(), venue.getVenueId(), now, limit, null);
                return page.items().stream().map(this::toPublicDomain).toList();
        }

        public CurrentPublication getCurrentPublicationByQr(String qrOrSlug, String announcementId) {
                VenueItem venue = resolveActiveVenue(qrOrSlug);
                return getCurrentPublication(venue.getTenantId(), venue.getVenueId(), announcementId);
        }

        private VenueItem resolveActiveVenue(String qrOrSlug) {
                PublicVenueLookupItem lookup = lookupRepository.findByQrOrSlug(qrOrSlug)
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));
                TenantItem tenant = tenantRepository.findById(lookup.getTenantId())
                                .filter(t -> "ACTIVE".equals(t.getStatus()))
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));
                return venueRepository.findById(tenant.getTenantId(), lookup.getVenueId())
                                .filter(v -> "ACTIVE".equals(v.getStatus()))
                                .orElseThrow(() -> new ResourceNotFoundException("Public venue not found"));
        }

        public record PublicVenueInfo(
                        String venueName,
                        DomainType domainType,
                        String qrSlug,
                        List<String> supportedLanguages) {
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
