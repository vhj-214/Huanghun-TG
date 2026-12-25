package org.telegram.ui.Components.blur3;

import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableGlass;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableRenderNode;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableSource;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.source.GlassSource;

import java.lang.ref.WeakReference;

import me.vkryl.core.reference.ReferenceList;

/**
 * Makes the glass drawables of a source.
 * <p>
 * Huanghun's own screens use the legacy blur3 source ({@link BlurredBackgroundSource})
 * and keep their LiteMode liquid glass exactly as before. The official glass
 * components use {@link GlassSource}s: one source, or three picked by the glass
 * settings (glass / frosted / static, see {@link BlurredBackgroundDrawableGlass}),
 * optionally registered with a {@link GlassEngine} that captures what is under them.
 */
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

    /** The legacy Huanghun source; null for an official-glass factory. */
    private final @Nullable BlurredBackgroundSource source;
    private final @Nullable GlassSource glassSource;
    private final @Nullable GlassSource frostedSource;
    private final @Nullable GlassSource staticSource;
    /** Three official sources (picked by the settings), not the single-source adaptation. */
    private final boolean multiSource;
    private int outsetX, outsetY;

    public BlurredBackgroundDrawableViewFactory(BlurredBackgroundSource source) {
        this.source = source;
        this.glassSource = null;
        this.frostedSource = null;
        this.staticSource = null;
        this.multiSource = false;
    }

    /** Official signature: a glass source, adapted onto the legacy blur3 source this factory draws. */
    public BlurredBackgroundDrawableViewFactory(GlassSource source) {
        this.source = adapt(source);
        this.glassSource = source;
        this.frostedSource = source;
        this.staticSource = source;
        this.multiSource = false;
    }

    /**
     * The drawables pick one by the glass settings: {@code glassSource} under the liquid glass, {@code frostedSource} with
     * the blur only, {@code staticSource} without the blur, it does not use a capture (a color, a bitmap).
     */
    public BlurredBackgroundDrawableViewFactory(GlassSource glassSource, GlassSource frostedSource, GlassSource staticSource) {
        this.source = null;
        this.glassSource = glassSource;
        this.frostedSource = frostedSource;
        this.staticSource = staticSource;
        this.multiSource = true;
    }

    public @Nullable GlassSource getSource() {
        return glassSource;
    }

    public @Nullable GlassSource getFrostedSource() {
        return frostedSource;
    }

    public @Nullable GlassSource getStaticSource() {
        return staticSource;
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

    /** The source's own drawable, otherwise one drawing the source through a canvas. */
    public static BlurredBackgroundDrawable createDrawable(GlassSource source) {
        if (source instanceof DrawableOwner) {
            return ((DrawableOwner) source).createDrawable();
        }
        return new BlurredBackgroundDrawableSource(adapt(source));
    }

    public void setSourceRootView(ViewPositionWatcher watcher, ViewGroup parent) {
        this.viewPositionWatcher = watcher;
        this.parent = parent;
    }

    /** The engine that captures what is under the drawables made here and keeps their positions. */
    public void setGlassEngine(GlassEngine engine) {
        this.engine = engine;
    }

    public void setOutset(int outset) {
        setOutset(outset, outset);
    }

    public void setOutset(int dx, int dy) {
        outsetX = dx;
        outsetY = dy;
    }

    private @Nullable ReferenceList<BlurredBackgroundDrawable> linkedDrawables;
    private @Nullable ReferenceList<View> linkedViews;
    private @Nullable ViewPositionWatcher viewPositionWatcher;
    private @Nullable ViewGroup parent;
    private @Nullable GlassEngine engine;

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

    private BlurredBackgroundDrawable createDrawable() {
        if (!multiSource) {
            return source.createDrawable();
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // No render nodes before Android 10: draw the static (capture-free) source on a canvas.
            return new BlurredBackgroundDrawableSource(adapt(staticSource));
        }
        final BlurredBackgroundDrawable drawable =
                new BlurredBackgroundDrawableGlass(glassSource, frostedSource, staticSource);
        attach(glassSource, drawable);
        if (frostedSource != glassSource) {
            attach(frostedSource, drawable);
        }
        if (staticSource != glassSource && staticSource != frostedSource) {
            attach(staticSource, drawable);
        }
        return drawable;
    }

    private static void attach(GlassSource source, BlurredBackgroundDrawable drawable) {
        if (source instanceof DrawableOwner) {
            ((DrawableOwner) source).attachDrawable(drawable);
        }
    }

    public BlurredBackgroundDrawable create(View view, boolean multiwindow) {
        return create(view, null, multiwindow);
    }

    public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider) {
        return create(view, provider, false);
    }

    public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider, boolean multiwindow) {
        final BlurredBackgroundDrawable drawable = createDrawable();
        if (multiSource) {
            if (isLiquidGlassEffectAllowed) {
                // drawn while LiteMode has the liquid glass on (see BlurredBackgroundDrawableGlass)
                drawable.setLiquidGlassEffectAllowed();
            }
        } else if ((isLiquidGlassEffectAllowed || LiteMode.isLiquidGlassEnabled())
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (drawable instanceof BlurredBackgroundDrawableRenderNode) {
                ((BlurredBackgroundDrawableRenderNode) drawable).setLiquidGlassEffectAllowed();
            }
        }

        drawable.setColorProvider(provider);
        drawable.setOutset(outsetX, outsetY);

        if (linkedViews != null && view != null) {
            linkedViews.add(view);
        }

        if (engine != null && view != null) {
            engine.registerDrawable(view, drawable);
        }

        if (viewPositionWatcher != null && parent != null && view != null) {
            final WeakReference<View> viewInstance = new WeakReference<>(view);
            viewPositionWatcher.subscribe(view, parent, (v, pos) -> {
                drawable.setSourceOffset(pos.left, pos.top);
                final View viewR = viewInstance.get();
                if (viewR != null) {
                    viewR.invalidate();
                }
            }, multiwindow);
        }

        if (linkedDrawables != null) {
            linkedDrawables.add(drawable);
        }

        return drawable;
    }
}
