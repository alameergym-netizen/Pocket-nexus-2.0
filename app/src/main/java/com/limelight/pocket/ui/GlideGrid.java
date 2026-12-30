package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Rect;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.pocket.PocketPrefs;

/**
 * A grid (one column wide: a list) that keeps the row you are on in the middle of the screen, and
 * stops at its ends. It glides there on the same spring as a shelf's row (see
 * {@link AnchoredLayoutManager}): with the D-pad held, every new row only moves the spring's
 * target and the page keeps its speed, instead of starting and stopping at each one.
 *
 * It also tells how much of the glide is still to come, so the focus ring can aim at where the
 * card will come to rest.
 */
public class GlideGrid extends GridLayoutManager {

    private static final float DAMPING = 2f * Spring.UI_OMEGA;

    private RecyclerView list;
    /** Where the spring is heading, and where it is, from what has been scrolled so far (px). */
    private float remaining;
    private float offset;
    private float velocity;
    private long lastFrame;
    private boolean running;
    private boolean stepping;
    private int lastConsumed;

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            step(frameTimeNanos);
        }
    };

    public GlideGrid(Context context, int columns) {
        super(context, Math.max(1, columns), RecyclerView.VERTICAL, false);
    }

    /** Pixels the page still has to scroll to finish the glide (0 when at rest). */
    public int pendingScroll() {
        return running ? Math.round(remaining - offset) : 0;
    }

    @Override
    public void onAttachedToWindow(RecyclerView view) {
        super.onAttachedToWindow(view);
        list = view;
    }

    @Override
    public void onDetachedFromWindow(RecyclerView view, RecyclerView.Recycler recycler) {
        stop();
        list = null;
        super.onDetachedFromWindow(view, recycler);
    }

    @Override
    public void scrollToPosition(int position) {
        // A jump takes the place of any glide
        stop();
        super.scrollToPosition(position);
    }

    @Override
    public int scrollVerticallyBy(int dy, RecyclerView.Recycler recycler, RecyclerView.State state) {
        int consumed = super.scrollVerticallyBy(dy, recycler, state);
        if (stepping) {
            lastConsumed = consumed;
        }
        return consumed;
    }

    @Override
    public void onScrollStateChanged(int state) {
        super.onScrollStateChanged(state);
        if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
            // A finger took over
            stop();
        }
    }

    /** The next rows are laid out (and their covers asked for) before they are reached. */
    @Override
    protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extraLayoutSpace) {
        int more = getHeight() / 2;
        extraLayoutSpace[0] = more;
        extraLayoutSpace[1] = more;
    }

    private void stop() {
        running = false;
        remaining = 0;
        offset = 0;
        velocity = 0;
        lastFrame = 0;
        Choreographer.getInstance().removeFrameCallback(frame);
    }

    private void step(long now) {
        RecyclerView rv = list;
        if (!running || rv == null) {
            return;
        }
        float dt = lastFrame == 0 ? 1f / 120f : (now - lastFrame) / 1e9f;
        lastFrame = now;
        dt = Math.max(0f, Math.min(dt, 0.05f));
        int steps = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            float accel = Spring.UI_STIFFNESS * (remaining - offset) - DAMPING * velocity;
            velocity += accel * h;
            offset += velocity * h;
        }
        boolean settled = Math.abs(remaining - offset) < 0.5f && Math.abs(velocity) < 12f;
        int want = settled ? Math.round(remaining) : (int) offset;
        if (want != 0) {
            stepping = true;
            lastConsumed = 0;
            rv.scrollBy(0, want);
            stepping = false;
            if (lastConsumed != want) {
                // The end of the page
                stop();
                return;
            }
            remaining -= want;
            offset -= want;
        }
        if (settled) {
            stop();
        }
        else {
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    @Override
    public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                 @NonNull Rect rect, boolean immediate,
                                                 boolean focusedChildVisible) {
        list = parent;
        int position = getPosition(child);
        int count = getItemCount();
        if (position < 0 || count <= 0) {
            return false;
        }
        int span = Math.max(1, getSpanCount());
        int row = position / span;
        int rows = (count + span - 1) / span;
        int tall = getDecoratedMeasuredHeight(child);
        int top = getDecoratedTop(child);
        int bottom = getDecoratedBottom(child);
        // Measured from where the page will be once the glide in progress ends
        int ahead = pendingScroll();
        int want = (top + bottom) / 2 - getHeight() / 2;
        // The rows are all as tall, so the page's two ends are counted out: it stops there
        int most = Math.max(0, bottom + (rows - 1 - row) * tall - (getHeight() - getPaddingBottom()));
        int least = Math.min(0, top - row * tall - getPaddingTop());
        want = Math.max(least, Math.min(most, want));
        int dy = want - ahead;
        if (dy == 0) {
            return false;
        }
        if (immediate || !PocketPrefs.animationsEnabled(parent.getContext())) {
            stop();
            parent.scrollBy(0, want);
            return true;
        }
        if (!running) {
            running = true;
            remaining = 0;
            offset = 0;
            velocity = 0;
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
        remaining += dy;
        return true;
    }
}
