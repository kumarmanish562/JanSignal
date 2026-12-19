import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { AlertTriangle, CheckCircle2, FileAudio, Sparkles, Upload } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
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

export function CreateAnnouncementPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const navigate = useNavigate();

  const [domain, setDomain] = useState<DomainType>('RAILWAY');
  const [inputMode, setInputMode] = useState<'audio' | 'manual'>('audio');
  const [languageCode, setLanguageCode] = useState('en-IN');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [uploadResult, setUploadResult] = useState<AudioUploadResponse | null>(null);
  const [transcriptionId, setTranscriptionId] = useState<string | null>(null);
  const [manualText, setManualText] = useState('');
  const [extraction, setExtraction] = useState<ExtractionResponse | null>(null);

  // Editable draft fields (operator review & correction)
  const [correctionAnnouncementId, setCorrectionAnnouncementId] = useState('');
  const [category, setCategory] = useState<AnnouncementCategory>('GENERAL');
  const [subjectType, setSubjectType] = useState('TRAIN');
  const [subjectIdentifier, setSubjectIdentifier] = useState('12855');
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

  useEffect(() => {
    if (selectedVenue?.domainType && DOMAINS.includes(selectedVenue.domainType as DomainType)) {
      setDomain(selectedVenue.domainType as DomainType);
    }
  }, [selectedVenue]);

  // Controlled polling for transcription status
  const transcriptionQuery = useQuery({
    queryKey: ['transcription', selectedTenantId, selectedVenue?.venueId, transcriptionId],
    queryFn: () => janSignalApi.getTranscription(selectedTenantId, selectedVenue!.venueId, transcriptionId!),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId && transcriptionId),
    refetchInterval: (query) => {
      const st = query.state.data?.status;
      return st === 'COMPLETED' || st === 'FAILED' ? false : 3500;
    },
  });

  const handleUploadAudio = async () => {
    if (!selectedVenue || !selectedFile) return;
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
      setStatusMsg(`Audio uploaded (${res.audioFormat}, ${Math.round(res.fileSizeBytes / 1024)} KB).`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Audio upload failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleStartTranscription = async () => {
    if (!selectedVenue || !uploadResult) return;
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
      setStatusMsg(`Transcription job ${res.transcriptionId} submitted.`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to start transcription.');
    } finally {
      setBusy(false);
    }
  };

  const handleExtract = async () => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setBusy(true);
    try {
      const payload =
        inputMode === 'audio' && transcriptionQuery.data?.status === 'COMPLETED'
          ? { transcriptionId: transcriptionQuery.data.transcriptionId, domain }
          : { text: manualText.trim(), domain };
      const res = await janSignalApi.extractAnnouncement(selectedTenantId, selectedVenue.venueId, payload);
      setExtraction(res);
      const ex = res.extracted;
      if (ex.category && CATEGORIES.includes(ex.category as AnnouncementCategory)) {
        setCategory(ex.category as AnnouncementCategory);
      }
      if (ex.subjectType) setSubjectType(ex.subjectType);
      if (ex.subjectIdentifier) setSubjectIdentifier(ex.subjectIdentifier);
      if (ex.title) setTitle(ex.title);
      if (ex.message) setMessage(ex.message);
      if (ex.location) setLocation(ex.location);
      if (ex.scheduledTime) setScheduledTime(ex.scheduledTime);
      if (ex.requiredAction) setRequiredAction(ex.requiredAction);
      if (ex.priority && PRIORITIES.includes(ex.priority as AnnouncementPriority)) {
        setPriority(ex.priority as AnnouncementPriority);
      }
      setStatusMsg('Extraction complete. Review and correct fields before creating draft.');
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Bedrock extraction failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleCreateAndSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedVenue) return;
    setErrorMsg(null);
    setBusy(true);
    try {
      const contentPayload = {
        title: title.trim(),
        message: message.trim(),
        location: location.trim() || null,
        scheduledTime: scheduledTime.trim() || null,
        requiredAction: requiredAction.trim() || null,
        priority,
        language: 'en',
        domainAttributes: {},
      };

      const op = correctionAnnouncementId.trim()
        ? await janSignalApi.createCorrectionVersion(
            selectedTenantId,
            selectedVenue.venueId,
            correctionAnnouncementId.trim(),
            { category, content: contentPayload },
          )
        : await janSignalApi.createAnnouncement(selectedTenantId, selectedVenue.venueId, {
            category,
            subject: {
              subjectType: subjectType.trim(),
              subjectIdentifier: subjectIdentifier.trim(),
              occurrenceKey: occurrenceKey.trim(),
              displayLabel: `${subjectType.trim()} ${subjectIdentifier.trim()}`,
            },
            content: contentPayload,
          });

      await janSignalApi.submitForVerification(
        selectedTenantId,
        selectedVenue.venueId,
        op.announcementId,
        op.versionNumber,
        op.draftRevision,
      );

      setStatusMsg(`Announcement ${op.announcementId} v${op.versionNumber} submitted for verification!`);
      setTimeout(() => navigate('/operator/verification'), 900);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to create or submit announcement.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Create Announcement</h1>
        <p className="text-sm text-slate-600 mt-1">
          Guided workflow: Audio/Text → Transcribe → Bedrock Nova Lite Extraction → Human Review → Draft & Submit.
        </p>
      </div>

      {errorMsg && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-[#DC2626] flex items-center gap-2">
          <AlertTriangle className="h-4 w-4 flex-shrink-0" aria-hidden="true" />
          <span>{errorMsg}</span>
        </div>
      )}
      {statusMsg && (
        <div role="status" className="rounded-xl border border-teal-200 bg-teal-50 p-4 text-sm text-[#0D9488] flex items-center gap-2">
          <CheckCircle2 className="h-4 w-4 flex-shrink-0" aria-hidden="true" />
          <span>{statusMsg}</span>
        </div>
      )}

      {/* Step 1: Source Selection */}
      <section className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <h2 className="font-semibold text-base">1. Source Input (Audio or Manual Text)</h2>
          <div className="flex items-center gap-2">
            <label htmlFor="domain-select" className="text-xs font-semibold text-slate-500">Domain</label>
            <select
              id="domain-select"
              value={domain}
              onChange={(e) => setDomain(e.target.value as DomainType)}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
            >
              {DOMAINS.map((d) => <option key={d} value={d}>{d}</option>)}
            </select>
          </div>
        </div>

        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setInputMode('audio')}
            className={`px-4 py-2 rounded-lg text-sm font-semibold ${
              inputMode === 'audio' ? 'bg-[#0F172A] text-white' : 'bg-slate-100 text-slate-700'
            }`}
          >
            Audio Upload & Transcribe
          </button>
          <button
            type="button"
            onClick={() => setInputMode('manual')}
            className={`px-4 py-2 rounded-lg text-sm font-semibold ${
              inputMode === 'manual' ? 'bg-[#0F172A] text-white' : 'bg-slate-100 text-slate-700'
            }`}
          >
            Manual Text Entry
          </button>
        </div>

        {inputMode === 'audio' ? (
          <div className="space-y-4 pt-2">
            <div className="flex flex-wrap items-center gap-3">
              <input
                type="file"
                accept=".wav,.mp3,.flac,.m4a,audio/wav,audio/mpeg,audio/flac,audio/mp4"
                onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
                aria-label="Select audio file"
                className="text-sm"
              />
              <button
                type="button"
                disabled={!selectedFile || busy}
                onClick={() => void handleUploadAudio()}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
              >
                <Upload className="h-4 w-4" aria-hidden="true" />
                Upload Audio (Max 10 MB)
              </button>
            </div>

            {uploadResult && (
              <div className="rounded-lg bg-slate-50 border border-slate-200 p-3 flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2 text-sm">
                  <FileAudio className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
                  <span>Upload ID: <code>{uploadResult.uploadId}</code> ({uploadResult.audioFormat})</span>
                </div>
                <div className="flex items-center gap-2">
                  <select
                    aria-label="Transcription language"
                    value={languageCode}
                    onChange={(e) => setLanguageCode(e.target.value)}
                    className="rounded-lg border border-slate-300 px-2.5 py-1.5 text-sm bg-white"
                  >
                    <option value="en-IN">English (India) en-IN</option>
                    <option value="en-US">English (US) en-US</option>
                    <option value="hi-IN">Hindi (India) hi-IN</option>
                  </select>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => void handleStartTranscription()}
                    className="rounded-lg bg-[#0F172A] px-3.5 py-1.5 text-sm font-semibold text-white disabled:opacity-50"
                  >
                    Start Transcription
                  </button>
                </div>
              </div>
            )}

            {transcriptionQuery.data && (
              <div className="rounded-lg border border-slate-200 p-3 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold uppercase text-slate-500">Transcription Status</span>
                  <StatusBadge
                    label={transcriptionQuery.data.status}
                    tone={toneForStatus(transcriptionQuery.data.status)}
                  />
                </div>
                {transcriptionQuery.data.transcript && (
                  <p className="text-sm bg-slate-50 p-2.5 rounded border border-slate-200">
                    {transcriptionQuery.data.transcript}
                  </p>
                )}
                {transcriptionQuery.data.failureReason && (
                  <p className="text-xs text-[#DC2626]">{transcriptionQuery.data.failureReason}</p>
                )}
              </div>
            )}
          </div>
        ) : (
          <div className="space-y-2 pt-2">
            <label htmlFor="manual-text" className="block text-xs font-semibold text-slate-600">
              Announcement Text
            </label>
            <textarea
              id="manual-text"
              rows={3}
              value={manualText}
              onChange={(e) => setManualText(e.target.value)}
              placeholder="e.g. Attention passengers. Train number 12855 will arrive at platform number 2."
              className="w-full rounded-lg border border-slate-300 p-3 text-sm"
            />
          </div>
        )}

        <button
          type="button"
          disabled={
            busy ||
            (inputMode === 'audio' && transcriptionQuery.data?.status !== 'COMPLETED') ||
            (inputMode === 'manual' && !manualText.trim())
          }
          onClick={() => void handleExtract()}
          className="inline-flex items-center gap-2 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
        >
          <Sparkles className="h-4 w-4" aria-hidden="true" />
          Extract Structured Fields (Bedrock Nova Lite)
        </button>
      </section>

      {/* Step 2: Review & Draft Form */}
      <form onSubmit={(e) => void handleCreateAndSubmit(e)} className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-semibold text-base">2. Operator Review, Correction & Submission</h2>
          <StatusBadge label="Human Review Required" tone="warning" />
        </div>

        {extraction && (extraction.validationErrors.length > 0 || extraction.validationWarnings.length > 0) && (
          <div className="rounded-lg bg-amber-50 border border-amber-200 p-3 text-xs space-y-1">
            {extraction.validationErrors.map((err, i) => (
              <div key={i} className="text-[#DC2626] font-semibold">Error: {err}</div>
            ))}
            {extraction.validationWarnings.map((w, i) => (
              <div key={i} className="text-[#D97706]">Warning: {w}</div>
            ))}
          </div>
        )}

        <div className="grid sm:grid-cols-3 gap-4">
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Category</label>
            <select value={category} onChange={(e) => setCategory(e.target.value as AnnouncementCategory)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
              {CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Priority</label>
            <select value={priority} onChange={(e) => setPriority(e.target.value as AnnouncementPriority)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
              {PRIORITIES.map((p) => <option key={p} value={p}>{p}</option>)}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Existing Announcement ID (if Correction)</label>
            <input type="text" value={correctionAnnouncementId} onChange={(e) => setCorrectionAnnouncementId(e.target.value)} placeholder="Leave blank for new" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
        </div>

        <div className="grid sm:grid-cols-3 gap-4">
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Subject Type</label>
            <input type="text" required value={subjectType} onChange={(e) => setSubjectType(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Subject Identifier</label>
            <input type="text" required value={subjectIdentifier} onChange={(e) => setSubjectIdentifier(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Occurrence Key</label>
            <input type="text" required value={occurrenceKey} onChange={(e) => setOccurrenceKey(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
        </div>

        <div className="grid sm:grid-cols-2 gap-4">
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Title</label>
            <input type="text" required value={title} onChange={(e) => setTitle(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Location (e.g. Platform 2)</label>
            <input type="text" value={location} onChange={(e) => setLocation(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
        </div>

        <div>
          <label className="block text-xs font-semibold text-slate-600 mb-1">Message</label>
          <textarea required rows={3} value={message} onChange={(e) => setMessage(e.target.value)} className="w-full rounded-lg border border-slate-300 p-3 text-sm" />
        </div>

        <div className="grid sm:grid-cols-2 gap-4">
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Required Action (Optional)</label>
            <input type="text" value={requiredAction} onChange={(e) => setRequiredAction(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-600 mb-1">Scheduled Time (Optional)</label>
            <input type="text" value={scheduledTime} onChange={(e) => setScheduledTime(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          </div>
        </div>

        <button
          type="submit"
          disabled={busy || !selectedVenue}
          className="rounded-lg bg-[#0F172A] px-5 py-2.5 text-sm font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
        >
          Create Draft & Submit for Verification
        </button>
      </form>
    </div>
  );
}
