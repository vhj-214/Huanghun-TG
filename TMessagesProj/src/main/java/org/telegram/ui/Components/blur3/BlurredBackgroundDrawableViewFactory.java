package org.telegram.ui.Components.blur3;

import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableRenderNode;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableSource;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.utils.glass.source.GlassSource;

import me.vkryl.core.reference.ReferenceList;

public class BlurredBackgroundDrawableViewFactory {

    /**
     * Official glass-source hook: a {@link GlassSource} that makes its own drawables (e.g. render-node
     * ones it keeps track of, so the liquid-glass lens can bend them), instead of a canvas-drawn source.
     */
    public interface DrawableOwner {
        BlurredBackgroundDrawable createDrawable();

        /** A drawable made with several sources, this one among them: to be kept track of as its own ones. */
        default void attachDrawable(BlurredBackgroundDrawable drawable) {
        }
    }

    private final BlurredBackgroundSource source;

    public BlurredBackgroundDrawableViewFactory(BlurredBackgroundSource source) {
        this.source = source;
    }

    /** Official signature: a glass source, adapted onto the legacy blur3 source this factory draws. */
    public BlurredBackgroundDrawableViewFactory(GlassSource source) {
        this(adapt(source));
    }

    public BlurredBackgroundDrawableViewFactory(ViewPositionWatcher watcher, ViewGroup parent, BlurredBackgroundSource source) {
        this(source);
        setSourceRootView(watcher, parent);
    }

    public BlurredBackgroundDrawableViewFactory(ViewPositionWatcher watcher, ViewGroup parent, GlassSource source) {
        this(source);
        setSourceRootView(watcher, parent);
    }

    private static BlurredBackgroundSource adapt(GlassSource source) {
        return new BlurredBackgroundSource() {
            @Override
            public BlurredBackgroundDrawable createDrawable() {
                if (source instanceof DrawableOwner) {
                    return ((DrawableOwner) source).createDrawable();
                }
                return new BlurredBackgroundDrawableSource(this);
            }

            @Override
            public void draw(Canvas canvas, float left, float top, float right, float bottom) {
                if (source != null) {
                    source.draw(canvas, left, top, right, bottom);
                }
            }
        };
    }

    public void setSourceRootView(ViewPositionWatcher watcher, ViewGroup parent) {
        this.viewPositionWatcher = watcher;
        this.parent = parent;
    }

    private @Nullable ReferenceList<BlurredBackgroundDrawable> linkedDrawables;
    private @Nullable ReferenceList<View> linkedViews;
    private @Nullable ViewPositionWatcher viewPositionWatcher;
    private @Nullable ViewGroup parent;

    public void setLinkedViewsRef(@Nullable ReferenceList<View> linkedViews) {
        this.linkedViews = linkedViews;
    }

    public void setLinkedDrawablesRef(@Nullable ReferenceList<BlurredBackgroundDrawable> linkedDrawables) {
        this.linkedDrawables = linkedDrawables;
    }

    public void invalidateAllLinkedViews() {
        if (linkedViews != null) {
            for (View v : linkedViews) {
                v.invalidate();
            }
        }
    }


    private boolean isLiquidGlassEffectAllowed;

    public void setLiquidGlassEffectAllowed(boolean liquidGlassEffectAllowed) {
        isLiquidGlassEffectAllowed = liquidGlassEffectAllowed;
    }

    public BlurredBackgroundDrawable create() {
        return create(null);
    }

    public BlurredBackgroundDrawable create(View view) {
        return create(view, null);
    }

    public BlurredBackgroundDrawable create(View view, boolean multiwindow) {
        return create(view, null, multiwindow);
    }

    public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider) {
        return create(view, provider, false);
    }

    public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider, boolean multiwindow) {
        final BlurredBackgroundDrawable drawable = source.createDrawable();
        if ((isLiquidGlassEffectAllowed || LiteMode.isLiquidGlassEnabled())
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (drawable instanceof BlurredBackgroundDrawableRenderNode) {
                ((BlurredBackgroundDrawableRenderNode) drawable).setLiquidGlassEffectAllowed();
            }
        }

        drawable.setColorProvider(provider);

        if (linkedViews != null && view != null) {
            linkedViews.add(view);
        }

        if (viewPositionWatcher != null && parent != null && view != null) {
            viewPositionWatcher.subscribe(view, parent, (v, pos) -> {
                drawable.setSourceOffset(pos.left, pos.top);
                view.invalidate();
            }, multiwindow);
        }

        if (linkedDrawables != null) {
            linkedDrawables.add(drawable);
        }

        return drawable;
    }
}
