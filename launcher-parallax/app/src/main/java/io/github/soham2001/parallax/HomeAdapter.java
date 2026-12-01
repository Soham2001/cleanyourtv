package io.github.soham2001.parallax;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/**
 * The grid of app icons, and the focus animation that is most of the look.
 *
 * <p>Four things happen at once when an icon takes focus, which is what tvOS does: it scales up and
 * lifts off the backdrop on a real shadow, its layers slide apart into a lean and spring back flat,
 * a band of light crosses it once, and its name fades in underneath. Only the focused icon animates,
 * so a TV with forty apps on screen is still drawing thirty-nine plain rounded rectangles.
 */
final class HomeAdapter extends RecyclerView.Adapter<HomeAdapter.Holder> {

    /** How long the lean takes to settle. Springy rather than linear, so the icon feels like an object. */
    private static final float TILT_STIFFNESS = 350f;
    private static final float TILT_DAMPING = 0.55f;
    /** Reduced motion: stiff and critically damped, so the lean is over in a few frames with no swing. */
    private static final float TILT_STIFFNESS_REDUCED = 15000f;
    /** One pass of the specular band. */
    private static final int SHEEN_MS = 520;
    private static final int LIFT_MS = 240;
    private static final int SETTLE_MS = 180;
    private static final int LABEL_MS = 160;

    interface Listener {
        /** The focused tile changed: the shelf and the backdrop follow this. */
        void onTileFocused(int position, AppEntry entry);

        void onTileClicked(AppEntry entry);

        /** OK held down: offers App info where the TV has it. */
        void onTileHeld(AppEntry entry);

        /**
         * The last D-pad key the screen saw, so the icon can lean the way focus was travelling.
         * Focus that arrived without a press - a reload, or the first icon at start - returns 0.
         */
        int arrivalKey();
    }

    private final List<AppEntry> entries = new ArrayList<>();
    private final Listener listener;
    private final int iconHeightPx;
    private final boolean reducedMotion;
    private final float density;

    HomeAdapter(Listener listener, int iconHeightPx, boolean reducedMotion, float density) {
        this.listener = listener;
        this.iconHeightPx = iconHeightPx;
        this.reducedMotion = reducedMotion;
        this.density = density;
    }

    void submit(List<AppEntry> next) {
        entries.clear();
        entries.addAll(next);
        notifyDataSetChanged();
    }

    AppEntry at(int position) {
        return position >= 0 && position < entries.size() ? entries.get(position) : null;
    }

    /** Where a tile moved to after a reload, so focus can stay on the app the owner was looking at. */
    int positionOf(String key) {
        if (key == null) return -1;
        for (int i = 0; i < entries.size(); i++) {
            if (key.equals(entries.get(i).key())) return i;
        }
        return -1;
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app, parent, false);
        IconView icon = view.findViewById(R.id.icon);
        // The plate's height is worked out from the real screen width in HomeActivity, so the icons
        // keep tvOS's wide shape at any column count rather than being whatever the layout happens to
        // make them.
        icon.getLayoutParams().height = iconHeightPx;
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        final AppEntry entry = entries.get(position);
        AppLoader.fill(holder.itemView.getContext(), entry);
        holder.icon.setArtwork(entry.artwork, entry.wide, entry.accent);
        holder.icon.setContentDescription(entry.label);
        holder.label.setText(entry.label);
        // A recycled holder may arrive mid-animation, wearing the last app's lean and lift.
        holder.settle();
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        super.onViewRecycled(holder);
        holder.settle();
    }

    final class Holder extends RecyclerView.ViewHolder {

        final IconView icon;
        final TextView label;
        private final SpringAnimation tiltX;
        private final SpringAnimation tiltY;
        private final ValueAnimator sheen;

        Holder(View view) {
            super(view);
            icon = view.findViewById(R.id.icon);
            label = view.findViewById(R.id.label);

            tiltX = spring(IconView.TILT_X);
            tiltY = spring(IconView.TILT_Y);

            sheen = ValueAnimator.ofFloat(0f, 1f);
            sheen.setDuration(SHEEN_MS);
            sheen.setInterpolator(new DecelerateInterpolator());
            sheen.addUpdateListener(animation -> icon.setSheen(animation.getAnimatedFraction()));
            // Leaving the band parked at the end of its sweep would have every focused icon drawing a
            // gradient rect it cannot see. NaN switches the band off altogether.
            sheen.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    icon.setSheen(Float.NaN);
                }
            });

            icon.setOnClickListener(v -> {
                AppEntry entry = at(getBindingAdapterPosition());
                if (entry != null) listener.onTileClicked(entry);
            });
            icon.setOnLongClickListener(v -> {
                AppEntry entry = at(getBindingAdapterPosition());
                if (entry == null) return false;
                listener.onTileHeld(entry);
                return true;
            });
            icon.setOnFocusChangeListener((v, focused) -> onFocus(focused));
        }

        private SpringAnimation spring(FloatPropertyCompat<IconView> property) {
            SpringForce force = new SpringForce(0f);
            if (reducedMotion) {
                force.setStiffness(TILT_STIFFNESS_REDUCED).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
            } else {
                force.setStiffness(TILT_STIFFNESS).setDampingRatio(TILT_DAMPING);
            }
            SpringAnimation animation = new SpringAnimation(icon, property).setSpring(force);
            // Tilt is a unit value, so the default "half a pixel" threshold would never be reached.
            animation.setMinimumVisibleChange(0.002f);
            return animation;
        }

        private void onFocus(boolean focused) {
            icon.animate().cancel();
            label.animate().cancel();
            tiltX.cancel();
            tiltY.cancel();
            sheen.cancel();

            final float scale = Focus.scale(focused, reducedMotion);
            icon.animate()
                    .scaleX(scale).scaleY(scale)
                    .translationZ(focused ? Focus.LIFT_DP * density : 0f)
                    .setDuration(focused ? LIFT_MS : SETTLE_MS)
                    .setInterpolator(new DecelerateInterpolator(1.5f))
                    .start();
            label.animate().alpha(focused ? 1f : 0f).setDuration(LABEL_MS).start();

            if (!focused) {
                icon.reset();
                return;
            }

            final float[] tilt = Focus.arrivalTilt(listener.arrivalKey());
            icon.setTiltX(tilt[0]);
            icon.setTiltY(tilt[1]);
            tiltX.setStartValue(tilt[0]).animateToFinalPosition(0f);
            tiltY.setStartValue(tilt[1]).animateToFinalPosition(0f);
            if (reducedMotion) {
                icon.setSheen(Float.NaN);
            } else {
                icon.setSheen(0f);
                sheen.start();
            }

            final int position = getBindingAdapterPosition();
            final AppEntry entry = at(position);
            if (entry != null) listener.onTileFocused(position, entry);
        }

        /** Straight back to rest, with nothing animating. */
        void settle() {
            icon.animate().cancel();
            label.animate().cancel();
            tiltX.cancel();
            tiltY.cancel();
            sheen.cancel();
            boolean focused = icon.isFocused();
            float scale = Focus.scale(focused, reducedMotion);
            icon.setScaleX(scale);
            icon.setScaleY(scale);
            icon.setTranslationZ(focused ? Focus.LIFT_DP * density : 0f);
            icon.reset();
            label.setAlpha(focused ? 1f : 0f);
        }
    }
}
