package dev.opensesame.audio;

import java.util.Arrays;

public final class Resampler48To16 {

    private static final int FACTOR = 3;
    private static final int TAPS = 63;
    private static final double[] KERNEL = design(TAPS, 7000.0 / 48000.0);

    private final double[] history = new double[TAPS - 1];
    private int phase;

    public short[] process(short[] in) {
        int n = in.length;
        double[] buf = new double[TAPS - 1 + n];
        System.arraycopy(history, 0, buf, 0, TAPS - 1);
        for (int i = 0; i < n; i++)
            buf[TAPS - 1 + i] = in[i];

        short[] out = new short[n / FACTOR + 1];
        int count = 0;
        int i = phase;
        for (; i < n; i += FACTOR) {
            double acc = 0.0;
            for (int k = 0; k < TAPS; k++)
                acc += KERNEL[k] * buf[i + k];
            out[count++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(acc)));
        }
        phase = i - n;
        System.arraycopy(buf, n, history, 0, TAPS - 1);
        return Arrays.copyOf(out, count);
    }

    public void reset() {
        Arrays.fill(history, 0.0);
        phase = 0;
    }

    private static double[] design(int taps, double cutoff) {
        double[] h = new double[taps];
        int m = taps - 1;
        double sum = 0.0;
        for (int k = 0; k < taps; k++) {
            double x = k - m / 2.0;
            double sinc = x == 0.0 ? 2.0 * cutoff : Math.sin(2.0 * Math.PI * cutoff * x) / (Math.PI * x);
            double window = 0.54 - 0.46 * Math.cos(2.0 * Math.PI * k / m);
            h[k] = sinc * window;
            sum += h[k];
        }
        for (int k = 0; k < taps; k++)
            h[k] /= sum;
        return h;
    }
}
