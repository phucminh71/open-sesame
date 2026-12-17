package dev.opensesame;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import dev.opensesame.audio.Resampler48To16;

import java.util.Set;
import java.util.UUID;

final class Speaker {

    final UUID uuid;
    volatile Set<String> nearKeywords = Set.of();

    private final Resampler48To16 resampler = new Resampler48To16();
    private OpusDecoder decoder;
    private Utterance utterance;
    private int hangover;
    private boolean denied;
    private long lastPacketMillis;
    private boolean closed;

    Speaker(UUID uuid) {
        this.uuid = uuid;
    }

    synchronized short[] decode(VoicechatApi api, byte[] opus) {
        if (closed)
            return null;
        if (decoder == null)
            decoder = api.createDecoder();
        lastPacketMillis = System.currentTimeMillis();
        return decoder.decode(opus);
    }

    synchronized void feed(short[] pcm48, double db, VoiceManager manager) {
        if (closed)
            return;
        if (db >= -60.0)
            hangover = 40;
        else if (hangover > 0)
            hangover--;
        if (hangover == 0) {
            endUtterance();
            return;
        }
        SpeechEngine engine = manager.engine();
        if (engine == null)
            return;
        if (utterance == null) {
            Set<String> keywords = nearKeywords;
            if (keywords.isEmpty() || denied)
                return;
            utterance = engine.tryStart(PhraseMatcher.grammarJson(keywords),
                    (json, peakDb) -> manager.onRecognized(uuid, json, peakDb));
            if (utterance == null) {
                denied = true;
                manager.debug("All recognizers busy, skipping {}", uuid);
                return;
            }
            resampler.reset();
            manager.debug("Recognition started for {}", uuid);
        }
        utterance.accept(resampler.process(pcm48), db);
    }

    synchronized void endUtterance() {
        hangover = 0;
        denied = false;
        if (utterance != null) {
            utterance.finish();
            utterance = null;
        }
    }

    synchronized void endIfStale(long nowMillis) {
        if ((utterance != null || denied) && nowMillis - lastPacketMillis > 1000L)
            endUtterance();
    }

    synchronized void close() {
        endUtterance();
        closed = true;
        if (decoder != null) {
            decoder.close();
            decoder = null;
        }
    }
}
