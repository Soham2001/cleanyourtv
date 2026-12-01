package io.github.soham2001.parallax;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The home screen: a top shelf, a grid of app icons under it, and a backdrop that takes its colour
 * from whichever icon is focused.
 *
 * <p>The shelf sits above the grid rather than inside it as a header, and drifts up at half the
 * grid's speed as the first row scrolls away. Keeping it out of the RecyclerView is what lets a focus
 * change update it directly, which matters because that happens on every D-pad press.
 */
public final class HomeActivity extends Activity implements HomeAdapter.Listener {

    private static final String TAG = "Parallax.Home";
    /** How far the shelf drifts for each pixel the grid scrolls. Half reads as depth, not as lag. */
    private static final float SHELF_PARALLAX = 0.5f;
    private static final int SHELF_FADE_MS = 320;
    /** Frames to wait for the grid to lay out before giving up on focusing a tile. */
    private static final int FOCUS_ATTEMPTS = 5;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService loader;

    private BackdropView backdrop;
    private RecyclerView grid;
    private View shelf;
    private ImageView shelfArtA;
    private ImageView shelfArtB;
    private TextView shelfName;
    private TextView shelfHint;
    private TextView clock;
    private HomeAdapter adapter;

    private int columns;
    private int shelfHeightPx;
    private boolean shelfFrontIsA = true;

    /** The last D-pad key, which decides the way a newly focused icon leans. */
    private int arrivalKey;
    /** Which tile to come back to after launching an app, or after a reload. */
    private String focusedKey;
    private int focusedPosition;

    private final BroadcastReceiver packageChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reload();
        }
    };

    private final BroadcastReceiver timeChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showTime();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        loader = Executors.newSingleThreadExecutor();

        backdrop = findViewById(R.id.backdrop);
        grid = findViewById(R.id.grid);
        shelf = findViewById(R.id.shelf);
        shelfArtA = findViewById(R.id.shelf_art_a);
        shelfArtB = findViewById(R.id.shelf_art_b);
        shelfName = findViewById(R.id.shelf_name);
        shelfHint = findViewById(R.id.shelf_hint);
        clock = findViewById(R.id.clock);

        clock.setVisibility(getResources().getBoolean(R.bool.show_clock) ? View.VISIBLE : View.GONE);
        shelfHeightPx = getResources().getDimensionPixelSize(R.dimen.shelf_height);

        columns = Math.max(1, getResources().getInteger(R.integer.grid_columns));
        adapter = new HomeAdapter(this, iconHeight(), reducedMotion(),
                getResources().getDisplayMetrics().density);

        // Half the gap comes off each side, because every tile already carries half of it: that is what
        // makes the first icon's own edge land on grid_side_padding. The top padding is the shelf's
        // height plus a gap, so the first row sits under the shelf and scrolls up across it.
        final int side = getResources().getDimensionPixelSize(R.dimen.grid_side_padding);
        final int gap = getResources().getDimensionPixelSize(R.dimen.grid_gap);
        grid.setPadding(side - gap / 2, shelfHeightPx + gap, side - gap / 2,
                getResources().getDimensionPixelSize(R.dimen.grid_bottom_padding));

        grid.setLayoutManager(new GridLayoutManager(this, columns));
        grid.setAdapter(adapter);
        grid.setHasFixedSize(true);
        // No item animator: a grid whose contents change only when an app is installed has nothing to
        // animate, and the animator's own layer work shows up as a stutter on a slow TV.
        grid.setItemAnimator(null);
        grid.setItemViewCacheSize(columns * 2);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView view, int dx, int dy) {
                followScroll();
            }
        });

        IntentFilter packages = new IntentFilter();
        packages.addAction(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_REPLACED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addDataScheme("package");
        registerSystemReceiver(packageChanges, packages);

        showTime();
        reload();
    }

    /**
     * Registers a receiver for protected system broadcasts only.
     *
     * <p>Android 14 wants every dynamically registered receiver to say whether other apps may send to
     * it. Nothing here should be reachable from another app, and a system broadcast still arrives at a
     * receiver that is not exported.
     */
    private void registerSystemReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterReceiver(packageChanges);
        if (loader != null) loader.shutdownNow();
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerSystemReceiver(timeChanges, time);
        showTime();
    }

    @Override
    protected void onStop() {
        super.onStop();
        unregisterReceiver(timeChanges);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from an app: the grid has focus somewhere, but not necessarily on the tile that
        // opened it, and on some firmware nothing has focus at all.
        arrivalKey = 0;
        restoreFocus();
    }

    /**
     * Home pressed while Home is already in front. tvOS goes back to the top of the grid, which is
     * also the way out of a grid the owner has scrolled and lost their place in.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        arrivalKey = 0;
        grid.scrollToPosition(0);
        focusedKey = null;
        focusedPosition = 0;
        handler.post(this::restoreFocus);
    }

    /**
     * Back on a home screen has nowhere to go. Without this the activity finishes and the TV shows
     * whatever is behind it, which on a debloated set is a black screen.
     */
    @Override
    public void onBackPressed() {
        // Deliberately empty.
    }

    // -- loading ---------------------------------------------------------------------------------

    private void reload() {
        if (loader == null || loader.isShutdown()) return;
        final Set<String> hidden = new HashSet<>(
                Arrays.asList(getResources().getStringArray(R.array.hidden_packages)));
        loader.execute(() -> {
            final List<AppEntry> entries;
            try {
                entries = AppLoader.load(this, hidden);
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not load the app list", e);
                return;
            }
            handler.post(() -> {
                adapter.submit(entries);
                restoreFocus();
            });
        });
    }

    /** Back to the tile the owner was on, or to the same place in the grid if that app has gone. */
    private void restoreFocus() {
        if (adapter.getItemCount() == 0) return;
        int position = adapter.positionOf(focusedKey);
        if (position < 0) position = Math.min(Math.max(focusedPosition, 0), adapter.getItemCount() - 1);
        focus(position, FOCUS_ATTEMPTS);
    }

    /**
     * Puts focus on a tile, waiting for the grid to lay out if it has to.
     *
     * <p>Worth the retries: this runs straight after the app list arrives, so the row usually has no
     * views yet, and a home screen that ends up with nothing focused is one the remote cannot drive at
     * all. Each attempt is a frame, and it gives up rather than looping forever.
     */
    private void focus(int position, int attemptsLeft) {
        View icon = iconAt(position);
        if (icon != null) {
            icon.requestFocus();
            return;
        }
        if (attemptsLeft <= 0) {
            Log.w(TAG, "Gave up focusing tile " + position + "; the grid never laid it out");
            return;
        }
        grid.scrollToPosition(position);
        handler.post(() -> focus(position, attemptsLeft - 1));
    }

    private View iconAt(int position) {
        RecyclerView.LayoutManager manager = grid.getLayoutManager();
        View item = manager == null ? null : manager.findViewByPosition(position);
        return item == null ? null : item.findViewById(R.id.icon);
    }

    // -- the shelf and the backdrop -------------------------------------------------------------

    @Override
    public void onTileFocused(int position, AppEntry entry) {
        focusedKey = entry.key();
        focusedPosition = position;
        backdrop.setAccent(entry.accent);
        shelfName.setText(entry.label);
        String hint = hintFor(entry);
        shelfHint.setText(hint);
        shelfHint.setVisibility(hint.isEmpty() ? View.GONE : View.VISIBLE);
        // Only a wide TV banner is worth blowing up across the shelf. A square phone icon stretched
        // to that size is a blurry mess, so those apps get the colour wash and their name alone.
        showShelfArt(entry.wide ? entry.artwork : null);
    }

    private String hintFor(AppEntry entry) {
        if (entry.kind == Apps.KIND_INPUTS) return getString(R.string.hint_inputs);
        if (entry.kind == Apps.KIND_SETTINGS) return getString(R.string.hint_settings);
        return "";
    }

    private void showShelfArt(Drawable art) {
        ImageView incoming = shelfFrontIsA ? shelfArtB : shelfArtA;
        ImageView outgoing = shelfFrontIsA ? shelfArtA : shelfArtB;
        incoming.animate().cancel();
        outgoing.animate().cancel();
        // A copy, not the tile's own drawable: an ImageView sets bounds on whatever it is given, and
        // the grid is drawing that same instance at icon size.
        incoming.setImageDrawable(copyOf(art));
        incoming.animate().alpha(art == null ? 0f : 1f).setDuration(SHELF_FADE_MS).start();
        outgoing.animate().alpha(0f).setDuration(SHELF_FADE_MS).start();
        shelfFrontIsA = !shelfFrontIsA;
    }

    /** A second view onto the same artwork, sharing its pixels but carrying its own bounds. */
    private Drawable copyOf(Drawable drawable) {
        if (drawable == null) return null;
        Drawable.ConstantState state = drawable.getConstantState();
        return state == null ? drawable : state.newDrawable();
    }

    private void followScroll() {
        int offset = grid.computeVerticalScrollOffset();
        float gone = shelfHeightPx <= 0 ? 1f : Math.min(1f, offset / (float) shelfHeightPx);
        shelf.setTranslationY(-offset * SHELF_PARALLAX);
        shelf.setAlpha(1f - gone);
    }

    private void showTime() {
        if (clock.getVisibility() != View.VISIBLE) return;
        clock.setText(DateFormat.getTimeFormat(this).format(new Date()));
    }

    // -- keys and launching ----------------------------------------------------------------------

    @Override
    public int arrivalKey() {
        return arrivalKey;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        final int code = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    arrivalKey = code;
                    break;
                default:
                    arrivalKey = 0;
            }
            if ((code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)
                    && grid.hasFocus()
                    && Apps.atHorizontalEdge(focusedPosition, adapter.getItemCount(), columns,
                            rightToLeft(), code == KeyEvent.KEYCODE_DPAD_LEFT)) {
                // Swallowed rather than let RecyclerView wrap focus onto the row above or below,
                // which reads as the cursor jumping across the screen.
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private boolean rightToLeft() {
        return getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    @Override
    public void onTileClicked(AppEntry entry) {
        start(entry.launchIntent(), entry.label);
    }

    @Override
    public void onTileHeld(AppEntry entry) {
        if (entry.component == null) return;
        if (AppLoader.handlers(getPackageManager(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS).isEmpty()) return;
        start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", entry.pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), entry.label);
    }

    private void start(Intent intent, String label) {
        try {
            startActivity(intent);
            // RuntimeException alone: the two that actually happen here, ActivityNotFoundException
            // (the app is gone) and SecurityException (its activity is not exported to us), are both
            // subclasses of it, and naming them alongside it is not a legal multi-catch.
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not open " + label, e);
            Toast.makeText(this, getString(R.string.open_failed, label), Toast.LENGTH_SHORT).show();
            // Whatever the grid thinks is installed is out of date if the activity has gone.
            reload();
        }
    }

    /** The grid keeps its column count when the TV changes its UI mode or font size. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        showTime();
    }

    private int iconHeight() {
        // tvOS app icons are a wide 5:3 rounded rectangle. The width comes from the real screen rather
        // than a fixed dp size, so five columns stay five columns on a 720p panel and a 4K one.
        final DisplayMetrics metrics = getResources().getDisplayMetrics();
        final int side = getResources().getDimensionPixelSize(R.dimen.grid_side_padding);
        final int gap = getResources().getDimensionPixelSize(R.dimen.grid_gap);
        // The same arithmetic the grid's padding uses, in reverse: the RecyclerView keeps
        // side - gap/2 on each edge, the layout manager splits what is left between the columns, and
        // each tile's own padding takes a further gap off its share.
        final int cell = Math.max(1, (metrics.widthPixels - 2 * side + gap) / columns - gap);
        return Math.round(cell * 3f / 5f);
    }

    /**
     * True when animations should be cut back: either the TV's own "remove animations" developer
     * setting, or the launcher's {@code reduced_motion} flag.
     */
    private boolean reducedMotion() {
        if (getResources().getBoolean(R.bool.reduced_motion)) return true;
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
