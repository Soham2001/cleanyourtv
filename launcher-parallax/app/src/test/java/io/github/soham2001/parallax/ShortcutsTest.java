package io.github.soham2001.parallax;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The two tiles that are not installed apps are added only where they lead somewhere. */
public class ShortcutsTest {

    @Test
    public void settings_is_added_when_the_tv_has_no_settings_app_in_the_grid() {
        assertTrue(Shortcuts.showSettings(true, false));
    }

    @Test
    public void settings_is_not_doubled_when_the_settings_app_is_already_a_tile() {
        assertFalse(Shortcuts.showSettings(true, true));
    }

    @Test
    public void a_tile_that_would_open_nothing_is_never_added() {
        // A dead tile on a home screen is worse than a missing one: Settings is the owner's way out of
        // a third-party launcher, and pressing it and getting nothing reads as a broken TV.
        assertFalse(Shortcuts.showSettings(false, false));
        assertFalse(Shortcuts.showInputs(false));
    }

    @Test
    public void inputs_is_added_where_the_tv_has_a_switcher() {
        assertTrue(Shortcuts.showInputs(true));
    }
}
