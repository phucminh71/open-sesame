package dev.opensesame;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import dev.opensesame.audio.AudioUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class VoiceManager {

    private final MinecraftServer server;
    private final OpenSesameConfig config;
    private final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();

    private volatile SpeechEngine engine;
    private boolean stopped;
    private int ticks;

    VoiceManager(MinecraftServer server, OpenSesameConfig config) {
        this.server = server;
        this.config = config;
    }

    void loadSpeechAsync() {
        Thread loader = new Thread(() -> {
            SpeechEngine loaded = SpeechEngine.load(config, OpenSesame.platform().gameDir(), message -> server.execute(
                    () -> server.getPlayerList().broadcastSystemMessage(Component.literal(message), false)));
            if (loaded == null)
                return;
            synchronized (this) {
                if (stopped) {
                    loaded.close();
                    return;
                }
                engine = loaded;
            }
            server.execute(() -> speakers.values().forEach(this::updateProximity));
        }, "OpenSesame-ModelLoader");
        loader.setDaemon(true);
        loader.start();
    }

    SpeechEngine engine() {
        return engine;
    }

    void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null || sender.isInGroup())
            return;
        UUID uuid = sender.getPlayer().getUuid();
        Speaker speaker = speakers.computeIfAbsent(uuid, id -> {
            Speaker created = new Speaker(id);
            server.execute(() -> updateProximity(created));
            return created;
        });

        byte[] opus = event.getPacket().getOpusEncodedData();
        if (opus == null || opus.length == 0) {
            speaker.endUtterance();
            return;
        }
        short[] pcm = speaker.decode(event.getVoicechat(), opus);
        if (pcm == null || pcm.length == 0)
            return;
        double db = AudioUtils.levelDb(pcm);
        speaker.feed(pcm, db, this);
    }

    void onRecognized(UUID uuid, String voskJson, double peakDb) {
        String text = PhraseMatcher.extractText(voskJson);
        debug("Vosk result for {} ({} dB): {}", uuid, Math.round(peakDb), voskJson.replaceAll("\\s+", " "));
        if (text.isEmpty())
            return;
        debug("Heard \"{}\" from {}", text, uuid);
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && !player.isRemoved())
                SensorKeywords.trigger(player, text, peakDb, this);
        });
    }

    void onDisconnect(UUID uuid) {
        Speaker speaker = speakers.remove(uuid);
        if (speaker != null)
            speaker.close();
    }

    void tick() {
        ticks++;
        long now = System.currentTimeMillis();
        boolean scan = engine != null && ticks % 20 == 0;
        for (Speaker speaker : speakers.values()) {
            speaker.endIfStale(now);
            if (scan)
                updateProximity(speaker);
        }
    }

    private void updateProximity(Speaker speaker) {
        SpeechEngine current = engine;
        if (current == null)
            return;
        ServerPlayer player = server.getPlayerList().getPlayer(speaker.uuid);
        Set<String> keywords = player == null ? Set.of() : SensorKeywords.keywordsNear(player).stream()
                .map(current::spoken).collect(Collectors.toUnmodifiableSet());
        if (!keywords.equals(speaker.nearKeywords)) {
            speaker.nearKeywords = keywords;
            debug("{} is near sensors listening for {}", speaker.uuid, keywords);
        }
    }

    void shutdown() {
        synchronized (this) {
            stopped = true;
        }
        speakers.values().forEach(Speaker::close);
        speakers.clear();
        SpeechEngine current = engine;
        engine = null;
        if (current != null)
            current.close();
    }

    void debug(String message, Object... args) {
        if (config.debug)
            OpenSesame.LOGGER.info(message, args);
    }
}
