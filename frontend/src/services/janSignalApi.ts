import { apiFetch, newIdempotencyKey } from '../lib/apiClient';
import { env } from '../lib/env';
import type {
  AccessibleTenantResponse,
  AccessibleVenueResponse,
  AnnouncementCategory,
  AnnouncementOperationResponse,
  AnnouncementPriority,
  AnnouncementVersionResponse,
  AudioUploadResponse,
  AuthMeResponse,
  ExtractionResponse,
  OperatorMembershipSummary,
  PageResponse,
  SpeechStatusResponse,
  VenueAnalyticsResponse,
  PublicAnnouncementResponse,
  PublicVenueResponse,
  ReconciliationResponse,
  ReconciliationComparisonResponse,
  AuditEventSummaryResponse,
  TenantSummaryResponse,
  OperatorAdminResponse,
  VenueAdminResponse,
  TranscriptionResponse,
  TranslationResponse,
} from '../types/api';

export const janSignalApi = {
  // Auth & workspace discovery
  getMe: () => apiFetch<AuthMeResponse>('/api/v1/auth/me'),
  getTenants: () => apiFetch<AccessibleTenantResponse[]>('/api/v1/auth/tenants'),
  getMemberships: () => apiFetch<OperatorMembershipSummary[]>('/api/v1/auth/memberships'),
  getVenues: (tenantId: string) =>
    apiFetch<AccessibleVenueResponse[]>(`/api/v1/auth/tenants/${encodeURIComponent(tenantId)}/venues`),

  // Audio Upload
  uploadAudio: (tenantId: string, venueId: string, file: File) => {
    const formData = new FormData();
    formData.append('file', file);
    return apiFetch<AudioUploadResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/audio/upload`,
      { method: 'POST', body: formData },
    );
  },

  // Transcribe
  startTranscription: (tenantId: string, venueId: string, uploadId: string, languageCode: string) =>
    apiFetch<TranscriptionResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/transcriptions`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ uploadId, languageCode }),
      },
    ),

  getTranscription: (tenantId: string, venueId: string, transcriptionId: string) =>
    apiFetch<TranscriptionResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/transcriptions/${encodeURIComponent(transcriptionId)}`,
    ),

  // Bedrock Extraction
  extractAnnouncement: (
    tenantId: string,
    venueId: string,
    payload: { transcriptionId?: string; text?: string; domain: string },
  ) =>
    apiFetch<ExtractionResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/extractions`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      },
    ),

  // Announcements
  createAnnouncement: (
    tenantId: string,
    venueId: string,
    payload: {
      category: AnnouncementCategory;
      subject: {
        subjectType: string;
        subjectIdentifier: string;
        occurrenceKey: string;
        displayLabel?: string;
      };
      content: {
        title: string;
        message: string;
        location?: string | null;
        scheduledTime?: string | null;
        requiredAction?: string | null;
        priority: AnnouncementPriority;
        language: string;
        domainAttributes?: Record<string, string>;
      };
    },
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('draft'),
        },
        body: JSON.stringify(payload),
      },
    ),

  createCorrectionVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    payload: {
      category: AnnouncementCategory;
      content: {
        title: string;
        message: string;
        location?: string | null;
        scheduledTime?: string | null;
        requiredAction?: string | null;
        priority: AnnouncementPriority;
        language: string;
        domainAttributes?: Record<string, string>;
      };
    },
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('corr'),
        },
        body: JSON.stringify(payload),
      },
    ),

  getAnnouncementVersions: (tenantId: string, venueId: string, announcementId: string) =>
    apiFetch<PageResponse<AnnouncementVersionResponse>>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions?limit=20`,
    ),

  submitForVerification: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    expectedDraftRevision: number,
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/submit`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('sub'),
        },
        body: JSON.stringify({ expectedDraftRevision }),
      },
    ),

  // Verification Queue & Lifecycle
  listPendingVerification: (tenantId: string, venueId: string) =>
    apiFetch<PageResponse<AnnouncementVersionResponse>>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/verification-queue?limit=20`,
    ),

  verifyVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    expectedContentFingerprint: string,
    reason = 'Verified by operator',
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/verify`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('ver'),
        },
        body: JSON.stringify({ expectedContentFingerprint, reason }),
      },
    ),

  rejectVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    reason: string,
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/reject`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('rej'),
        },
        body: JSON.stringify({ reason }),
      },
    ),

  publishVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    expectedAggregateRevision = 1,
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/publish`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('pub'),
        },
        body: JSON.stringify({ expectedAggregateRevision }),
      },
    ),

  supersedeVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    expectedPublicationRevision: number,
    reconciliationId: string,
  ) =>
    apiFetch<AnnouncementOperationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/supersede`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('sup'),
        },
        body: JSON.stringify({ expectedPublicationRevision, reconciliationId }),
      },
    ),

  // Reconciliation
  listConflicts: (tenantId: string, venueId: string) =>
    apiFetch<PageResponse<ReconciliationResponse>>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/reconciliation/conflicts?limit=20`,
    ),

  getConflictComparison: (tenantId: string, venueId: string, reconciliationId: string) =>
    apiFetch<ReconciliationComparisonResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/reconciliation/conflicts/${encodeURIComponent(reconciliationId)}/comparison`,
    ),

  getAnnouncementAudit: (tenantId: string, venueId: string, announcementId: string) =>
    apiFetch<AuditEventSummaryResponse[]>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/audit`,
    ),

  listVenueAudit: (tenantId: string, venueId: string) =>
    apiFetch<AuditEventSummaryResponse[]>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/audit`,
    ),

  getVenueAnalytics: (tenantId: string, venueId: string) =>
    apiFetch<VenueAnalyticsResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/analytics`,
    ),

  getTranslation: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    targetLanguage: string,
  ) =>
    apiFetch<TranslationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/translations/${encodeURIComponent(targetLanguage)}`,
    ),

  resolveConflict: (
    tenantId: string,
    venueId: string,
    reconciliationId: string,
    payload: {
      resolutionType: 'APPROVE_SUPERSESSION' | 'KEEP_CURRENT' | 'REJECT_CANDIDATE';
      selectedAnnouncementId: string;
      selectedVersion: number;
      expectedPublicationRevision: number;
      reason: string;
    },
  ) =>
    apiFetch<void>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/reconciliation/conflicts/${encodeURIComponent(reconciliationId)}/resolve`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': newIdempotencyKey('res'),
        },
        body: JSON.stringify(payload),
      },
    ),

  // Translation
  translateVersion: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    targetLanguage = 'hi',
  ) =>
    apiFetch<TranslationResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/translate?targetLanguage=${encodeURIComponent(targetLanguage)}`,
      { method: 'POST' },
    ),

  // Public Feed (anonymous, no auth)
  getPublicVenue: (publicVenueId: string) =>
    apiFetch<PublicVenueResponse>(`/api/v1/public/venues/${encodeURIComponent(publicVenueId)}`, {
      requireAuth: false,
    }),

  getPublicFeed: (publicVenueId: string, lang = 'en') =>
    apiFetch<PageResponse<PublicAnnouncementResponse>>(
      `/api/v1/public/venues/${encodeURIComponent(publicVenueId)}/announcements?limit=20&lang=${encodeURIComponent(lang)}`,
      { requireAuth: false },
    ),

  getPublicAnnouncement: (publicVenueId: string, announcementId: string, lang = 'en') =>
    apiFetch<PublicAnnouncementResponse>(
      `/api/v1/public/venues/${encodeURIComponent(publicVenueId)}/announcements/${encodeURIComponent(announcementId)}?lang=${encodeURIComponent(lang)}`,
      { requireAuth: false },
    ),

  // Speech Synthesis (Amazon Polly)
  synthesizeSpeech: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    targetLanguage: string,
  ) =>
    apiFetch<SpeechStatusResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/speech?targetLanguage=${encodeURIComponent(targetLanguage)}`,
      { method: 'POST' },
    ),

  getOperatorSpeechStatus: (
    tenantId: string,
    venueId: string,
    announcementId: string,
    version: number,
    targetLanguage: string,
  ) =>
    apiFetch<SpeechStatusResponse>(
      `/api/v1/operator/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}/announcements/${encodeURIComponent(announcementId)}/versions/${version}/speech/${encodeURIComponent(targetLanguage)}`,
    ),

  getPublicAudioStatus: (publicVenueId: string, announcementId: string, lang = 'en') =>
    apiFetch<SpeechStatusResponse>(
      `/api/v1/public/venues/${encodeURIComponent(publicVenueId)}/announcements/${encodeURIComponent(announcementId)}/audio/status?lang=${encodeURIComponent(lang)}`,
      { requireAuth: false },
    ),

  getPublicAudioUrl: (publicVenueId: string, announcementId: string, lang = 'en') =>
    `${env.apiBaseUrl}/api/v1/public/venues/${encodeURIComponent(publicVenueId)}/announcements/${encodeURIComponent(announcementId)}/audio?lang=${encodeURIComponent(lang)}`,

  // Tenant, Venue & Operator Administration (TENANT_ADMIN)
  getAdminTenant: (tenantId: string) =>
    apiFetch<TenantSummaryResponse>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}`),

  updateAdminTenant: (tenantId: string, payload: { name: string; status: string }) =>
    apiFetch<TenantSummaryResponse>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  listAdminVenues: (tenantId: string) =>
    apiFetch<VenueAdminResponse[]>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}/venues`),

  createAdminVenue: (
    tenantId: string,
    payload: {
      venueId: string;
      name: string;
      domainType: string;
      timezone: string;
      defaultLanguage: string;
      supportedLanguages: string[];
      qrOrSlug: string;
    },
  ) =>
    apiFetch<VenueAdminResponse>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}/venues`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  updateAdminVenue: (
    tenantId: string,
    venueId: string,
    payload: {
      name: string;
      domainType: string;
      timezone: string;
      defaultLanguage: string;
      supportedLanguages: string[];
      status: string;
    },
  ) =>
    apiFetch<VenueAdminResponse>(
      `/api/v1/admin/tenants/${encodeURIComponent(tenantId)}/venues/${encodeURIComponent(venueId)}`,
      {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      },
    ),

  listAdminOperators: (tenantId: string) =>
    apiFetch<OperatorAdminResponse[]>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}/operators`),

  upsertAdminOperator: (
    tenantId: string,
    payload: {
      issuer: string;
      subject: string;
      roles: string[];
      venueIds: string[];
      status: string;
    },
  ) =>
    apiFetch<OperatorAdminResponse>(`/api/v1/admin/tenants/${encodeURIComponent(tenantId)}/operators`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),
};
