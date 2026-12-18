package dev.opensesame;

import org.vosk.Recognizer;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.ObjDoubleConsumer;

final class Utterance {

    private final SpeechEngine engine;
    private final String grammar;
    private final ObjDoubleConsumer<String> onResult;

    private final Queue<Runnable> queue = new ArrayDeque<>();
    private boolean draining;
    private boolean finished;

    private Recognizer recognizer;
    private boolean broken;
    private double peakDb = -127.0;

    Utterance(SpeechEngine engine, String grammar, ObjDoubleConsumer<String> onResult) {
        this.engine = engine;
        this.grammar = grammar;
        this.onResult = onResult;
    }

    synchronized void accept(short[] pcm, double db) {
        if (finished)
            return;
        if (queue.size() >= 100)
            return;
        submit(() -> {
            peakDb = Math.max(peakDb, db);
            Recognizer r = recognizer();
            if (r != null && r.acceptWaveForm(pcm, pcm.length)) {
                onResult.accept(r.getResult(), peakDb);
                peakDb = -127.0;
            }
        });
    }

    synchronized void finish() {
        if (finished)
            return;
        finished = true;
        boolean queued = submit(() -> {
            try {
                if (recognizer != null)
                    onResult.accept(recognizer.getFinalResult(), peakDb);
            } finally {
                if (recognizer != null) {
                    recognizer.close();
                    recognizer = null;
                }
                engine.releaseSlot();
            }
        });
        if (!queued)
            engine.releaseSlot();
    }

    private boolean submit(Runnable task) {
        queue.add(task);
        if (!draining) {
            draining = true;
            try {
                engine.executor().execute(this::drain);
            } catch (RejectedExecutionException e) {
                draining = false;
                abandon();
                return false;
            }
        }
        return true;
    }

    private void drain() {
        for (int i = 0; i < 10; i++) {
            Runnable task;
            synchronized (this) {
                task = queue.poll();
                if (task == null) {
                    draining = false;
                    return;
                }
            }
            try {
                task.run();
            } catch (Throwable t) {
                OpenSesame.LOGGER.error("Speech recognition failed", t);
            }
        }
        try {
            engine.executor().execute(this::drain);
        } catch (RejectedExecutionException e) {
            synchronized (this) {
                draining = false;
                abandon();
            }
        }
    }

    private void abandon() {
        queue.clear();
        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }
    }

    private Recognizer recognizer() {
        if (recognizer == null && !broken) {
            try {
                recognizer = engine.newRecognizer(grammar);
            } catch (Throwable t) {
                broken = true;
                OpenSesame.LOGGER.error("Could not create Vosk recognizer", t);
            }
        }
        return recognizer;
    }
}
