package dev.opensesame;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class OpenSesameConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public double fullRangeDb = -20.0;

    static String defaultModelPath = "config/opensesame/models";

    public String modelPath = defaultModelPath;

    public String language = "en-us";

    public int maxRecognizers = 16;

    public int recognizerThreads = 2;

    public boolean debug = false;

    public static OpenSesameConfig load(Path file) {
        OpenSesameConfig config = read(file);
        if (config == null) {
            OpenSesame.LOGGER.error("Using default config");
            return new OpenSesameConfig().validate();
        }
        return config;
    }

    static OpenSesameConfig read(Path file) {
        OpenSesameConfig config = null;
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                config = GSON.fromJson(reader, OpenSesameConfig.class);
            } catch (IOException | JsonParseException e) {
                OpenSesame.LOGGER.error("Could not read {}: {}", file, e.getMessage());
                return null;
            }
        }
        if (config == null)
            config = new OpenSesameConfig();
        config.validate();
        config.save(file);
        return config;
    }

    boolean save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
            return true;
        } catch (IOException e) {
            OpenSesame.LOGGER.error("Could not write {}: {}", file, e.getMessage());
            return false;
        }
    }

    OpenSesameConfig validate() {
        fullRangeDb = Math.max(-127.0, Math.min(0.0, fullRangeDb));
        if (modelPath == null || modelPath.isBlank())
            modelPath = "config/opensesame/models";
        if (language == null || language.isBlank())
            language = "en-us";
        maxRecognizers = Math.max(1, maxRecognizers);
        recognizerThreads = Math.max(1, Math.min(maxRecognizers, recognizerThreads));
        return this;
    }

    public static String normalize(String text) {
        if (text == null)
            return "";
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{M}\\p{N}' ]", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }
}
