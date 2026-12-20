export type DomainType =
  | 'RAILWAY'
  | 'AIRPORT'
  | 'HOSPITAL'
  | 'UNIVERSITY'
  | 'WEDDING'
  | 'FESTIVAL';

export type AnnouncementCategory =
  | 'DELAY'
  | 'GATE_CHANGE'
  | 'PLATFORM_CHANGE'
  | 'SCHEDULE_UPDATE'
  | 'CANCELLATION'
  | 'SAFETY_ADVISORY'
  | 'QUEUE_UPDATE'
  | 'GENERAL';

export type AnnouncementPriority = 'CRITICAL' | 'HIGH' | 'NORMAL' | 'LOW';

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  errors?: Record<string, string>;
}

export interface AuthMeResponse {
  subject: string;
  issuer: string;
  authenticated: boolean;
  hasActiveMembership: boolean;
  displayName: string | null;
  email: string | null;
}

export interface AccessibleTenantResponse {
  tenantId: string;
  name: string;
  status: string;
}

export interface OperatorMembershipSummary {
  tenantId: string;
  tenantName: string;
  roles: string[];
  venueIds: string[];
  status: string;
}

export interface AccessibleVenueResponse {
  tenantId: string;
  venueId: string;
  name: string;
  domainType: DomainType | string;
  qrSlug: string;
  supportedLanguages: string[];
  status: string;
}

export interface AudioUploadResponse {
  uploadId: string;
  venueId: string;
  audioFormat: string;
  contentType: string;
  fileSizeBytes: number;
  status: string;
  createdAt: string;
}

export interface TranscriptionResponse {
  transcriptionId: string;
  uploadId: string;
  languageCode: string;
  status: 'PENDING' | 'SUBMITTED' | 'IN_PROGRESS' | 'COMPLETED' | 'FAILED';
  transcript: string | null;
  createdAt: string;
  updatedAt: string;
  failureReason: string | null;
}

export interface ExtractedAnnouncementDraft {
  domain: string;
  subjectType: string | null;
  subjectIdentifier: string | null;
  category: string | null;
  title: string | null;
  message: string | null;
  location: string | null;
  scheduledTime: string | null;
  priority: string | null;
  requiredAction: string | null;
  sourceLanguage: string | null;
  missingFields: string[];
  ambiguousFields: string[];
}

export interface ExtractionResponse {
  extracted: ExtractedAnnouncementDraft;
  sourceText: string;
  sourceType: 'TRANSCRIPTION' | 'MANUAL_TEXT';
  transcriptionId: string | null;
  validationErrors: string[];
  validationWarnings: string[];
  operatorReviewRequired: boolean;
  eligibleForDraftCreation: boolean;
}

export interface AnnouncementVersionResponse {
  announcementId: string;
  versionNumber: number;
  draftRevision: number;
  category: AnnouncementCategory;
  subjectReference: {
    subjectType: string;
    subjectIdentifier: string;
    occurrenceKey: string;
    displayLabel: string | null;
  };
  content: {
    title: string;
    message: string;
    location: string | null;
    scheduledTime: string | null;
    requiredAction: string | null;
    priority: AnnouncementPriority;
    language: string;
    domainAttributes: Record<string, string>;
    expiresAt: string | null;
  };
  contentFingerprint: string;
  verificationStatus: string;
  publicationStatus: string;
  createdAt: string;
}

export interface AnnouncementOperationResponse {
  announcementId: string;
  versionNumber: number;
  draftRevision: number;
  verificationStatus: string;
  publicationStatus: string;
  publicationRevision?: number;
}

export interface ReconciliationResponse {
  reconciliationId: string;
  status: string;
  matchOutcome: string;
  resolutionType: string | null;
  selectedAnnouncementId: string;
  selectedVersion: number;
  expectedPublicationRevision: number;
  candidateAnnouncementIds: string[];
  createdAt: string;
  resolvedAt: string | null;
}

export interface TranslationResponse {
  announcementId: string;
  versionNumber: number;
  sourceLanguage: string;
  targetLanguage: string;
  status: 'TRANSLATED' | 'UNAVAILABLE';
  translatedTitle: string | null;
  translatedMessage: string | null;
  translatedRequiredAction: string | null;
  translatedLocation: string | null;
  failureReason: string | null;
  updatedAt: string;
}

export interface PublicVenueResponse {
  venueName: string;
  domainType: string;
  qrSlug: string;
  supportedLanguages: string[];
}

export interface PublicAnnouncementResponse {
  announcementId: string;
  category: AnnouncementCategory;
  title: string;
  message: string;
  location: string | null;
  scheduledTime: string | null;
  requiredAction: string | null;
  priority: AnnouncementPriority;
  language: string;
  publishedVersionNumber: number;
  publicationRevision: number;
  domainAttributes: Record<string, string>;
  publishedAt: string;
  expiresAt: string | null;
}

export interface PageResponse<T> {
  items: T[];
  nextCursor: string | null;
}

export interface TenantSummaryResponse {
  tenantId: string;
  name: string;
  status: string;
  revision: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface VenueAdminResponse {
  tenantId: string;
  venueId: string;
  name: string;
  domainType: string;
  timezone: string;
  defaultLanguage: string;
  supportedLanguages: string[];
  qrOrSlug: string;
  status: string;
  revision: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface OperatorAdminResponse {
  tenantId: string;
  issuer: string;
  subject: string;
  roles: string[];
  venueIds: string[];
  status: string;
  membershipRevision: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface FieldDifference {
  field: string;
  currentValue: string | null;
  candidateValue: string | null;
  differenceType: 'CHANGED' | 'ADDED' | 'REMOVED' | 'UNCHANGED';
  requiresReview: boolean;
}

export interface ReconciliationComparisonResponse {
  reconciliationId: string;
  status: string;
  matchOutcome: string;
  expectedPublicationRevision: number;
  authoritativePublication: PublicAnnouncementResponse | null;
  candidateVersion: AnnouncementVersionResponse | null;
  fieldDifferences: FieldDifference[];
}

export interface AuditEventSummaryResponse {
  eventId: string;
  announcementId: string | null;
  eventType: string;
  actorSubject: string;
  actorRole: string;
  details: string | null;
  createdAt: string;
}

export interface VenueAnalyticsResponse {
  tenantId: string;
  venueId: string;
  generatedAt: string;
  boundedQueryLimit: number;
  activePublicationsCount: number;
  activePublicationsTruncated: boolean;
  pendingVerificationCount: number;
  pendingVerificationTruncated: boolean;
  pendingConflictsCount: number;
  pendingConflictsTruncated: boolean;
  liveSseConnections: number;
  activeByCategory: Record<string, number>;
  activeByPriority: Record<string, number>;
  conflictsByOutcome: Record<string, number>;
  recentAuditActions: Record<string, number>;
  recentPublications: Array<{
    announcementId: string;
    title: string;
    category: string;
    priority: string;
    publishedVersionNumber: number;
    publishedAt: string;
  }>;
  processMetrics: {
    publicationsInProcess: number;
    supersessionsInProcess: number;
    withdrawalsInProcess: number;
  };
}

export interface SpeechStatusResponse {
  announcementId: string;
  versionNumber: number;
  language: string;
  voiceId: string | null;
  engine: string | null;
  status: 'READY' | 'UNAVAILABLE' | 'UNSUPPORTED_VOICE';
  failureReason: string | null;
  updatedAt: string | null;
}
