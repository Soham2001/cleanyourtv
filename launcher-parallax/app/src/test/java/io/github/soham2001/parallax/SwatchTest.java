package io.github.soham2001.parallax;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The colour the backdrop takes from the focused icon, over packed ARGB ints. */
public class SwatchTest {

    private static final int FALLBACK = 0xFF1C1C1E;

    private static int[] fill(int color, int count) {
        int[] pixels = new int[count];
        Arrays.fill(pixels, color);
        return pixels;
    }

    @Test
    public void a_flat_icon_returns_its_own_colour() {
        assertEquals(0xFFFF0000, Swatch.dominant(fill(0xFFFF0000, 64), FALLBACK));
    }

    @Test
    public void an_icon_that_is_all_transparent_leaves_the_backdrop_alone() {
        assertEquals(FALLBACK, Swatch.dominant(fill(0x00FF0000, 64), FALLBACK));
        assertEquals(FALLBACK, Swatch.dominant(new int[0], FALLBACK));
        assertEquals(FALLBACK, Swatch.dominant(null, FALLBACK));
    }

    @Test
    public void the_mark_wins_over_the_background_it_sits_on() {
        // Three quarters flat grey, one quarter red: the red is what the eye reads the icon as, and a
        // plain most-common-colour pick would have returned the grey.
        int[] pixels = new int[64];
        Arrays.fill(pixels, 0, 48, 0xFF808080);
        Arrays.fill(pixels, 48, 64, 0xFFFF0000);
        int dominant = Swatch.dominant(pixels, FALLBACK);
        float saturation = Swatch.saturation((dominant >> 16) & 0xFF, (dominant >> 8) & 0xFF, dominant & 0xFF);
        assertTrue("picked " + Integer.toHexString(dominant), saturation > 0.5f);
    }

    @Test
    public void a_black_and_white_icon_still_returns_its_own_grey() {
        // Nothing in it is saturated, so the score floor is what keeps a bucket winning at all.
        assertEquals(0xFF9A9A9A, Swatch.dominant(fill(0xFF9A9A9A, 64), FALLBACK));
    }

    @Test
    public void transparent_pixels_do_not_drag_the_colour_toward_black() {
        // An icon is mostly empty space; counting its transparent pixels as black would make every
        // backdrop the same near-black and lose the point of the wash.
        int[] pixels = new int[64];
        Arrays.fill(pixels, 0, 56, 0x00000000);
        Arrays.fill(pixels, 56, 64, 0xFF00C8FF);
        assertEquals(0xFF00C8FF, Swatch.dominant(pixels, FALLBACK));
    }

    @Test
    public void the_result_is_always_opaque_so_it_can_be_drawn_straight_on() {
        assertEquals(0xFF, Swatch.dominant(fill(0x80FF0000, 64), FALLBACK) >>> 24);
        assertEquals(0xFF, Swatch.backdrop(0xFF6496C8) >>> 24);
        assertEquals(0xFF, Swatch.backdropEdge(0xFF6496C8) >>> 24);
    }

    @Test
    public void saturation_tells_a_colour_from_a_grey() {
        assertEquals(1f, Swatch.saturation(255, 0, 0), 0.0001f);
        assertEquals(0f, Swatch.saturation(128, 128, 128), 0.0001f);
        assertEquals(0f, Swatch.saturation(0, 0, 0), 0.0001f);
    }

    @Test
    public void the_backdrop_is_the_accent_pulled_down_toward_black() {
        int accent = 0xFF6496C8;
        int backdrop = Swatch.backdrop(accent);
        int edge = Swatch.backdropEdge(accent);
        for (int shift : new int[]{16, 8, 0}) {
            int a = (accent >> shift) & 0xFF;
            int b = (backdrop >> shift) & 0xFF;
            int e = (edge >> shift) & 0xFF;
            assertTrue("the backdrop has to stay darker than the artwork", b < a);
            assertTrue("and the gradient's far stop darker still", e < b);
        }
    }

    @Test
    public void a_white_glyph_does_not_get_a_white_plate_to_sit_on() {
        // The icons that are a white mark and nothing else have white as their honest dominant colour,
        // and a white mark on a white plate is an invisible icon.
        int plate = Swatch.plate(0xFFFFFFFF);
        for (int shift : new int[]{16, 8, 0}) {
            assertTrue("channel " + shift + " of " + Integer.toHexString(plate),
                    ((plate >> shift) & 0xFF) < 0xFF);
        }
        assertEquals(0xFF, plate >>> 24);
    }

    @Test
    public void an_accent_already_deep_enough_is_left_exactly_as_it_is() {
        // Every channel at or under the cap, so there is nothing to pull down.
        assertEquals(0xFF4A6E8A, Swatch.plate(0xFF4A6E8A));
        assertEquals(0xFF000000, Swatch.plate(0xFF000000));
    }

    @Test
    public void an_accent_brighter_than_the_cap_is_pulled_down_to_it() {
        // 0xC8 is 200, above the 170 cap, so this one is scaled even though it is not pale.
        int plate = Swatch.plate(0xFF6496C8);
        assertEquals("the brightest channel should land on the cap", 170, plate & 0xFF);
        assertTrue("and the others come down with it", ((plate >> 16) & 0xFF) < 0x64);
    }

    @Test
    public void capping_a_pale_colour_keeps_its_hue() {
        // Scaling every channel by the same factor is what keeps it the app's colour and not a grey.
        int plate = Swatch.plate(0xFFFFE0C0);
        int r = (plate >> 16) & 0xFF;
        int g = (plate >> 8) & 0xFF;
        int b = plate & 0xFF;
        assertTrue("red should still lead", r > g && g > b);
    }

    @Test
    public void a_crossfade_runs_from_one_colour_to_the_other() {
        assertEquals(0xFF000000, Swatch.mix(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, Swatch.mix(0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(0xFF808080, Swatch.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
    }

    @Test
    public void a_crossfade_past_its_ends_is_clamped_rather_than_overshooting_the_colour() {
        assertEquals(0xFF000000, Swatch.mix(0xFF000000, 0xFFFFFFFF, -1f));
        assertEquals(0xFFFFFFFF, Swatch.mix(0xFF000000, 0xFFFFFFFF, 2f));
    }

    @Test
    public void a_crossfade_carries_alpha_too() {
        assertEquals(0x80, Swatch.mix(0x00000000, 0xFF000000, 0.5f) >>> 24);
    }
}
