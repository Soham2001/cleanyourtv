package io.github.soham2001.parallax;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The focus motion, read as arithmetic.
 *
 * <p>Keycodes are written as the literals the framework defines (19 up, 20 down, 21 left, 22 right)
 * rather than through KeyEvent: javac inlines those constants, so this runs in a plain JVM test with
 * no Android stub in sight, and a wrong number here would show up as a tilt in the wrong direction.
 */
public class FocusTest {

    private static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22;
    private static final float E = 0.0001f;

    @Test
    public void the_icon_leans_away_from_the_direction_focus_travelled() {
        assertEquals(-1f, Focus.arrivalTilt(RIGHT)[0], E);
        assertEquals(1f, Focus.arrivalTilt(LEFT)[0], E);
        assertEquals(-1f, Focus.arrivalTilt(DOWN)[1], E);
        assertEquals(1f, Focus.arrivalTilt(UP)[1], E);
    }

    @Test
    public void a_horizontal_press_tilts_only_horizontally() {
        assertEquals(0f, Focus.arrivalTilt(RIGHT)[1], E);
        assertEquals(0f, Focus.arrivalTilt(DOWN)[0], E);
    }

    @Test
    public void focus_that_arrives_without_a_dpad_press_starts_flat() {
        // A reload, or the first icon at start: there is no direction of travel to lean away from.
        for (int keyCode : new int[]{0, 23 /* DPAD_CENTER */, 4 /* BACK */, 66 /* ENTER */}) {
            assertEquals(0f, Focus.arrivalTilt(keyCode)[0], E);
            assertEquals(0f, Focus.arrivalTilt(keyCode)[1], E);
        }
    }

    @Test
    public void the_layers_slide_apart_around_a_pivot_in_the_middle() {
        assertEquals(10f, Focus.layerOffset(1f, 1f, 10f), E);     // the front goes with the tilt
        assertEquals(-10f, Focus.layerOffset(1f, 0f, 10f), E);    // the back goes against it
        assertEquals(0f, Focus.layerOffset(1f, 0.5f, 10f), E);    // the pivot stays put
    }

    @Test
    public void a_flat_icon_has_no_parallax_at_any_depth() {
        for (float depth = 0f; depth <= 1f; depth += 0.25f) {
            assertEquals(0f, Focus.layerOffset(0f, depth, 10f), E);
        }
    }

    @Test
    public void tilt_beyond_a_unit_is_clamped_rather_than_shearing_the_artwork() {
        assertEquals(Focus.layerOffset(1f, 1f, 10f), Focus.layerOffset(4f, 1f, 10f), E);
        assertEquals(Focus.layerOffset(-1f, 1f, 10f), Focus.layerOffset(-4f, 1f, 10f), E);
        assertEquals(0f, Focus.clampTilt(Float.NaN), E);
    }

    @Test
    public void the_sheen_starts_and_ends_off_the_icon() {
        assertTrue("the sweep begins past the leading edge", Focus.sheenCenter(0f, 0f) < 0f);
        assertTrue("and leaves past the trailing edge", Focus.sheenCenter(1f, 0f) > 1f);
    }

    @Test
    public void tilt_never_drags_the_sheen_back_onto_the_icon_at_either_end() {
        // The gloss is a focus event, not a resting decoration: a focused icon holding a bright band
        // would look like a selection highlight rather than a surface catching the light.
        for (float tilt = -1f; tilt <= 1f; tilt += 0.5f) {
            assertTrue("start, tilt " + tilt, Focus.sheenCenter(0f, tilt) < 0f);
            assertTrue("end, tilt " + tilt, Focus.sheenCenter(1f, tilt) > 1f);
        }
    }

    @Test
    public void the_sheen_crosses_the_icon_once_and_in_one_direction() {
        float previous = Focus.sheenCenter(0f, 0f);
        for (float p = 0.05f; p <= 1f; p += 0.05f) {
            float here = Focus.sheenCenter(p, 0f);
            assertTrue("the sweep went backwards at " + p, here > previous);
            previous = here;
        }
    }

    @Test
    public void progress_outside_the_sweep_is_clamped_to_its_ends() {
        assertEquals(Focus.sheenCenter(0f, 0f), Focus.sheenCenter(-2f, 0f), E);
        assertEquals(Focus.sheenCenter(1f, 0f), Focus.sheenCenter(3f, 0f), E);
    }

    @Test
    public void only_the_focused_icon_is_lifted_and_reduced_motion_lifts_it_less() {
        assertEquals(1f, Focus.scale(false, false), E);
        assertEquals(1f, Focus.scale(false, true), E);
        assertEquals(Focus.SCALE, Focus.scale(true, false), E);
        assertEquals(Focus.SCALE_REDUCED, Focus.scale(true, true), E);
        assertTrue("reduced motion still has to show which icon is focused",
                Focus.SCALE_REDUCED > 1f && Focus.SCALE_REDUCED < Focus.SCALE);
    }
}
