package io.github.soham2001.parallax;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.dynamicanimation.animation.FloatPropertyCompat;

/**
 * One app icon, drawn the way tvOS draws it: a rounded plate whose contents slide against each other
 * as the icon leans, under a band of light that sweeps across it when focus arrives.
 *
 * <p>Two things make the effect read as depth rather than as a wobble. The layers move in opposite
 * directions - the artwork one way, the app's own mark the other - so the mark appears to float above
 * its background; and the artwork is drawn larger than the plate by exactly the distance it can
 * travel, so sliding it never uncovers an edge.
 *
 * <p>The view owns no animation. {@link #TILT_X} and {@link #TILT_Y} are spring targets and
 * {@link #setSheen(float)} is driven by the holder, which is what keeps every icon on the grid at
 * rest costing a single drawable draw.
 */
public final class IconView extends View {

    /** Corner radius as a fraction of the plate's height; tvOS icons are rounded about this much. */
    private static final float CORNER_RATIO = 0.12f;
    /** The brightest the specular band gets, as an alpha. Gloss, not a selection highlight. */
    private static final int SHEEN_ALPHA = 72;
    /** The band's width, as a fraction of the plate's width. */
    private static final float SHEEN_BAND = 0.38f;
    /** The band leans this far off vertical, in degrees, so it reads as light and not as a wipe. */
    private static final float SHEEN_ANGLE = -18f;
    /** Where the artwork sits in the stack: behind the pivot, so it slides against the tilt. */
    private static final float ARTWORK_DEPTH = 0.12f;
    /** And the app's own mark in front of it, so it slides the other way. */
    private static final float MARK_DEPTH = 0.92f;
    /** A hairline inside the edge, so a dark icon still separates from a dark backdrop. */
    private static final int EDGE_ALPHA = 28;

    static final FloatPropertyCompat<IconView> TILT_X = new FloatPropertyCompat<IconView>("tiltX") {
        @Override
        public float getValue(IconView view) {
            return view.tiltX;
        }

        @Override
        public void setValue(IconView view, float value) {
            view.setTiltX(value);
        }
    };

    static final FloatPropertyCompat<IconView> TILT_Y = new FloatPropertyCompat<IconView>("tiltY") {
        @Override
        public float getValue(IconView view) {
            return view.tiltY;
        }

        @Override
        public void setValue(IconView view, float value) {
            view.setTiltY(value);
        }
    };

    private final Paint platePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix sheenMatrix = new Matrix();
    private final RectF plate = new RectF();
    private final RectF edge = new RectF();
    private final float density;
    private final float parallaxPx;

    private Drawable artwork;
    private Drawable mark;
    private int accent = 0xFF2C2C2E;
    private LinearGradient sheenShader;
    private LinearGradient plateShader;

    private float tiltX;
    private float tiltY;
    /** 0 to 1 while the band crosses the icon; anything outside that draws no band at all. */
    private float sheen = Float.NaN;

    public IconView(Context context) {
        this(context, null);
    }

    public IconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        parallaxPx = Focus.PARALLAX_DP * density;
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(Math.max(1f, density));
        edgePaint.setColor(0xFFFFFFFF);
        edgePaint.setAlpha(EDGE_ALPHA);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius(view.getHeight()));
            }
        });
        // The outline both clips the artwork and casts the lift shadow, so the plate needs no bitmap
        // mask and no software layer.
        setClipToOutline(true);
    }

    private static float radius(int height) {
        return height * CORNER_RATIO;
    }

    /**
     * The artwork this icon shows.
     *
     * @param artwork         the picture to fill the plate with, or null for a plain coloured plate
     * @param fillsPlate      true when {@code artwork} is a wide TV banner and should cover the plate;
     *                        false when it is a square app icon to be centred as the mark instead
     * @param accent          the colour the plate is tinted with behind a centred mark
     */
    void setArtwork(Drawable artwork, boolean fillsPlate, int accent) {
        this.artwork = fillsPlate ? artwork : null;
        this.mark = fillsPlate ? null : artwork;
        this.accent = accent;
        this.plateShader = null;
        layoutLayers();
        invalidate();
    }

    void setTiltX(float value) {
        float next = Focus.clampTilt(value);
        if (next != tiltX) {
            tiltX = next;
            invalidate();
        }
    }

    void setTiltY(float value) {
        float next = Focus.clampTilt(value);
        if (next != tiltY) {
            tiltY = next;
            invalidate();
        }
    }

    /** Progress of the specular sweep, 0 to 1. Anything else - NaN included - draws no band. */
    void setSheen(float value) {
        sheen = value;
        invalidate();
    }

    /** Back to flat with no animation, for a holder being rebound to a different app. */
    void reset() {
        tiltX = 0f;
        tiltY = 0f;
        sheen = Float.NaN;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        plate.set(0, 0, w, h);
        float half = edgePaint.getStrokeWidth() / 2f;
        edge.set(half, half, w - half, h - half);
        plateShader = null;
        sheenShader = w <= 0 ? null : new LinearGradient(
                0, 0, w * SHEEN_BAND, 0,
                new int[]{0x00FFFFFF, (SHEEN_ALPHA << 24) | 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        layoutLayers();
    }

    /**
     * Sizes the two layers. The artwork is inflated by the parallax distance on every side, so the
     * plate stays covered however far it slides; the mark keeps its own aspect ratio, centred.
     */
    private void layoutLayers() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (artwork != null) {
            int bleed = (int) Math.ceil(parallaxPx);
            artwork.setBounds(-bleed, -bleed, w + bleed, h + bleed);
        }
        if (mark != null) {
            // tvOS sets a square mark at about half the plate's width; smaller reads as a logo on a
            // card rather than a stretched phone icon.
            int size = Math.round(Math.min(w * 0.42f, h * 0.62f));
            int left = (w - size) / 2, top = (h - size) / 2;
            mark.setBounds(left, top, left + size, top + size);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        final float r = radius(h);

        if (artwork != null) {
            canvas.save();
            canvas.translate(Focus.layerOffset(tiltX, ARTWORK_DEPTH, parallaxPx),
                    Focus.layerOffset(tiltY, ARTWORK_DEPTH, parallaxPx));
            artwork.draw(canvas);
            canvas.restore();
        } else {
            if (plateShader == null) {
                // A short vertical gradient off the app's own colour: flat fills look like placeholders
                // next to a TV banner, and this is what carries the colour into the backdrop wash.
                final int base = Swatch.plate(accent);
                plateShader = new LinearGradient(0, 0, 0, h,
                        Swatch.scale(base, 1.15f), Swatch.scale(base, 0.72f), Shader.TileMode.CLAMP);
                platePaint.setShader(plateShader);
            }
            canvas.drawRect(plate, platePaint);
            if (mark != null) {
                canvas.save();
                canvas.translate(Focus.layerOffset(tiltX, MARK_DEPTH, parallaxPx),
                        Focus.layerOffset(tiltY, MARK_DEPTH, parallaxPx));
                mark.draw(canvas);
                canvas.restore();
            }
        }

        if (sheenShader != null && sheen >= 0f && sheen <= 1f) {
            float centre = Focus.sheenCenter(sheen, tiltX) * w;
            sheenMatrix.reset();
            sheenMatrix.postTranslate(centre - w * SHEEN_BAND / 2f, 0f);
            sheenMatrix.postRotate(SHEEN_ANGLE, centre, h / 2f);
            sheenShader.setLocalMatrix(sheenMatrix);
            sheenPaint.setShader(sheenShader);
            // The band is wider than the plate once it is rotated, so it is drawn over the whole
            // plate and the outline clip takes care of the corners.
            canvas.drawRect(plate, sheenPaint);
        }

        canvas.drawRoundRect(edge, r, r, edgePaint);
    }
}
