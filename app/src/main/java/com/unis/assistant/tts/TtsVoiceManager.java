package com.unis.assistant.tts;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Locale;

public final class TtsVoiceManager {
    public interface Callback { void onReady(Voice voice); void onMissingVoiceData(); void onError(String message); }
    private final Context context; private final TextToSpeech tts;
    public TtsVoiceManager(Context context, TextToSpeech tts) { this.context = context; this.tts = tts; }
    private void logAvailableVoices(Locale locale, TtsVoiceModel.Gender preferred) {
        if (tts == null || tts.getVoices() == null) {
            android.util.Log.i("UNIS-TtsVoiceManager", "No TTS voices available for locale=" + locale + " preferred=" + preferred);
            return;
        }

        for (Voice voice : tts.getVoices()) {
            if (voice == null) continue;
            if (TtsVoiceModel.localeMatchRank(locale.toLanguageTag(),
                voice.getLocale() == null ? null : voice.getLocale().toLanguageTag()) < 0) continue;
            String loc = voice.getLocale() == null ? "null" : voice.getLocale().toLanguageTag();
            String name = voice.getName() == null ? "unknown" : voice.getName();
            String features = voice.getFeatures() == null ? "[]" : voice.getFeatures().toString();
            boolean installed = TtsVoiceModel.isVoiceInstalled(voice.getFeatures())
                && !voice.isNetworkConnectionRequired();
            android.util.Log.i("UNIS-TtsVoiceManager", "Voice candidate locale=" + loc
            + " name=" + name + " installed=" + installed + " features=" + features);
        }
    }
    public TtsVoiceModel.Status checkVoiceAvailability(Locale locale, TtsVoiceModel.Gender preferred) {
        if (tts == null || tts.getVoices() == null) {
            return TtsVoiceModel.Status.missing("No TTS voices are installed");
        }
        logAvailableVoices(locale, preferred);

        Voice selectedVoice = null;
        int selectedLocaleRank = Integer.MAX_VALUE;
        int selectedVariantRank = Integer.MAX_VALUE;
        int selectedQuality = Integer.MIN_VALUE;
        int selectedLatency = Integer.MAX_VALUE;
        String selectedName = "";
        Voice defaultVoice = null;
        int defaultLocaleRank = Integer.MAX_VALUE;
        int defaultQuality = Integer.MIN_VALUE;
        int defaultLatency = Integer.MAX_VALUE;
        String defaultName = "";
        boolean hasInstalledLanguageVoice = false;

        for (Voice voice : tts.getVoices()) {
            if (voice == null || voice.getLocale() == null || voice.isNetworkConnectionRequired()) continue;
            if (!TtsVoiceModel.isVoiceInstalled(voice.getFeatures())) continue;
            int localeRank = TtsVoiceModel.localeMatchRank(locale.toLanguageTag(), voice.getLocale().toLanguageTag());
            if (localeRank < 0) continue;
            hasInstalledLanguageVoice = true;
            boolean exactGender = TtsVoiceModel.isExactGenderMatch(voice, preferred);
            if (preferred != TtsVoiceModel.Gender.DEFAULT && !exactGender) {
                if (TtsVoiceModel.isDefaultLanguageVoice(voice.getName(), voice.getFeatures())) {
                    int quality = voice.getQuality();
                    int latency = voice.getLatency();
                    String name = voice.getName() == null ? "" : voice.getName();
                    if (isBetterCandidate(localeRank, 0, quality, latency, name,
                            defaultVoice, defaultLocaleRank, 0, defaultQuality, defaultLatency, defaultName)) {
                        defaultVoice = voice;
                        defaultLocaleRank = localeRank;
                        defaultQuality = quality;
                        defaultLatency = latency;
                        defaultName = name;
                    }
                }
                continue;
            }
            int variantRank = TtsVoiceModel.preferredVoiceVariantRank(
                    locale.toLanguageTag(), voice.getName(), preferred);
            int quality = voice.getQuality();
            int latency = voice.getLatency();
            String name = voice.getName() == null ? "" : voice.getName();
            if (isBetterCandidate(localeRank, variantRank, quality, latency, name,
                    selectedVoice, selectedLocaleRank, selectedVariantRank,
                    selectedQuality, selectedLatency, selectedName)) {
                selectedVoice = voice;
                selectedLocaleRank = localeRank;
                selectedVariantRank = variantRank;
                selectedQuality = quality;
                selectedLatency = latency;
                selectedName = name;
            }
        }

        if (selectedVoice != null) return TtsVoiceModel.Status.installed(selectedVoice);
        if (defaultVoice != null) return TtsVoiceModel.Status.neutral(defaultVoice);
        if (hasInstalledLanguageVoice && preferred != TtsVoiceModel.Gender.DEFAULT) {
            return TtsVoiceModel.Status.profileUnavailable("No installed " + preferred.name().toLowerCase(Locale.ROOT)
                + " voice is available for " + locale.toLanguageTag());
        }
        return TtsVoiceModel.Status.missing("No matching voice data is installed for the selected language");
    }

    private static boolean isBetterCandidate(int localeRank, int variantRank, int quality,
            int latency, String name, Voice current, int currentLocaleRank,
            int currentVariantRank, int currentQuality, int currentLatency, String currentName) {
        if (current == null) return true;
        if (localeRank != currentLocaleRank) return localeRank < currentLocaleRank;
        if (variantRank != currentVariantRank) return variantRank < currentVariantRank;
        if (quality != currentQuality) return quality > currentQuality;
        if (latency != currentLatency) return latency < currentLatency;
        return name.compareToIgnoreCase(currentName) < 0;
    }

    public boolean applyVoice(Voice voice, TtsVoiceModel.Gender preferred, Callback callback) {
        try {
            tts.setVoice(voice);
            Voice activeVoice = tts.getVoice();
            if (activeVoice != null && !voice.getName().equals(activeVoice.getName())) {
                String message = "TTS engine did not activate requested voice " + voice.getName()
                        + "; active voice is " + activeVoice.getName();
                android.util.Log.w("UNIS-TtsVoiceManager", message);
                if (callback != null) callback.onError(message);
                return false;
            }
            float pitch = TtsVoiceModel.pitchForGender(preferred);
            tts.setPitch(pitch);
            tts.setSpeechRate(0.98f);
            android.util.Log.i("UNIS-TtsVoiceManager", "Applied profile=" + preferred
                + " pitch=" + pitch + " rate=0.98 requested=" + voice.getName()
                + " active=" + (activeVoice == null ? "unreported" : activeVoice.getName()));
            if (callback != null) callback.onReady(activeVoice == null ? voice : activeVoice);
            return true;
        } catch (Exception e) {
            if (callback != null) callback.onError(e.getMessage());
            return false;
        }
    }
}
