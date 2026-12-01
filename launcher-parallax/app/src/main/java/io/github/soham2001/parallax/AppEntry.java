package io.github.soham2001.parallax;

import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Drawable;

/**
 * One tile on the grid: an installed app, or one of the two synthetic shortcuts.
 *
 * <p>The artwork and the accent colour are filled in the first time the tile is bound rather than
 * when the list is loaded. A TV with forty apps would otherwise spend the whole of its first frame
 * decoding banners the owner cannot see yet, and a home screen that is slow to appear is the thing
 * people notice first.
 */
final class AppEntry {

    final String pkg;
    final String label;
    final int kind;
    /** The activity to start, for an installed app. Null for a synthetic shortcut. */
    final ComponentName component;
    /** The action to send, for a synthetic shortcut. Null for an installed app. */
    final String action;

    /** The banner or icon, once loaded. */
    Drawable artwork;
    /** True when {@link #artwork} is a wide TV banner that covers the whole plate. */
    boolean wide;
    /** The colour the backdrop takes while this tile is focused. */
    int accent;
    /** Artwork and accent are loaded together, and a null drawable is a valid answer. */
    boolean loaded;

    private AppEntry(String pkg, String label, int kind, ComponentName component, String action) {
        this.pkg = pkg;
        this.label = label;
        this.kind = kind;
        this.component = component;
        this.action = action;
    }

    static AppEntry app(String pkg, String label, ComponentName component) {
        return new AppEntry(pkg, label, Apps.KIND_APP, component, null);
    }

    static AppEntry shortcut(String label, int kind, String action) {
        return new AppEntry(action, label, kind, null, action);
    }

    /** What OK on this tile starts. */
    Intent launchIntent() {
        Intent intent = component != null
                ? new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_DEFAULT).setComponent(component)
                : new Intent(action);
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    /** A stable key for keeping focus on the same tile across a reload. */
    String key() {
        return component != null ? component.flattenToShortString() : action;
    }
}
