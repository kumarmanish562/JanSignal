package com.nobitech.jansignal.speech.provider;

import com.nobitech.jansignal.speech.domain.VoiceCapability;

public interface SpeechSynthesisProvider {

    boolean isAvailable();

    byte[] synthesizeMp3(String plainText, VoiceCapability voice);
}
