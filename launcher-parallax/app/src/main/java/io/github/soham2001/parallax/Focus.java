package io.github.soham2001.parallax;

import android.view.KeyEvent;

/**
 * The motion behind the focused icon: the lift, the parallax between its layers, and the specular
 * band that sweeps across it.
 *
 * <p>On tvOS the focused icon is a stack of layers that slide against each other as the remote's
 * touch surface is tilted, under a gloss highlight that follows the same tilt. An Android TV remote
 * has no touch surface to read, so the tilt here comes from the D-pad instead: the icon arrives
 * leaning the way focus was already travelling and springs back to flat, which gives the same sense
 * of a solid object catching up with the cursor.
 *
 * <p>Every method is pure arithmetic so it can be read and tested without a TV.
 */
final class Focus {

    /** How much bigger the focused icon is drawn. tvOS lifts it about a tenth. */
    static final float SCALE = 1.10f;
    /** Reduced motion still lifts the icon, just less, so focus stays obvious without the swing. */
    static final float SCALE_REDUCED = 1.05f;

    /** How far the frontmost layer slides at full tilt, in dp. Small on purpose: this is depth, not travel. */
    static final float PARALLAX_DP = 7f;
    /** The focused icon's shadow, in dp of translationZ. */
    static final float LIFT_DP = 10f;

    /** The sheen starts this far off the leading edge, in icon widths. */
    static final float SHEEN_FROM = -0.6f;
    /** And ends this far past the trailing edge, so it leaves the icon completely. */
    static final float SHEEN_TO = 1.6f;
    /** Tilt slides the sheen by up to this many icon widths, so the gloss tracks the lean. */
    static final float SHEEN_TILT = 0.25f;

    private Focus() {
    }

    /**
     * The tilt the icon starts at when focus arrives from a D-pad press, as {x, y} in [-1, 1].
     *
     * <p>The icon leans away from the direction of travel - focus moving right starts the icon
     * leaning left - and the spring brings it back to flat. Any other key, and focus arriving
     * without a key at all (a reload, or the first icon at start), begins flat.
     */
    static float[] arrivalTilt(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return new float[]{-1f, 0f};
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return new float[]{1f, 0f};
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return new float[]{0f, -1f};
            case KeyEvent.KEYCODE_DPAD_UP:
                return new float[]{0f, 1f};
            default:
                return new float[]{0f, 0f};
        }
    }

    /**
     * Where a layer sits under the given tilt, in px from its resting place.
     *
     * <p>{@code depth} runs 0 at the back of the stack to 1 at the front. The front slides with the
     * tilt and the back against it, by {@code extentPx} at most; a layer at 0.5 is the pivot and
     * never moves, which is what keeps the icon looking like one object rather than a pile.
     */
    static float layerOffset(float tilt, float depth, float extentPx) {
        return clampTilt(tilt) * extentPx * (clamp01(depth) - 0.5f) * 2f;
    }

    /**
     * The centre of the specular band, in icon widths from the leading edge, as the sweep runs
     * {@code progress} 0 to 1. It starts and ends off the icon, so focus begins and ends with no
     * gloss on it, and the tilt carries it a little further.
     */
    static float sheenCenter(float progress, float tilt) {
        float p = clamp01(progress);
        return SHEEN_FROM + p * (SHEEN_TO - SHEEN_FROM) + clampTilt(tilt) * SHEEN_TILT;
    }

    /** The focused icon's scale, or 1 when it is not focused. */
    static float scale(boolean focused, boolean reducedMotion) {
        if (!focused) return 1f;
        return reducedMotion ? SCALE_REDUCED : SCALE;
    }

    /** Tilt is a unit vector's worth of lean; anything further would shear the artwork. */
    static float clampTilt(float v) {
        if (Float.isNaN(v)) return 0f;
        return v < -1f ? -1f : v > 1f ? 1f : v;
    }

    static float clamp01(float v) {
        if (Float.isNaN(v)) return 0f;
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }
}
