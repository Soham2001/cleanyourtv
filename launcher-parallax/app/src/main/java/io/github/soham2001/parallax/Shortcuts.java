package io.github.soham2001.parallax;

/**
 * The two tiles the grid adds that are not installed apps.
 *
 * <p>A TV needs both, and neither is reliably an app you can launch. Settings is the way back out
 * of a third-party home screen, and on a good many sets its activity declares no launcher category
 * at all, so it would never appear in the grid; without it the owner is stuck. Inputs is how HDMI
 * and the tuner are reached, which tvOS has no equivalent of at all.
 *
 * <p>Each is added only where its action actually resolves on this TV, so a set that has no input
 * switcher gets no dead tile - which is why the decision lives here, as a flag the caller supplies
 * after asking the PackageManager.
 */
final class Shortcuts {

    /** Opens the TV's own settings app. */
    static final String SETTINGS_ACTION = "android.settings.SETTINGS";
    /** The system input switcher: the screen the remote's Source or Input button opens. */
    static final String INPUTS_ACTION = "com.android.tv.action.VIEW_INPUTS";

    private Shortcuts() {
    }

    /**
     * True when the Settings tile is worth adding: the action resolves, and no installed app in the
     * grid already is the settings app.
     */
    static boolean showSettings(boolean actionResolves, boolean settingsAppInGrid) {
        return actionResolves && !settingsAppInGrid;
    }

    /** True when the Inputs tile is worth adding: the TV has a switcher to open. */
    static boolean showInputs(boolean actionResolves) {
        return actionResolves;
    }
}
