package dev.opensesame;

import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class OpenSesame {

    public static final String MOD_ID = "opensesame";
    public static final Logger LOGGER = LoggerFactory.getLogger("OpenSesame");

    public static final int[] RADII = {2, 4, 8, 16};

    private static Platform platform;
    private static Path configFile;
    private static volatile OpenSesameConfig config;
    private static volatile VoiceManager voice;

    private OpenSesame() {
    }

    public static void init(Platform platform, Path configFile) {
        OpenSesame.platform = platform;
        OpenSesame.configFile = configFile;
        config = OpenSesameConfig.load(configFile);
    }

    public static void start(MinecraftServer server) {
        VoiceManager manager = new VoiceManager(server, config);
        voice = manager;
        manager.loadSpeechAsync();
    }

    public static void tick() {
        VoiceManager manager = voice;
        if (manager != null)
            manager.tick();
    }

    public static void stop() {
        VoiceManager manager = voice;
        voice = null;
        if (manager != null)
            manager.shutdown();
    }

    static void applyConfig(MinecraftServer server, OpenSesameConfig next) {
        config = next;
        VoiceManager old = voice;
        start(server);
        if (old != null) {
            Thread stopper = new Thread(old::shutdown, "OpenSesame-Shutdown");
            stopper.setDaemon(true);
            stopper.start();
        }
    }

    static Path configFile() {
        return configFile;
    }

    public static int rangeStep(double db, double fullRangeDb) {
        int stepsDown = (int) Math.ceil((fullRangeDb - db) / 6.0);
        return Math.max(0, RADII.length - 1 - Math.max(0, stepsDown));
    }

    public static int radius(double db) {
        return RADII[rangeStep(db, config.fullRangeDb)];
    }

    public static OpenSesameConfig config() {
        return config;
    }

    static VoiceManager voice() {
        return voice;
    }

    static Platform platform() {
        return platform;
    }
}
