package io.github.soham2001.parallax;

import java.util.Comparator;
import java.util.Set;

/**
 * Which apps the grid shows and in what order. Pure decisions over names and flags, kept apart from
 * the PackageManager work in {@link AppLoader} so the order a TV ends up with can be read in a test.
 */
final class Apps {

    /** An ordinary app. */
    static final int KIND_APP = 0;
    /** The synthetic Inputs tile. */
    static final int KIND_INPUTS = 1;
    /** The synthetic Settings tile. */
    static final int KIND_SETTINGS = 2;

    private Apps() {
    }

    /**
     * Apps A-Z first, then Inputs, then Settings.
     *
     * <p>tvOS keeps Settings at the end of the grid rather than sorted among the apps, and the same
     * goes for the Inputs tile: both are places you go occasionally, and a utility that shuffled
     * into the middle of the apps as things were installed would move every icon the owner had
     * learned the position of. Two apps with the same label are separated by package name, so the
     * order never depends on which one the TV happened to return first.
     */
    static int compare(int kindA, String labelA, String pkgA,
                       int kindB, String labelB, String pkgB, Comparator<String> byLabel) {
        if (kindA != kindB) return Integer.compare(kindA, kindB);
        int label = byLabel.compare(labelA, labelB);
        return label != 0 ? label : pkgA.compareTo(pkgB);
    }

    /**
     * True when a plain LAUNCHER activity should give way, because the same package already came
     * back from the LEANBACK query.
     *
     * <p>A TV app declares a LEANBACK_LAUNCHER activity built for a remote; many also declare a
     * phone LAUNCHER one. Showing both puts the app on the grid twice, and the second tile is the
     * one that opens a touch UI nobody can drive from the sofa.
     */
    static boolean supersededByLeanback(Set<String> leanbackPackages, String pkg) {
        return leanbackPackages.contains(pkg);
    }

    /**
     * True for a package the grid never shows: this launcher itself, anything the owner hid, and
     * anything whose label came back empty (a system stub with no name is not something to open).
     */
    static boolean hidden(String pkg, String self, Set<String> hiddenPackages, String label) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(self)) return true;
        if (hiddenPackages.contains(pkg)) return true;
        return label == null || label.trim().isEmpty();
    }

    /** The row a grid position falls in. The top shelf is not part of the grid, so row 0 is the apps. */
    static int row(int position, int columns) {
        if (position < 0 || columns <= 0) return 0;
        return position / columns;
    }

    static int column(int position, int columns) {
        if (position < 0 || columns <= 0) return 0;
        return position % columns;
    }

    /**
     * True when a left or right press would leave the grid sideways, so the key can be swallowed
     * instead of wrapping focus onto the row above or below - which is what RecyclerView's own focus
     * search does, and it reads as the cursor teleporting across the screen.
     *
     * <p>The last app counts as a right edge wherever it sits in its row, because there is nothing to
     * its right but the row above.
     */
    static boolean atHorizontalEdge(int position, int count, int columns, boolean rtl, boolean left) {
        if (position < 0 || columns <= 0) return false;
        boolean towardStart = left != rtl;
        if (towardStart) return column(position, columns) == 0;
        return column(position, columns) == columns - 1 || position == count - 1;
    }
}
