package org.telegram.ui.Components.chat;

import android.graphics.PointF;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;

import java.lang.ref.WeakReference;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tracks position changes of multiple Views relative to a specified ancestor ViewGroup.
 * Coordinates are computed manually by summing getX()/getY() up the hierarchy.
 *
 * Works through a single ViewTreeObserver.OnPreDrawListener attached to the given anchorView.
 */
public final class ViewPositionWatcher implements
        ViewTreeObserver.OnPreDrawListener,
        View.OnAttachStateChangeListener {

    /** Per-view callback invoked when a view's position relative to its parent changes. */
    public interface OnChangedListener {
        void onPositionChanged(@NonNull View view, @NonNull RectF rectInParent);
    }

    private final View anchorView;
    private ViewTreeObserver vto;
    private boolean listening;

    /** Per-view tracking state. */
    private static final class Tracked {
        final ViewGroup parent;
        final OnChangedListener listener;
        final RectF last = new RectF();
        boolean multiwindow;
        boolean hasLast;

        Tracked(@NonNull ViewGroup parent, @NonNull OnChangedListener listener) {
            this.parent = parent;
            this.listener = listener;
        }
    }

    private final WeakHashMap<View, List<Tracked>> tracked = new WeakHashMap<>();
    private final WeakHashMap<View, ViewOnPreDraw> multiwindowPreDraws = new WeakHashMap<>();
    private final RectF tmpRect = new RectF(); // reused for all calculations
    private static final int[] tmpCords = new int[2];

    public ViewPositionWatcher(@NonNull View anchorView) {
        this.anchorView = anchorView;
        anchorView.addOnAttachStateChangeListener(this);
        attachIfPossible();
    }

    public void subscribe(@NonNull View view,
                          @NonNull ViewGroup parentView,
                          @NonNull OnChangedListener listener) {
        subscribe(view, parentView, listener, false);
    }

    /** Subscribe a view for tracking relative to the given parent (must be an ancestor). */
    public void subscribe(@NonNull View view,
                          @NonNull ViewGroup parentView,
                          @NonNull OnChangedListener listener,
                          boolean multiwindow) {
        Tracked t = new Tracked(parentView, listener);
        t.multiwindow = multiwindow;
        List<Tracked> tList = tracked.get(view);
        if (tList == null) {
            tList = new ArrayList<>(1);
            tracked.put(view, tList);
        }
        tList.add(t);

        computeRectInParent(view, parentView, tmpRect);
        t.last.set(tmpRect);
        // t.hasLast = true;

        ensureListening();

        if (multiwindow && !multiwindowPreDraws.containsKey(view)) {
            multiwindowPreDraws.put(view, new ViewOnPreDraw(view, this));
        }
    }

    /** Unsubscribe a specific view. */
    public void unsubscribe(@NonNull View view) {
        tracked.remove(view);
        ViewOnPreDraw preDraw = multiwindowPreDraws.remove(view);
        if (preDraw != null) {
            preDraw.destroy();
        }
    }

    /** Clear all subscriptions. */
    public void clear() {
        for (ViewOnPreDraw preDraw : multiwindowPreDraws.values()) {
            if (preDraw != null) {
                preDraw.destroy();
            }
        }
        multiwindowPreDraws.clear();
        tracked.clear();
    }

    /** Stop watching entirely. */
    public void shutdown() {
        detachIfListening();
        anchorView.removeOnAttachStateChangeListener(this);
        clear();
    }

    // ─────────────── ViewTreeObserver lifecycle ───────────────

    private void attachIfPossible() {
        if (!anchorView.isAttachedToWindow()) return;
        ViewTreeObserver newVto = anchorView.getViewTreeObserver();
        if (newVto != null && newVto.isAlive()) {
            vto = newVto;
            if (!listening) {
                vto.addOnPreDrawListener(this);
                listening = true;
            }
        }
    }

    private void ensureListening() {
        if (!listening) attachIfPossible();
    }

    private void detachIfListening() {
        if (listening && vto != null && vto.isAlive()) {
            vto.removeOnPreDrawListener(this);
        }
        listening = false;
        vto = null;
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View v) {
        attachIfPossible();
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View v) {
        if (v == anchorView) {
            detachIfListening();
        }
    }

    // ─────────────── OnPreDraw ───────────────

    @Override
    public boolean onPreDraw() {
        // Reattach if VTO changed
        ViewTreeObserver current = anchorView.getViewTreeObserver();
        if (current != vto) {
            detachIfListening();
            attachIfPossible();
        }

        if (tracked.isEmpty()) return true;

        for (Map.Entry<View, List<Tracked>> e : tracked.entrySet()) {
            View view = e.getKey();
            List<Tracked> tList = e.getValue();
            if (view == null || tList == null) continue;

            for (Tracked t : tList) {
                if (t.multiwindow) {
                    view.getLocationOnScreen(tmpCords);
                    tmpRect.set(tmpCords[0], tmpCords[1], tmpCords[0] + view.getWidth(), tmpCords[1] + view.getHeight());

                    t.parent.getLocationOnScreen(tmpCords);
                    tmpRect.offset(-tmpCords[0], -tmpCords[1]);
                } else {
                    if (!computeRectInParent(view, t.parent, tmpRect)) continue;
                }

                if (!t.hasLast || !tmpRect.equals(t.last)) {
                    t.last.set(tmpRect);
                    t.hasLast = true;
                    try {
                        t.listener.onPositionChanged(view, new RectF(tmpRect));
                    } catch (Throwable ignored) {
                        // Do not crash UI if callback throws
                    }
                }
            }
        }
        return true;
    }

    // ─────────────── Coordinate calculation ───────────────

    public static float computeYCoordinateInParent(@NonNull View view, @NonNull ViewGroup parentView) {
        computeRectInParent(view, parentView, tmpRectF2);
        return tmpRectF2.top;
    }

    public static float computeXCoordinateInParent(@NonNull View view, @NonNull ViewGroup parentView) {
        computeRectInParent(view, parentView, tmpRectF2);
        return tmpRectF2.left;
    }

    private static RectF tmpRectF2 = new RectF();
    public static boolean computeCoordinatesInParent(@NonNull View view,
                                                   @NonNull ViewGroup parentView, PointF out) {
        final boolean result = computeRectInParent(view, parentView, tmpRectF2);
        if (result) {
            out.x = tmpRectF2.left;
            out.y = tmpRectF2.top;
        }

        return result;
    }

    private static final float[] tmpOffset = new float[2];

    /** Position of {@code view} relative to {@code root}; false if it is not below that root. */
    private static boolean computeOffsetInRoot(@NonNull View view, @NonNull View root, float[] out) {
        float left = 0f;
        float top = 0f;
        View current = view;
        while (current != root) {
            left += current.getX();
            top += current.getY();
            ViewParent vp = current.getParent();
            if (!(vp instanceof View)) {
                return false;
            }
            View parent = (View) vp;
            left -= parent.getScrollX();
            top -= parent.getScrollY();
            current = parent;
        }
        out[0] = left;
        out[1] = top;
        return true;
    }

    /**
     * Compute the view's rect in parentView coordinates
     * by summing getX()/getY() up the hierarchy until reaching parentView.
     *
     * @return false if parentView is not an ancestor of view.
     */

    public static boolean computeRectInParent(@NonNull View view,
                                               @NonNull View parentView,
                                               @NonNull RectF out) {
        float left = 0f;
        float top = 0f;

        View current = view;
        while (current != null && current != parentView) {
            left += current.getX();
            top  += current.getY();

            ViewParent vp = current.getParent();
            if (!(vp instanceof View)) {
                return false; // parentView not found in hierarchy
            }
            View parent = (View) vp;
            left -= parent.getScrollX();
            top  -= parent.getScrollY();

            current = parent;
        }

        if (current != parentView) {
            // The views may be in different branches but still share a root.
            if (current == null || !computeOffsetInRoot(parentView, current, tmpOffset)) {
                return false;
            }
            left -= tmpOffset[0];
            top -= tmpOffset[1];
        }

        final float l = left;
        final float t = top;
        final float r = l + view.getWidth();
        final float b = t + view.getHeight();
        out.set(l, t, r, b);
        return true;
    }

    /** Keeps a listener attached to the active observer as the view detaches or reattaches. */
    private static final class ViewOnPreDraw {
        private final WeakReference<View> viewRef;
        private final ViewTreeObserver.OnPreDrawListener listener;
        private ViewTreeObserver viewTreeObserver;
        private boolean destroyed;

        ViewOnPreDraw(@NonNull View view, @NonNull ViewTreeObserver.OnPreDrawListener listener) {
            this.viewRef = new WeakReference<>(view);
            this.listener = listener;
            view.addOnAttachStateChangeListener(attachStateChangeListener);
            if (view.isAttachedToWindow()) {
                attach();
            }
        }

        private final View.OnAttachStateChangeListener attachStateChangeListener = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                attach();
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                detach();
            }
        };

        private void attach() {
            if (destroyed) {
                return;
            }
            View view = viewRef.get();
            if (view == null) {
                return;
            }
            ViewTreeObserver observer = view.getViewTreeObserver();
            if (viewTreeObserver == observer) {
                return;
            }
            detach();
            viewTreeObserver = observer;
            if (observer.isAlive()) {
                observer.addOnPreDrawListener(listener);
            }
        }

        private void detach() {
            if (viewTreeObserver == null) {
                return;
            }
            if (viewTreeObserver.isAlive()) {
                viewTreeObserver.removeOnPreDrawListener(listener);
            }
            viewTreeObserver = null;
        }

        void destroy() {
            if (destroyed) {
                return;
            }
            destroyed = true;
            detach();
            View view = viewRef.get();
            if (view != null) {
                view.removeOnAttachStateChangeListener(attachStateChangeListener);
            }
        }
    }
}
