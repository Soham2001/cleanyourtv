package io.github.soham2001.parallax;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/** The order the grid ends up in, and which packages never reach it. */
public class AppsTest {

    private static final Comparator<String> BY_LABEL = String::compareToIgnoreCase;

    private static int cmp(int kindA, String labelA, String pkgA, int kindB, String labelB, String pkgB) {
        return Apps.compare(kindA, labelA, pkgA, kindB, labelB, pkgB, BY_LABEL);
    }

    @Test
    public void the_utility_tiles_sit_after_every_app_however_they_are_named() {
        assertTrue(cmp(Apps.KIND_APP, "Zwift", "a.z", Apps.KIND_INPUTS, "Inputs", "inputs") < 0);
        assertTrue(cmp(Apps.KIND_APP, "Zwift", "a.z", Apps.KIND_SETTINGS, "Settings", "settings") < 0);
    }

    @Test
    public void inputs_comes_before_settings() {
        assertTrue(cmp(Apps.KIND_INPUTS, "Inputs", "i", Apps.KIND_SETTINGS, "Settings", "s") < 0);
    }

    @Test
    public void apps_are_alphabetical_and_case_is_not_a_sort_order() {
        assertTrue(cmp(Apps.KIND_APP, "arte", "a", Apps.KIND_APP, "BBC", "b") < 0);
        assertTrue(cmp(Apps.KIND_APP, "Zed", "z", Apps.KIND_APP, "arte", "a") > 0);
    }

    @Test
    public void two_apps_with_the_same_name_are_still_in_a_fixed_order() {
        // Otherwise the grid depends on the order the TV happened to return the two packages in, and
        // the icons swap places between reboots.
        assertTrue(cmp(Apps.KIND_APP, "Player", "com.a.player", Apps.KIND_APP, "Player", "com.b.player") < 0);
        assertEquals(0, cmp(Apps.KIND_APP, "Player", "com.a.player", Apps.KIND_APP, "Player", "com.a.player"));
    }

    @Test
    public void a_tv_app_appears_once_even_when_it_also_declares_a_phone_activity() {
        Set<String> leanback = new HashSet<>(Collections.singletonList("com.example.player"));
        assertTrue(Apps.supersededByLeanback(leanback, "com.example.player"));
        assertFalse(Apps.supersededByLeanback(leanback, "com.example.other"));
    }

    @Test
    public void the_launcher_never_shows_itself() {
        assertTrue(Apps.hidden("io.github.soham2001.parallax", "io.github.soham2001.parallax",
                Collections.emptySet(), "Parallax"));
    }

    @Test
    public void a_hidden_package_and_a_nameless_stub_stay_off_the_grid() {
        Set<String> hidden = new HashSet<>(Collections.singletonList("com.example.bloat"));
        assertTrue(Apps.hidden("com.example.bloat", "self", hidden, "Bloat"));
        assertTrue(Apps.hidden("com.example.stub", "self", Collections.emptySet(), ""));
        assertTrue(Apps.hidden("com.example.stub", "self", Collections.emptySet(), "   "));
        assertTrue(Apps.hidden("com.example.stub", "self", Collections.emptySet(), null));
        assertTrue(Apps.hidden(null, "self", Collections.emptySet(), "Name"));
        assertFalse(Apps.hidden("com.example.good", "self", hidden, "Good"));
    }

    @Test
    public void positions_fall_into_rows_across_the_columns() {
        // The top shelf is its own view above the grid, so position 0 is the first app, not a header.
        assertEquals(0, Apps.row(0, 5));
        assertEquals(0, Apps.column(0, 5));
        assertEquals(0, Apps.row(4, 5));
        assertEquals(4, Apps.column(4, 5));
        assertEquals(1, Apps.row(5, 5));
        assertEquals(0, Apps.column(5, 5));
    }

    @Test
    public void the_first_and_last_column_are_the_sideways_edges() {
        int columns = 5;
        int count = 11;     // eleven apps, so the last one is position 10
        assertTrue(Apps.atHorizontalEdge(0, count, columns, false, true));
        assertFalse(Apps.atHorizontalEdge(1, count, columns, false, true));
        assertTrue(Apps.atHorizontalEdge(4, count, columns, false, false));
        assertFalse(Apps.atHorizontalEdge(3, count, columns, false, false));
    }

    @Test
    public void the_last_app_is_a_right_edge_even_half_way_along_a_row() {
        // Twelve apps over five columns puts the last one at position 11, column 1: genuinely mid-row,
        // which is the case this is about. A right press there would otherwise wrap to the row above,
        // and that reads as the cursor jumping across the screen.
        assertTrue(Apps.atHorizontalEdge(11, 12, 5, false, false));
        // Left from there is still an ordinary move, because column 1 has a neighbour to its left.
        assertFalse(Apps.atHorizontalEdge(11, 12, 5, false, true));
    }

    @Test
    public void right_to_left_swaps_which_column_is_the_near_edge() {
        assertTrue(Apps.atHorizontalEdge(0, 11, 5, true, false));
        assertFalse(Apps.atHorizontalEdge(0, 11, 5, true, true));
    }

    @Test
    public void a_position_outside_the_grid_is_not_an_edge() {
        assertFalse(Apps.atHorizontalEdge(-1, 11, 5, false, true));
        assertFalse(Apps.atHorizontalEdge(0, 11, 0, false, true));
    }
}
