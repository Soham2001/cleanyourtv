package io.github.soham2001.parallax;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * The colour behind the whole home screen, taken from whichever icon is focused.
 *
 * <p>tvOS tints the backdrop with the focused app's own colour and crossfades as focus moves, which
 * is most of why the home screen feels like one surface rather than a grid on black. The colour
 * comes from {@link Swatch}, pulled well down toward black so white text over it stays readable
 * whatever the app's artwork looks like.
 *
 * <p>One gradient and one animator for the entire screen: the crossfade is a colour interpolation,
 * not a fade between two layers, so nothing is overdrawn.
 */
public final class BackdropView extends View {

    /** Long enough to read as a wash settling, short enough to keep up with held D-pad presses. */
    private static final int FADE_MS = 420;

    private final Paint paint = new Paint();
    /** The colour on screen this frame, which a crossfade walks. */
    private int accent = AppLoader.DEFAULT_ACCENT;
    /** Where the current crossfade started and where it is going. */
    private int from = AppLoader.DEFAULT_ACCENT;
    private int target = AppLoader.DEFAULT_ACCENT;
    private ValueAnimator fade;
    private Shader shader;
    private int shaderFor;
    private int shaderHeight;

    public BackdropView(Context context) {
        this(context, null);
    }

    public BackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    /** Crossfades to the colour of the icon that just took focus. */
    void setAccent(int next) {
        if (next == target) return;
        if (fade != null) fade.cancel();
        // Start from the colour actually on screen, not from where the last crossfade was headed:
        // holding the D-pad down interrupts one wash after another, and jumping to each cancelled
        // target would make the backdrop flicker between apps instead of sliding through them.
        from = accent;
        target = next;
        fade = ValueAnimator.ofFloat(0f, 1f);
        fade.setDuration(FADE_MS);
        fade.setInterpolator(new DecelerateInterpolator());
        fade.addUpdateListener(animation -> {
            accent = Swatch.mix(from, target, animation.getAnimatedFraction());
            shader = null;
            invalidate();
        });
        fade.start();
    }

    /** The colour it is showing now, so a reload can start from it instead of flashing. */
    int accent() {
        return accent;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int h = getHeight();
        if (h <= 0) return;
        if (shader == null || shaderFor != accent || shaderHeight != h) {
            // Brighter at the top where the shelf art sits, deepest at the bottom behind the grid.
            shader = new LinearGradient(0, 0, 0, h,
                    Swatch.backdrop(accent), Swatch.backdropEdge(accent), Shader.TileMode.CLAMP);
            shaderFor = accent;
            shaderHeight = h;
            paint.setShader(shader);
        }
        canvas.drawRect(0, 0, getWidth(), h, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (fade != null) fade.cancel();
    }
}
