import { useCallback, useEffect, useRef, useState } from 'react';
import { Mic, RotateCcw, Square, Volume2 } from 'lucide-react';
import {
  detectBrowserAudioCapabilities,
  encodePcm16Wav,
  formatDuration,
} from '../features/audio/wavRecorder';

const MAX_RECORDING_SECONDS = 120;
const MAX_FILE_BYTES = 10 * 1024 * 1024;

interface MicrophoneRecorderProps {
  onRecordingReady: (file: File, durationSeconds: number) => void;
  onDiscard: () => void;
}

export function MicrophoneRecorder({ onRecordingReady, onDiscard }: MicrophoneRecorderProps) {
  const [isRecording, setIsRecording] = useState(false);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const [audioLevel, setAudioLevel] = useState(0);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [recordedSizeBytes, setRecordedSizeBytes] = useState<number>(0);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const streamRef = useRef<MediaStream | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const processorRef = useRef<ScriptProcessorNode | null>(null);
  const sourceRef = useRef<MediaStreamAudioSourceNode | null>(null);
  const chunksRef = useRef<Float32Array[]>([]);
  const timerRef = useRef<number | null>(null);
  const sampleRateRef = useRef<number>(16000);
  const elapsedRef = useRef<number>(0);
  const previewUrlRef = useRef<string | null>(null);

  const releaseCaptureResources = useCallback(() => {
    if (timerRef.current !== null) {
      window.clearInterval(timerRef.current);
      timerRef.current = null;
    }
    if (processorRef.current) {
      processorRef.current.onaudioprocess = null;
      processorRef.current.disconnect();
      processorRef.current = null;
    }
    if (sourceRef.current) {
      sourceRef.current.disconnect();
      sourceRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    if (audioCtxRef.current) {
      void audioCtxRef.current.close().catch(() => {});
      audioCtxRef.current = null;
    }
    setAudioLevel(0);
  }, []);

  const stopRecording = useCallback(() => {
    const chunks = chunksRef.current;
    const sampleRate = sampleRateRef.current;
    const duration = elapsedRef.current;
    releaseCaptureResources();
    setIsRecording(false);

    if (chunks.length === 0) {
      setErrorMsg('No audio captured. Please try recording again.');
      return;
    }

    const wavBlob = encodePcm16Wav(chunks, sampleRate);
    chunksRef.current = [];

    if (wavBlob.size === 0 || wavBlob.size > MAX_FILE_BYTES) {
      setErrorMsg(`Recorded WAV (${Math.round(wavBlob.size / 1024)} KB) exceeds the 10 MB upload limit.`);
      return;
    }

    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
    }
    const url = URL.createObjectURL(wavBlob);
    previewUrlRef.current = url;
    setPreviewUrl(url);
    setRecordedSizeBytes(wavBlob.size);

    const file = new File([wavBlob], `recording-${Date.now()}.wav`, { type: 'audio/wav' });
    onRecordingReady(file, duration);
  }, [onRecordingReady, releaseCaptureResources]);

  const startRecording = async () => {
    setErrorMsg(null);
    const caps = detectBrowserAudioCapabilities();
    if (!caps.isSecureContext) {
      setErrorMsg('Microphone capture requires HTTPS or localhost.');
      return;
    }
    if (!caps.canCaptureMic) {
      setErrorMsg('This browser does not support microphone capture. Use audio file upload or manual text.');
      return;
    }

    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      const audioCtx = new AudioCtx();
      const source = audioCtx.createMediaStreamSource(stream);
      const processor = audioCtx.createScriptProcessor(4096, 1, 1);

      sampleRateRef.current = audioCtx.sampleRate;
      chunksRef.current = [];
      elapsedRef.current = 0;
      setElapsedSeconds(0);

      processor.onaudioprocess = (event) => {
        const input = event.inputBuffer.getChannelData(0);
        const copy = new Float32Array(input.length);
        copy.set(input);
        chunksRef.current.push(copy);

        let sumSq = 0;
        for (let i = 0; i < input.length; i++) {
          sumSq += input[i] * input[i];
        }
        const rms = Math.sqrt(sumSq / input.length);
        setAudioLevel(Math.min(100, Math.round(rms * 350)));
      };

      source.connect(processor);
      processor.connect(audioCtx.destination);

      streamRef.current = stream;
      audioCtxRef.current = audioCtx;
      sourceRef.current = source;
      processorRef.current = processor;
      setIsRecording(true);

      timerRef.current = window.setInterval(() => {
        elapsedRef.current += 1;
        setElapsedSeconds(elapsedRef.current);
        if (elapsedRef.current >= MAX_RECORDING_SECONDS) {
          stopRecording();
        }
      }, 1000);
    } catch (err) {
      releaseCaptureResources();
      const name = err instanceof Error ? err.name : '';
      if (name === 'NotAllowedError') {
        setErrorMsg('Microphone permission was denied. Allow microphone access in your browser settings and try again.');
      } else if (name === 'NotFoundError') {
        setErrorMsg('No microphone device was detected. Connect a microphone or upload an audio file.');
      } else {
        setErrorMsg('Unable to start microphone recording. Check browser permissions or upload an audio file.');
      }
    }
  };

  const handleDiscard = () => {
    releaseCaptureResources();
    chunksRef.current = [];
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
    setPreviewUrl(null);
    setRecordedSizeBytes(0);
    setElapsedSeconds(0);
    setErrorMsg(null);
    onDiscard();
  };

  useEffect(() => {
    return () => {
      releaseCaptureResources();
      if (previewUrlRef.current) {
        URL.revokeObjectURL(previewUrlRef.current);
      }
    };
  }, [releaseCaptureResources]);

  return (
    <div className="space-y-3 rounded-xl border border-slate-200 bg-slate-50 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <p className="text-sm font-semibold text-[#0F172A]">Browser Microphone Recorder (16-bit PCM WAV)</p>
          <p className="text-xs text-slate-500">
            Produces genuine RIFF/WAVE audio compatible with S3 upload validation and Amazon Transcribe (max {MAX_RECORDING_SECONDS}s, 10 MB).
          </p>
        </div>
        <span className="font-mono text-sm font-semibold text-[#0F172A]" aria-label="Recording timer">
          {formatDuration(elapsedSeconds)} / {formatDuration(MAX_RECORDING_SECONDS)}
        </span>
      </div>

      {errorMsg && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-[#DC2626]">
          {errorMsg}
        </div>
      )}

      {isRecording && (
        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs text-[#DC2626] font-semibold">
            <span className="h-2.5 w-2.5 rounded-full bg-[#DC2626] animate-pulse" aria-hidden="true" />
            Recording live…
          </div>
          <div className="h-2 w-full rounded-full bg-slate-200 overflow-hidden" aria-label="Audio input level">
            <div
              className="h-full bg-[#0D9488] transition-all duration-75"
              style={{ width: `${audioLevel}%` }}
            />
          </div>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2">
        {!isRecording ? (
          <button
            type="button"
            onClick={() => void startRecording()}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white"
          >
            <Mic className="h-3.5 w-3.5" aria-hidden="true" />
            {previewUrl ? 'Record Again' : 'Start Recording'}
          </button>
        ) : (
          <button
            type="button"
            onClick={stopRecording}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#DC2626] px-4 py-2 text-xs font-semibold text-white"
          >
            <Square className="h-3.5 w-3.5" aria-hidden="true" />
            Stop Recording
          </button>
        )}

        {previewUrl && !isRecording && (
          <button
            type="button"
            onClick={handleDiscard}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-700"
          >
            <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
            Discard
          </button>
        )}
      </div>

      {previewUrl && !isRecording && (
        <div className="space-y-1 pt-1">
          <p className="inline-flex items-center gap-1 text-xs font-medium text-slate-600">
            <Volume2 className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
            Recorded WAV preview ({Math.round(recordedSizeBytes / 1024)} KB)
          </p>
          <audio controls src={previewUrl} className="w-full h-9" />
        </div>
      )}
    </div>
  );
}
