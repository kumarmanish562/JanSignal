import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  AlertTriangle,
  CheckCircle2,
  FileAudio,
  FileText,
  MapPin,
  Mic,
  Sparkles,
  Upload,
} from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { MicrophoneRecorder } from '../components/MicrophoneRecorder';
import type {
  AnnouncementCategory,
  AnnouncementPriority,
  AudioUploadResponse,
  DomainType,
  ExtractionResponse,
} from '../types/api';

const DOMAINS: DomainType[] = ['RAILWAY', 'AIRPORT', 'HOSPITAL', 'UNIVERSITY', 'WEDDING', 'FESTIVAL'];
const CATEGORIES: AnnouncementCategory[] = [
  'GENERAL',
  'PLATFORM_CHANGE',
  'GATE_CHANGE',
  'DELAY',
  'SCHEDULE_UPDATE',
  'CANCELLATION',
  'SAFETY_ADVISORY',
  'QUEUE_UPDATE',
];
const PRIORITIES: AnnouncementPriority[] = ['CRITICAL', 'HIGH', 'NORMAL', 'LOW'];
const DOMAIN_DEFAULT_SUBJECT_TYPE: Record<DomainType, string> = {
  RAILWAY: 'TRAIN',
  AIRPORT: 'FLIGHT',
  HOSPITAL: 'CLINIC',
  UNIVERSITY: 'EXAM',
  WEDDING: 'CEREMONY',
  FESTIVAL: 'STAGE',
};

type InputMode = 'record' | 'upload' | 'manual';

export function CreateAnnouncementPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const navigate = useNavigate();

  const [domain, setDomain] = useState<DomainType>('RAILWAY');
  const [inputMode, setInputMode] = useState<InputMode>('record');
  const [languageCode, setLanguageCode] = useState('en-IN');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [audioPreviewUrl, setAudioPreviewUrl] = useState<string | null>(null);
  const [dragActive, setDragActive] = useState(false);
  const [uploadResult, setUploadResult] = useState<AudioUploadResponse | null>(null);
  const [transcriptionId, setTranscriptionId] = useState<string | null>(null);
  const [originalTranscript, setOriginalTranscript] = useState('');
  const [editedTranscript, setEditedTranscript] = useState('');
  const [manualText, setManualText] = useState('');
  const [extraction, setExtraction] = useState<ExtractionResponse | null>(null);

  // Editable draft fields (operator review & correction)
  const [correctionAnnouncementId, setCorrectionAnnouncementId] = useState('');
  const [category, setCategory] = useState<AnnouncementCategory>('GENERAL');
  const [subjectType, setSubjectType] = useState('TRAIN');
  const [subjectIdentifier, setSubjectIdentifier] = useState('');
  const [occurrenceKey, setOccurrenceKey] = useState('DEMO-001');
  const [title, setTitle] = useState('');
  const [message, setMessage] = useState('');
  const [location, setLocation] = useState('');
  const [scheduledTime, setScheduledTime] = useState('');
  const [requiredAction, setRequiredAction] = useState('');
  const [priority, setPriority] = useState<AnnouncementPriority>('NORMAL');

  const [busy, setBusy] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const previewUrlRef = useRef<string | null>(null);

  useEffect(() => {
    if (selectedVenue?.domainType && DOMAINS.includes(selectedVenue.domainType as DomainType)) {
      const nextDomain = selectedVenue.domainType as DomainType;
      setDomain(nextDomain);
      setSubjectType(DOMAIN_DEFAULT_SUBJECT_TYPE[nextDomain]);
    }
  }, [selectedVenue]);

  useEffect(() => {
    return () => {
      if (previewUrlRef.current) {
        URL.revokeObjectURL(previewUrlRef.current);
      }
    };
  }, []);

  // Controlled polling for transcription status; stops at terminal states
  const transcriptionQuery = useQuery({
    queryKey: ['transcription', selectedTenantId, selectedVenue?.venueId, transcriptionId],
    queryFn: () => janSignalApi.getTranscription(selectedTenantId, selectedVenue!.venueId, transcriptionId!),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId && transcriptionId),
    refetchInterval: (query) => {
      const st = query.state.data?.status;
      return st === 'COMPLETED' || st === 'FAILED' ? false : 3500;
    },
  });

  useEffect(() => {
    const transcript = transcriptionQuery.data?.transcript;
    if (transcriptionQuery.data?.status === 'COMPLETED' && transcript && !originalTranscript) {
      setOriginalTranscript(transcript);
      setEditedTranscript(transcript);
    }
  }, [transcriptionQuery.data, originalTranscript]);

  const setSelectedAudioFile = (file: File | null) => {
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
    setSelectedFile(file);
    setUploadResult(null);
    setTranscriptionId(null);
    setOriginalTranscript('');
    setEditedTranscript('');
    if (file) {
      const url = URL.createObjectURL(file);
      previewUrlRef.current = url;
      setAudioPreviewUrl(url);
    } else {
      setAudioPreviewUrl(null);
    }
  };

  const handleUploadAudio = async () => {
    if (!selectedVenue || !selectedFile || busy) return;
    setErrorMsg(null);
    setStatusMsg(null);
    if (selectedFile.size === 0 || selectedFile.size > 10 * 1024 * 1024) {
      setErrorMsg('Audio file must be non-empty and <= 10 MB.');
      return;
    }
    setBusy(true);
    try {
      const res = await janSignalApi.uploadAudio(selectedTenantId, selectedVenue.venueId, selectedFile);
      setUploadResult(res);
      setStatusMsg(`Audio uploaded to private S3 (${res.audioFormat}, ${Math.round(res.fileSizeBytes / 1024)} KB).`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Audio upload failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleStartTranscription = async () => {
    if (!selectedVenue || !uploadResult || busy) return;
    setErrorMsg(null);
    setBusy(true);
    try {
      const res = await janSignalApi.startTranscription(
        selectedTenantId,
        selectedVenue.venueId,
        uploadResult.uploadId,
        languageCode,
      );
      setTranscriptionId(res.transcriptionId);
      setOriginalTranscript('');
      setEditedTranscript('');
      setStatusMsg(`Transcription job ${res.transcriptionId} submitted (${languageCode}).`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to start transcription.');
    } finally {
      setBusy(false);
    }
  };

  const handleExtract = async () => {
    if (!selectedVenue || busy) return;
    setErrorMsg(null);
    setBusy(true);
    try {
      const transcriptEdited =
        Boolean(originalTranscript) && editedTranscript.trim() !== originalTranscript.trim();

      const payload =
        inputMode === 'manual'
          ? { text: manualText.trim(), domain }
          : transcriptEdited
            ? { text: editedTranscript.trim(), domain }
            : { transcriptionId: transcriptionId ?? undefined, domain };

      if (!payload.text && !payload.transcriptionId) {
        setErrorMsg('Provide manual text or wait for a completed transcription before extracting.');
        return;
      }

      const res = await janSignalApi.extractAnnouncement(selectedTenantId, selectedVenue.venueId, payload);
      setExtraction(res);
      const draft = res.extracted;
      if (draft.category && CATEGORIES.includes(draft.category as AnnouncementCategory)) {
        setCategory(draft.category as AnnouncementCategory);
      }
      if (draft.subjectType) setSubjectType(draft.subjectType);
      if (draft.subjectIdentifier) setSubjectIdentifier(draft.subjectIdentifier);
      if (draft.title) setTitle(draft.title);
      if (draft.message) setMessage(draft.message);
      if (draft.location) setLocation(draft.location);
      if (draft.scheduledTime) setScheduledTime(draft.scheduledTime);
      if (draft.requiredAction) setRequiredAction(draft.requiredAction);
      if (draft.priority && PRIORITIES.includes(draft.priority as AnnouncementPriority)) {
        setPriority(draft.priority as AnnouncementPriority);
      }
      setStatusMsg(
        transcriptEdited
          ? 'AI extraction completed from operator-corrected transcript. Original transcript preserved.'
          : 'AI extraction completed. Review and correct all fields before creating draft.',
      );
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Bedrock extraction failed.');
    } finally {
      setBusy(false);
    }
  };

  const buildDomainAttributes = (): Record<string, string> => {
    const attrs: Record<string, string> = {};
    if (originalTranscript) {
      attrs.originalTranscript = originalTranscript.slice(0, 500);
      attrs.transcriptEditedByOperator =
        editedTranscript.trim() !== originalTranscript.trim() ? 'true' : 'false';
    }
    if (extraction?.sourceType) {
      attrs.extractionSourceType = extraction.sourceType;
    }
    return attrs;
  };

  const handleCreateAndSubmit = async (submitImmediately: boolean) => {
    if (!selectedVenue || busy) return;
    setErrorMsg(null);
    setStatusMsg(null);

    if (!title.trim() || !message.trim()) {
      setErrorMsg('Title and announcement message are required.');
      return;
    }
    if (['PLATFORM_CHANGE', 'GATE_CHANGE', 'QUEUE_UPDATE'].includes(category) && !location.trim()) {
      setErrorMsg(`Location is required for category ${category}.`);
      return;
    }
    if (subjectType.trim().toUpperCase() !== 'GENERAL' && !subjectIdentifier.trim()) {
      setErrorMsg(`Subject identifier is required for ${subjectType}.`);
      return;
    }

    setBusy(true);
    try {
      const content = {
        title: title.trim(),
        message: message.trim(),
        location: location.trim() || null,
        scheduledTime: scheduledTime.trim() || null,
        requiredAction: requiredAction.trim() || null,
        priority,
        language: 'en',
        domainAttributes: buildDomainAttributes(),
      };

      const op = correctionAnnouncementId.trim()
        ? await janSignalApi.createCorrectionVersion(
            selectedTenantId,
            selectedVenue.venueId,
            correctionAnnouncementId.trim(),
            { category, content },
          )
        : await janSignalApi.createAnnouncement(selectedTenantId, selectedVenue.venueId, {
            category,
            subject: {
              subjectType: subjectType.trim().toUpperCase(),
              subjectIdentifier: subjectIdentifier.trim(),
              occurrenceKey: occurrenceKey.trim() || 'DEMO-001',
              displayLabel: `${subjectType} ${subjectIdentifier}`.trim(),
            },
            content,
          });

      if (submitImmediately) {
        await janSignalApi.submitForVerification(
          selectedTenantId,
          selectedVenue.venueId,
          op.announcementId,
          op.versionNumber,
          op.draftRevision,
        );
        setStatusMsg(
          `Submitted ${op.announcementId} v${op.versionNumber} for human verification. It is NOT published yet.`,
        );
        setTimeout(() => navigate('/operator/verification'), 1200);
      } else {
        setStatusMsg(`Saved draft ${op.announcementId} v${op.versionNumber}.`);
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to save announcement.');
    } finally {
      setBusy(false);
    }
  };

  const resetForm = () => {
    setSelectedAudioFile(null);
    setManualText('');
    setExtraction(null);
    setTitle('');
    setMessage('');
    setLocation('');
    setScheduledTime('');
    setRequiredAction('');
    setSubjectIdentifier('');
    setErrorMsg(null);
    setStatusMsg(null);
  };

  const transcriptionStatus = transcriptionQuery.data?.status;
  const transcriptModified =
    Boolean(originalTranscript) && editedTranscript.trim() !== originalTranscript.trim();

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Create Announcement</h1>
        <p className="text-sm text-slate-600 mt-1">
          Record microphone audio, upload an audio file, or enter text. AI assists extraction; Java validates rules; humans verify before publication.
        </p>
      </div>

      {errorMsg && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626] flex items-center gap-2">
          <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
          {errorMsg}
        </div>
      )}
      {statusMsg && (
        <div role="status" className="rounded-lg border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488] flex items-center gap-2">
          <CheckCircle2 className="h-4 w-4 shrink-0" aria-hidden="true" />
          {statusMsg}
        </div>
      )}

      <section className="bg-white rounded-xl border border-slate-200 p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap gap-2" role="tablist" aria-label="Announcement input method">
            {[
              { id: 'record' as const, label: 'Record Microphone', icon: Mic },
              { id: 'upload' as const, label: 'Upload Audio File', icon: Upload },
              { id: 'manual' as const, label: 'Manual Text', icon: FileText },
            ].map(({ id, label, icon: Icon }) => (
              <button
                key={id}
                type="button"
                role="tab"
                aria-selected={inputMode === id}
                onClick={() => setInputMode(id)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-4 py-2 text-xs font-semibold border transition-colors ${
                  inputMode === id
                    ? 'bg-[#0D9488] text-white border-[#0D9488]'
                    : 'bg-white text-slate-700 border-slate-300 hover:bg-slate-50'
                }`}
              >
                <Icon className="h-3.5 w-3.5" aria-hidden="true" />
                {label}
              </button>
            ))}
          </div>

          <select
            aria-label="Announcement domain"
            value={domain}
            onChange={(e) => {
              const next = e.target.value as DomainType;
              setDomain(next);
              setSubjectType(DOMAIN_DEFAULT_SUBJECT_TYPE[next]);
            }}
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
          >
            {DOMAINS.map((d) => (
              <option key={d} value={d}>{d}</option>
            ))}
          </select>
        </div>

        {inputMode === 'record' && (
          <MicrophoneRecorder
            onRecordingReady={(file) => setSelectedAudioFile(file)}
            onDiscard={() => setSelectedAudioFile(null)}
          />
        )}

        {inputMode === 'upload' && (
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragActive(true);
            }}
            onDragLeave={() => setDragActive(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragActive(false);
              const file = e.dataTransfer.files?.[0];
              if (file) setSelectedAudioFile(file);
            }}
            className={`rounded-xl border-2 border-dashed p-6 text-center space-y-2 transition-colors ${
              dragActive ? 'border-[#0D9488] bg-teal-50/50' : 'border-slate-300 bg-slate-50'
            }`}
          >
            <FileAudio className="h-7 w-7 mx-auto text-[#0D9488]" aria-hidden="true" />
            <p className="text-sm font-medium text-[#0F172A]">Drag and drop audio here, or select a file</p>
            <p className="text-xs text-slate-500">Supported: WAV, MP3, FLAC, M4A · Maximum size 10 MB</p>
            <input
              type="file"
              accept=".wav,.mp3,.flac,.m4a,audio/*"
              onChange={(e) => setSelectedAudioFile(e.target.files?.[0] ?? null)}
              className="text-xs"
            />
            {audioPreviewUrl && selectedFile && (
              <div className="pt-2 max-w-md mx-auto space-y-1">
                <p className="text-xs text-slate-600">
                  {selectedFile.name} ({Math.round(selectedFile.size / 1024)} KB)
                </p>
                <audio controls src={audioPreviewUrl} className="w-full h-9" />
              </div>
            )}
          </div>
        )}

        {(inputMode === 'record' || inputMode === 'upload') && (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-3">
              <label htmlFor="transcribe-lang" className="text-xs font-semibold text-slate-700">
                Transcription Language:
              </label>
              <select
                id="transcribe-lang"
                value={languageCode}
                onChange={(e) => setLanguageCode(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs"
              >
                <option value="en-IN">English (India) — en-IN</option>
                <option value="en-US">English (US) — en-US</option>
                <option value="hi-IN">Hindi (India) — hi-IN</option>
              </select>

              <button
                type="button"
                disabled={!selectedFile || busy}
                onClick={() => void handleUploadAudio()}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#0F172A] px-4 py-2 text-xs font-semibold text-white disabled:opacity-50"
              >
                <Upload className="h-3.5 w-3.5" aria-hidden="true" />
                Upload to Private S3
              </button>

              {uploadResult && (
                <button
                  type="button"
                  disabled={busy || transcriptionStatus === 'IN_PROGRESS' || transcriptionStatus === 'PENDING' || transcriptionStatus === 'SUBMITTED'}
                  onClick={() => void handleStartTranscription()}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white disabled:opacity-50"
                >
                  <FileAudio className="h-3.5 w-3.5" aria-hidden="true" />
                  {transcriptionStatus === 'FAILED' ? 'Retry Transcription' : 'Start Transcription'}
                </button>
              )}
            </div>

            {transcriptionId && (
              <div className="rounded-lg bg-slate-50 border border-slate-200 p-4 space-y-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold text-[#0F172A]">Transcription Status</span>
                  <StatusBadge label={transcriptionStatus ?? 'QUEUED'} tone={toneForStatus(transcriptionStatus ?? 'QUEUED')} />
                </div>

                {transcriptionStatus === 'COMPLETED' && (
                  <div className="space-y-2">
                    <div className="rounded-lg bg-white border border-slate-200 p-2.5 text-xs text-slate-600">
                      <span className="font-semibold text-[#0F172A]">Original Transcript (preserved):</span>{' '}
                      {originalTranscript}
                    </div>
                    <div>
                      <label htmlFor="edited-transcript" className="block text-xs font-semibold text-slate-700 mb-1">
                        Editable Transcript for Extraction {transcriptModified && <span className="text-[#D97706]">(Modified by operator)</span>}
                      </label>
                      <textarea
                        id="edited-transcript"
                        rows={3}
                        value={editedTranscript}
                        onChange={(e) => setEditedTranscript(e.target.value)}
                        className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                      />
                    </div>
                  </div>
                )}

                {transcriptionStatus === 'FAILED' && (
                  <p className="text-xs text-[#DC2626]">
                    {transcriptionQuery.data?.failureReason ?? 'Transcription failed. You may retry or switch to manual text.'}
                  </p>
                )}
              </div>
            )}
          </div>
        )}

        {inputMode === 'manual' && (
          <div>
            <label htmlFor="manual-text" className="block text-xs font-semibold text-slate-700 mb-1">
              Announcement Text
            </label>
            <textarea
              id="manual-text"
              rows={3}
              value={manualText}
              onChange={(e) => setManualText(e.target.value)}
              placeholder="Attention passengers. Train number 12855 will now arrive at Platform 4 instead of Platform 2."
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        )}

        <button
          type="button"
          disabled={busy}
          onClick={() => void handleExtract()}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
        >
          <Sparkles className="h-4 w-4" aria-hidden="true" />
          Extract Structured Fields (Bedrock Nova Lite)
        </button>

        {extraction && (extraction.validationErrors.length > 0 || extraction.validationWarnings.length > 0) && (
          <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-xs space-y-1">
            {extraction.validationErrors.map((e) => (
              <p key={e} className="text-[#DC2626] font-semibold">Error: {e}</p>
            ))}
            {extraction.validationWarnings.map((w) => (
              <p key={w} className="text-[#D97706]">Note: {w}</p>
            ))}
          </div>
        )}
      </section>

      <div className="grid gap-6 lg:grid-cols-3">
        <section className="lg:col-span-2 bg-white rounded-xl border border-slate-200 p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="font-bold text-base text-[#0F172A]">Operator Review &amp; Structured Editor</h2>
            <StatusBadge label="UNVERIFIED DRAFT" tone="warning" />
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label htmlFor="subject-type" className="block text-xs font-semibold text-slate-700 mb-1">Subject Type</label>
              <input id="subject-type" value={subjectType} onChange={(e) => setSubjectType(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label htmlFor="subject-id" className="block text-xs font-semibold text-slate-700 mb-1">Subject Identifier</label>
              <input id="subject-id" value={subjectIdentifier} onChange={(e) => setSubjectIdentifier(e.target.value)} placeholder="12855" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label htmlFor="category" className="block text-xs font-semibold text-slate-700 mb-1">Category</label>
              <select id="category" value={category} onChange={(e) => setCategory(e.target.value as AnnouncementCategory)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
                {CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
            <div>
              <label htmlFor="priority" className="block text-xs font-semibold text-slate-700 mb-1">Priority</label>
              <select id="priority" value={priority} onChange={(e) => setPriority(e.target.value as AnnouncementPriority)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
                {PRIORITIES.map((p) => <option key={p} value={p}>{p}</option>)}
              </select>
            </div>
            <div>
              <label htmlFor="location" className="block text-xs font-semibold text-slate-700 mb-1">Location</label>
              <input id="location" value={location} onChange={(e) => setLocation(e.target.value)} placeholder="Platform 2" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label htmlFor="scheduled-time" className="block text-xs font-semibold text-slate-700 mb-1">Scheduled Time</label>
              <input id="scheduled-time" value={scheduledTime} onChange={(e) => setScheduledTime(e.target.value)} placeholder="Leave blank if unstated" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label htmlFor="occurrence-key" className="block text-xs font-semibold text-slate-700 mb-1">Occurrence Key</label>
              <input id="occurrence-key" value={occurrenceKey} onChange={(e) => setOccurrenceKey(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <div>
              <label htmlFor="correction-id" className="block text-xs font-semibold text-slate-700 mb-1">Existing Announcement ID (if Correction)</label>
              <input id="correction-id" value={correctionAnnouncementId} onChange={(e) => setCorrectionAnnouncementId(e.target.value)} placeholder="Optional for new version" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm font-mono" />
            </div>
          </div>

          <div>
            <label htmlFor="title" className="block text-xs font-semibold text-slate-700 mb-1">Title</label>
            <input id="title" value={title} onChange={(e) => setTitle(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label htmlFor="message" className="block text-xs font-semibold text-slate-700 mb-1">Announcement Message</label>
            <textarea id="message" rows={3} value={message} onChange={(e) => setMessage(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label htmlFor="required-action" className="block text-xs font-semibold text-slate-700 mb-1">Required Action (optional)</label>
            <input id="required-action" value={requiredAction} onChange={(e) => setRequiredAction(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>

          <div className="flex flex-wrap gap-3 pt-2">
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleCreateAndSubmit(false)}
              className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-[#0F172A] disabled:opacity-50"
            >
              Save Draft
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleCreateAndSubmit(true)}
              className="rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
            >
              Submit for Verification
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={resetForm}
              className="rounded-lg border border-red-200 px-4 py-2 text-sm font-semibold text-[#DC2626] disabled:opacity-50"
            >
              Cancel / Reset
            </button>
          </div>
        </section>

        <aside className="bg-white rounded-xl border border-slate-200 p-5 space-y-3 h-fit">
          <h2 className="font-bold text-sm text-[#0F172A]">Public Card Preview</h2>
          <p className="text-xs text-slate-500">Preview only — not visible publicly until verified and published.</p>
          <article className="rounded-xl border border-slate-200 bg-[#F8FAFC] p-4 space-y-2">
            <div className="flex flex-wrap gap-1.5">
              <StatusBadge label={priority} tone={toneForStatus(priority)} />
              <StatusBadge label={category} tone="teal" />
            </div>
            <h3 className="font-bold text-base text-[#0F172A]">{title || 'Announcement title preview'}</h3>
            <p className="text-xs text-slate-700 leading-relaxed">{message || 'Enter or extract announcement message to preview.'}</p>
            {location && (
              <p className="inline-flex items-center gap-1 text-xs font-semibold text-[#0F172A]">
                <MapPin className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
                {location}
              </p>
            )}
            {requiredAction && (
              <p className="text-xs text-slate-600">Action: <strong>{requiredAction}</strong></p>
            )}
          </article>
        </aside>
      </div>
    </div>
  );
}
