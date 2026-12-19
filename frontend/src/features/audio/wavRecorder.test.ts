import { describe, expect, it } from 'vitest';
import {
  detectBrowserAudioCapabilities,
  encodePcm16Wav,
  formatDuration,
  hasValidWavSignature,
} from './wavRecorder';

function readBlobBytes(blob: Blob): Promise<Uint8Array> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(new Uint8Array(reader.result as ArrayBuffer));
    reader.onerror = () => reject(reader.error);
    reader.readAsArrayBuffer(blob);
  });
}

describe('wavRecorder', () => {
  it('encodes genuine 16-bit PCM RIFF/WAVE bytes matching backend signature check', async () => {
    const sample = new Float32Array([0, 0.5, -0.5, 1.0, -1.0]);
    const blob = encodePcm16Wav([sample], 16000);

    expect(blob.type).toBe('audio/wav');
    expect(blob.size).toBe(44 + sample.length * 2);

    const bytes = await readBlobBytes(blob);
    expect(hasValidWavSignature(bytes)).toBe(true);
    expect(hasValidWavSignature(new Uint8Array([0x1a, 0x45, 0xdf, 0xa3]))).toBe(false);
  });

  it('formats elapsed recording duration and detects browser capabilities', () => {
    expect(formatDuration(0)).toBe('00:00');
    expect(formatDuration(65)).toBe('01:05');
    expect(formatDuration(120)).toBe('02:00');

    const caps = detectBrowserAudioCapabilities();
    expect(typeof caps.canCaptureMic).toBe('boolean');
    expect(typeof caps.isSecureContext).toBe('boolean');
    expect(Array.isArray(caps.mediaRecorderTypes)).toBe(true);
  });
});
