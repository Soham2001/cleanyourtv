package io.github.soham2001.parallax;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the grid needs from the PackageManager: which apps are there, what they are called, and
 * the picture and colour each one brings.
 *
 * <p>{@link #load} is the slow part and belongs on a background thread. The decisions it makes -
 * what to drop, what order to use - are in {@link Apps} and {@link Shortcuts}, where they can be
 * tested; what is left here is the querying.
 */
final class AppLoader {

    private static final String TAG = "Parallax.Apps";
    /** The thumbnail the accent colour is read from. 8x8 is 64 pixels and plenty for one colour. */
    private static final int SWATCH_SIZE = 8;
    /** The plate colour for an app whose icon says nothing - a near-black that matches the backdrop. */
    static final int DEFAULT_ACCENT = 0xFF2C2C2E;

    private AppLoader() {
    }

    /**
     * Every tile the grid should show, in order.
     *
     * <p>Two queries, because the two kinds of app declare themselves differently: LEANBACK_LAUNCHER
     * is the activity built for a remote, and a plain LAUNCHER activity is the phone one. A package
     * that has both appears once, as its leanback activity - see
     * {@link Apps#supersededByLeanback}.
     */
    static List<AppEntry> load(Context context, Set<String> hiddenPackages) {
        final PackageManager pm = context.getPackageManager();
        final String self = context.getPackageName();
        final List<AppEntry> entries = new ArrayList<>();

        final List<ResolveInfo> leanback = query(pm, Intent.CATEGORY_LEANBACK_LAUNCHER);
        final Set<String> leanbackPackages = new HashSet<>();
        for (ResolveInfo info : leanback) {
            if (info.activityInfo != null) leanbackPackages.add(info.activityInfo.packageName);
        }

        collect(pm, leanback, self, hiddenPackages, null, entries);
        // Phone-style apps second, and only where the package brought no leanback activity.
        collect(pm, query(pm, Intent.CATEGORY_LAUNCHER), self, hiddenPackages, leanbackPackages, entries);

        // One query for the settings handlers, then a set lookup: asking the PackageManager once per
        // app on the grid is forty queries on an ordinary TV, on the thread that draws the first frame.
        final Set<String> settingsPackages = handlers(pm, Shortcuts.SETTINGS_ACTION);
        boolean settingsAppPresent = false;
        for (AppEntry entry : entries) {
            if (settingsPackages.contains(entry.pkg)) {
                settingsAppPresent = true;
                break;
            }
        }
        if (Shortcuts.showInputs(!handlers(pm, Shortcuts.INPUTS_ACTION).isEmpty())) {
            entries.add(AppEntry.shortcut(context.getString(R.string.tile_inputs),
                    Apps.KIND_INPUTS, Shortcuts.INPUTS_ACTION));
        }
        if (Shortcuts.showSettings(!settingsPackages.isEmpty(), settingsAppPresent)) {
            entries.add(AppEntry.shortcut(context.getString(R.string.tile_settings),
                    Apps.KIND_SETTINGS, Shortcuts.SETTINGS_ACTION));
        }

        final Collator collator = Collator.getInstance();
        collator.setStrength(Collator.SECONDARY);
        // collator.compare(x, y) spelled out rather than passed as collator::compare: Collator carries
        // both compare(String, String) and Comparator's compare(Object, Object), and which one a bare
        // method reference means is the kind of thing that depends on the compiler's mood.
        Collections.sort(entries, (a, b) -> Apps.compare(a.kind, a.label, a.pkg,
                b.kind, b.label, b.pkg, (x, y) -> collator.compare(x, y)));
        return entries;
    }

    private static List<ResolveInfo> query(PackageManager pm, String category) {
        try {
            return pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0);
        } catch (RuntimeException e) {
            // A TV that refuses the query leaves an empty grid rather than no home screen at all.
            Log.w(TAG, "Could not list " + category + " apps", e);
            return Collections.emptyList();
        }
    }

    private static void collect(PackageManager pm, List<ResolveInfo> found, String self,
                                Set<String> hiddenPackages, Set<String> supersededBy,
                                List<AppEntry> into) {
        for (ResolveInfo info : found) {
            if (info.activityInfo == null) continue;
            final String pkg = info.activityInfo.packageName;
            if (supersededBy != null && Apps.supersededByLeanback(supersededBy, pkg)) continue;
            String label = null;
            try {
                CharSequence loaded = info.loadLabel(pm);
                label = loaded == null ? null : loaded.toString();
            } catch (RuntimeException e) {
                Log.w(TAG, "No label for " + pkg, e);
            }
            if (Apps.hidden(pkg, self, hiddenPackages, label)) continue;
            into.add(AppEntry.app(pkg, label.trim(),
                    new ComponentName(pkg, info.activityInfo.name)));
        }
    }

    /**
     * The packages that answer an action, empty when nothing on this TV does.
     *
     * <p>Empty is the answer that matters: it is how {@link Shortcuts} knows not to add a tile that
     * would open nothing.
     */
    static Set<String> handlers(PackageManager pm, String action) {
        final Set<String> packages = new HashSet<>();
        try {
            for (ResolveInfo info : pm.queryIntentActivities(new Intent(action), 0)) {
                if (info.activityInfo != null) packages.add(info.activityInfo.packageName);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not look up handlers for " + action, e);
        }
        return packages;
    }

    /**
     * Fills in {@link AppEntry#artwork}, {@link AppEntry#wide} and {@link AppEntry#accent}.
     *
     * <p>A TV app's banner is the picture it was designed to be seen as, so it covers the plate
     * whole. Everything else - a phone app, a shortcut - gets its square icon centred on a plate
     * tinted from the icon itself, which is what tvOS does with an app that brought no artwork.
     */
    static void fill(Context context, AppEntry entry) {
        if (entry.loaded) return;
        entry.loaded = true;
        final PackageManager pm = context.getPackageManager();
        if (entry.component != null) {
            Drawable banner = load(() -> pm.getActivityBanner(entry.component));
            if (banner == null) banner = load(() -> pm.getApplicationBanner(entry.pkg));
            if (banner != null) {
                entry.artwork = banner;
                entry.wide = true;
                entry.accent = accentOf(banner, DEFAULT_ACCENT);
                return;
            }
            Drawable icon = load(() -> pm.getActivityIcon(entry.component));
            if (icon == null) icon = load(() -> pm.getApplicationIcon(entry.pkg));
            entry.artwork = icon;
            entry.wide = false;
            entry.accent = entry.artwork == null ? DEFAULT_ACCENT : accentOf(entry.artwork, DEFAULT_ACCENT);
            return;
        }
        // A synthetic tile's glyph is white line art, so reading a colour off it would return white and
        // tint the whole screen for a tile that has no colour of its own.
        entry.artwork = load(() -> context.getDrawable(entry.kind == Apps.KIND_INPUTS
                ? R.drawable.ic_inputs : R.drawable.ic_settings));
        entry.wide = false;
        entry.accent = DEFAULT_ACCENT;
    }

    private interface Source {
        Drawable get() throws PackageManager.NameNotFoundException;
    }

    /** A missing or broken resource leaves the tile without that picture, never without a tile. */
    private static Drawable load(Source source) {
        try {
            return source.get();
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * The colour an icon is "about", read from an 8x8 rendering of it.
     *
     * <p>Rendering rather than reading the bitmap directly, because an adaptive icon is a pair of
     * layers and a vector icon has no bitmap at all; drawing it is the only way to see what it
     * actually looks like.
     */
    static int accentOf(Drawable drawable, int fallback) {
        if (drawable == null) return fallback;
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(SWATCH_SIZE, SWATCH_SIZE, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, SWATCH_SIZE, SWATCH_SIZE);
            drawable.draw(canvas);
            int[] pixels = new int[SWATCH_SIZE * SWATCH_SIZE];
            bitmap.getPixels(pixels, 0, SWATCH_SIZE, 0, 0, SWATCH_SIZE, SWATCH_SIZE);
            return Swatch.dominant(pixels, fallback);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Could not read an icon's colour", e);
            return fallback;
        } finally {
            if (bitmap != null) bitmap.recycle();
            // setBounds above moved the drawable; the caller sizes it again before it is drawn.
        }
    }
}
