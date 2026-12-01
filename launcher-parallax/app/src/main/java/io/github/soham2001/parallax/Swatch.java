package io.github.soham2001.parallax;

/**
 * The one colour an icon is "about", and the washes drawn from it.
 *
 * <p>The focused app tints the whole screen on tvOS: the backdrop behind the grid takes a deep,
 * desaturated version of the artwork's own colour and crossfades as focus moves. This finds that
 * colour from the icon's pixels and mixes the two shades the backdrop needs.
 *
 * <p>Pure arithmetic over packed ARGB ints - no android.graphics - so it runs in a plain JVM test.
 * It is also deliberately cheap: the caller hands it an 8x8 thumbnail, so a focus change costs 64
 * pixels of work, not a megapixel.
 */
final class Swatch {

    /** Buckets per channel. 4 gives 64 buckets: coarse enough that a gradient lands in one. */
    private static final int BUCKETS = 4;
    /** A pixel this transparent says nothing about the icon's colour. */
    private static final int MIN_ALPHA = 24;
    /** Weight floor for a grey bucket, so a black-and-white icon still returns its own grey. */
    private static final float GREY_WEIGHT = 0.25f;
    /** The brightest any channel of a plate may be. */
    private static final int PLATE_CAP = 170;

    private Swatch() {
    }

    /**
     * The most representative vivid colour in {@code pixels} (packed ARGB), or {@code fallback}
     * when every pixel is too transparent to read.
     *
     * <p>Pixels are collected into coarse buckets and each bucket scored by how much of the icon it
     * covers and how saturated it is, so a large flat grey background loses to the smaller coloured
     * mark that actually identifies the app. The winner is returned as the true average of its own
     * pixels, not the bucket's centre, so the colour is one that is really in the icon.
     */
    static int dominant(int[] pixels, int fallback) {
        if (pixels == null || pixels.length == 0) return fallback;
        final int n = BUCKETS * BUCKETS * BUCKETS;
        long[] sumR = new long[n], sumG = new long[n], sumB = new long[n];
        int[] count = new int[n];
        int read = 0;
        for (int pixel : pixels) {
            int a = (pixel >>> 24) & 0xFF;
            if (a < MIN_ALPHA) continue;
            int r = (pixel >> 16) & 0xFF, g = (pixel >> 8) & 0xFF, b = pixel & 0xFF;
            int bucket = (r * BUCKETS / 256) * BUCKETS * BUCKETS
                    + (g * BUCKETS / 256) * BUCKETS
                    + (b * BUCKETS / 256);
            sumR[bucket] += r;
            sumG[bucket] += g;
            sumB[bucket] += b;
            count[bucket]++;
            read++;
        }
        if (read == 0) return fallback;

        int best = -1;
        float bestScore = -1f;
        for (int i = 0; i < n; i++) {
            if (count[i] == 0) continue;
            int r = (int) (sumR[i] / count[i]), g = (int) (sumG[i] / count[i]), b = (int) (sumB[i] / count[i]);
            float coverage = (float) count[i] / read;
            float score = coverage * (GREY_WEIGHT + saturation(r, g, b));
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best < 0) return fallback;
        return 0xFF000000
                | ((int) (sumR[best] / count[best]) << 16)
                | ((int) (sumG[best] / count[best]) << 8)
                | (int) (sumB[best] / count[best]);
    }

    /** 0 for a grey, 1 for a fully saturated colour. */
    static float saturation(int r, int g, int b) {
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return max == 0 ? 0f : (float) (max - min) / max;
    }

    /**
     * The backdrop shade for an accent colour: the same hue, pulled most of the way to black so
     * text and icons stay legible over it however bright the app's own artwork is.
     */
    static int backdrop(int accent) {
        return scale(accent, 0.26f);
    }

    /** The second, darker stop of the backdrop gradient. */
    static int backdropEdge(int accent) {
        return scale(accent, 0.10f);
    }

    /** The accent at a fraction of its brightness, alpha kept opaque. */
    static int scale(int color, float factor) {
        float f = factor < 0f ? 0f : factor;
        int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * f));
        int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * f));
        int b = Math.min(255, Math.round((color & 0xFF) * f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * The colour to fill a plate with behind a centred mark.
     *
     * <p>The accent itself would do, except for the icons that are a white glyph and nothing else:
     * their accent is white, and a white mark on a white plate is an invisible icon. Capping the
     * brightest channel keeps those readable and leaves every ordinary icon's colour alone.
     */
    static int plate(int accent) {
        int max = Math.max((accent >> 16) & 0xFF, Math.max((accent >> 8) & 0xFF, accent & 0xFF));
        if (max <= PLATE_CAP) return 0xFF000000 | (accent & 0xFFFFFF);
        return scale(accent, PLATE_CAP / (float) max);
    }

    /** Straight linear blend from {@code from} to {@code to}, for the crossfade between two apps. */
    static int mix(int from, int to, float t) {
        float f = t < 0f || Float.isNaN(t) ? 0f : t > 1f ? 1f : t;
        int a = blend((from >>> 24) & 0xFF, (to >>> 24) & 0xFF, f);
        int r = blend((from >> 16) & 0xFF, (to >> 16) & 0xFF, f);
        int g = blend((from >> 8) & 0xFF, (to >> 8) & 0xFF, f);
        int b = blend(from & 0xFF, to & 0xFF, f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int blend(int from, int to, float t) {
        return Math.round(from + (to - from) * t);
    }
}
