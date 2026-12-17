package dev.opensesame;

import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.ObjDoubleConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class SpeechEngine {

    static final float SAMPLE_RATE = 16000f;

    private final Model model;
    private final Semaphore slots;
    private final ExecutorService executor;
    private boolean modelClosed;
    private final Map<String, String> spoken = new ConcurrentHashMap<>();

    private SpeechEngine(Model model, int maxRecognizers, int threads) {
        this.model = model;
        this.slots = new Semaphore(maxRecognizers);
        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "OpenSesame-Recognizer-" + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
    }

    static SpeechEngine load(OpenSesameConfig config, Path gameDir, Consumer<String> announce) {
        Path dir;
        try {
            Path root = Path.of(config.modelPath);
            if (!root.isAbsolute())
                root = gameDir.resolve(root);
            dir = root.resolve(config.language).normalize();
        } catch (InvalidPathException e) {
            OpenSesame.LOGGER.warn("Bad model path: {}", e.getMessage());
            return null;
        }
        if (!Files.isDirectory(dir) && config.language.equals("en-us")) {
            try {
                downloadModel(dir);
                announce.accept("Open Sesame: speech model ready");
            } catch (IOException | RuntimeException e) {
                OpenSesame.LOGGER.warn("Model download failed: {}", e.toString());
                announce.accept("Open Sesame: model download failed, keywords off");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        if (!Files.isDirectory(dir)) {
            OpenSesame.LOGGER.warn("No Vosk model at {}, keywords off", dir);
            return null;
        }
        try {
            LibVosk.setLogLevel(config.debug ? LogLevel.INFO : LogLevel.WARNINGS);
            Model model = new Model(dir.toString());
            OpenSesame.LOGGER.info("Loaded Vosk model from {}", dir);
            return new SpeechEngine(model, config.maxRecognizers, config.recognizerThreads);
        } catch (IOException e) {
            OpenSesame.LOGGER.warn("Could not load Vosk model: {}", e.getMessage());
        } catch (LinkageError e) {
            OpenSesame.LOGGER.warn("Vosk does not run on this system: {}", e.toString());
        }
        return null;
    }

    Utterance tryStart(String grammar, ObjDoubleConsumer<String> onResult) {
        if (!slots.tryAcquire())
            return null;
        return new Utterance(this, grammar, onResult);
    }

    Recognizer newRecognizer(String grammar) {
        return new Recognizer(model, SAMPLE_RATE, grammar);
    }

    synchronized boolean knows(String word) {
        if (modelClosed)
            return true;
        try {
            return VoskWords.vosk_model_find_word(model, word) >= 0;
        } catch (LinkageError e) {
            return true;
        }
    }

    String spoken(String keyword) {
        return spoken.computeIfAbsent(keyword, key -> respellPhrase(key, this::knows));
    }

    void releaseSlot() {
        slots.release();
    }

    ExecutorService executor() {
        return executor;
    }

    void close() {
        executor.shutdown();
        try {
            if (executor.awaitTermination(3, TimeUnit.SECONDS)) {
                synchronized (this) {
                    modelClosed = true;
                    model.close();
                }
            } else
                OpenSesame.LOGGER.warn("Recognizer threads still busy, not freeing model");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip";
    private static final String MODEL_SHA256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498";


    static void downloadModel(Path dir) throws IOException, InterruptedException {
        Path parent = dir.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path zip = Files.createTempFile(parent, "vosk-model", ".zip");
        Path unpacked = Files.createTempDirectory(parent, "vosk-model");
        try {
            OpenSesame.LOGGER.info("Downloading speech model from {}", MODEL_URL);
            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(20))
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(MODEL_URL)).GET().build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new IOException("HTTP " + response.statusCode());
            }
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(response.body(), sha); OutputStream out = Files.newOutputStream(zip)) {
                in.transferTo(out);
            }
            String actual = HexFormat.of().formatHex(sha.digest());
            if (!actual.equals(MODEL_SHA256))
                throw new IOException("downloaded file is corrupt (SHA-256 " + actual + ")");
            unzip(zip, unpacked);
            Files.move(unpacked, dir, StandardCopyOption.ATOMIC_MOVE);
            OpenSesame.LOGGER.info("Speech model saved to {}", dir);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(zip);
            deleteTree(unpacked);
        }
    }

    private static void unzip(Path zip, Path target) throws IOException {
        Path root = target.normalize();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                String name = entry.getName();
                int slash = name.indexOf('/');
                if (slash < 0 || slash == name.length() - 1)
                    continue;
                Path out = root.resolve(name.substring(slash + 1)).normalize();
                if (!out.startsWith(root))
                    throw new IOException("bad zip entry " + name);
                if (entry.isDirectory())
                    Files.createDirectories(out);
                else {
                    Files.createDirectories(out.getParent());
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir))
            return;
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList())
                Files.deleteIfExists(path);
        }
    }

    static String respellPhrase(String phrase, Predicate<String> knows) {
        StringJoiner words = new StringJoiner(" ");
        for (String word : phrase.split(" ")) {
            String known = respell(word, knows);
            words.add(known == null ? word : known);
        }
        return words.toString();
    }

    static String respell(String word, Predicate<String> knows) {
        if (knows.test(word))
            return word;
        int length = word.length();
        int[] best = new int[length + 1];
        int[] from = new int[length + 1];
        Arrays.fill(best, Integer.MAX_VALUE);
        best[0] = 0;
        for (int end = 1; end <= length; end++) {
            for (int start = 0; start < end; start++) {
                if (best[start] != Integer.MAX_VALUE && best[start] + 1 < best[end]
                        && (end - start >= 2 || isCjk(word.charAt(start)))
                        && knows.test(word.substring(start, end))) {
                    best[end] = best[start] + 1;
                    from[end] = start;
                }
            }
        }
        if (best[length] == Integer.MAX_VALUE)
            return null;
        StringBuilder pieces = new StringBuilder();
        for (int end = length; end > 0; end = from[end])
            pieces.insert(0, (end == length ? "" : " ")).insert(0, word.substring(from[end], end));
        return pieces.toString();
    }

    private static boolean isCjk(char c) {
        Character.UnicodeScript script = Character.UnicodeScript.of(c);
        return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL;
    }
}
