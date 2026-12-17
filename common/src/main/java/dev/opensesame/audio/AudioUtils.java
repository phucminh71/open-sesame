package dev.opensesame.audio;

public final class AudioUtils {

    public static final double SILENCE_DB = -127.0;

    private AudioUtils() {
    }

    public static double levelDb(short[] samples) {
        if (samples == null || samples.length == 0)
            return SILENCE_DB;
        double sum = 0.0;
        for (short s : samples) {
            double v = s / 32768.0;
            sum += v * v;
        }
        double rms = Math.sqrt(sum / samples.length);
        if (rms <= 0.0)
            return SILENCE_DB;
        return Math.max(SILENCE_DB, Math.min(0.0, 20.0 * Math.log10(rms)));
    }
}
