package org.telegram.ui.Components.blur3.drawable;

import android.graphics.Canvas;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceEmpty;
import org.telegram.utils.glass.source.GlassSourceWrapped;

/**
 * Adapter for the official glass components: a drawable of three official
 * {@link GlassSource}s, drawn by Huanghun's render-node glass
 * ({@link BlurredBackgroundDrawableRenderNode}, LiteMode liquid glass included)
 * instead of the official drawable implementation.
 * <p>
 * The source is picked by the glass settings, as upstream: {@code glassSource}
 * under the liquid glass (where the screen allowed it), {@code frostedSource}
 * with the blur only, {@code staticSource} without the blur (it does not use a
 * capture: a color, a bitmap). A drawable of one source just has it in all three.
 * Huanghun's own screens keep using their legacy blur3 sources and are unaffected.
 */
@RequiresApi(api = Build.VERSION_CODES.Q)
public class BlurredBackgroundDrawableGlass extends BlurredBackgroundDrawableRenderNode {

    private final GlassSource glassSource;
    private final GlassSource frostedSource;
    private final GlassSource staticSource;
    private boolean liquidGlassEffectAllowed;
    private int glassSettingsGeneration = GlassEngine.getGlassSettingsGenerationId();

    public BlurredBackgroundDrawableGlass(@NonNull GlassSource source) {
        this(source, source, source);
    }

    public BlurredBackgroundDrawableGlass(@NonNull GlassSource glassSource,
                                          @NonNull GlassSource frostedSource,
                                          @NonNull GlassSource staticSource) {
        super(new PickedSource());
        this.glassSource = glassSource;
        this.frostedSource = frostedSource;
        this.staticSource = staticSource;
        ((PickedSource) getSource()).owner = this;
    }

    /** The legacy blur3 source the Huanghun renderer draws: whichever official source is picked now. */
    private static final class PickedSource implements BlurredBackgroundSource {
        private BlurredBackgroundDrawableGlass owner;

        @Override
        public BlurredBackgroundDrawable createDrawable() {
            return owner;
        }

        @Override
        public void draw(Canvas canvas, float left, float top, float right, float bottom) {
            if (owner != null) {
                owner.pickSource().draw(canvas, left, top, right, bottom);
            }
        }
    }

    /** The official source drawn now, by the glass settings (LiteMode, as Huanghun reads it). */
    public GlassSource pickSource() {
        if (!getGlassSettings().isBlurEnabled) {
            return staticSource;
        }
        return isLiquidGlassEffectEnabled() ? glassSource : frostedSource;
    }

    public GlassSource getGlassSource() {
        return glassSource;
    }

    public GlassSource getFrostedSource() {
        return frostedSource;
    }

    public GlassSource getStaticSource() {
        return staticSource;
    }

    /** The screen wants the liquid glass here: drawn while LiteMode has it on (Android 13+ for the shader). */
    @Override
    public void setLiquidGlassEffectAllowed() {
        if (!liquidGlassEffectAllowed) {
            liquidGlassEffectAllowed = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Huanghun's liquid-glass effect, not the official one.
                super.setLiquidGlassEffectAllowed();
            }
            invalidateDisplayList();
        }
    }

    @Override
    protected boolean isLiquidGlassEffectAllowedByOwner() {
        return liquidGlassEffectAllowed;
    }

    private boolean isLiquidGlassEffectEnabled() {
        return liquidGlassEffectAllowed && LiteMode.isLiquidGlassEnabled()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    @Override
    protected void onGlassSettingsChanged(GlassSettings glassSettings) {
        // the picked source and the tint depend on them
        updateColors();
        invalidateDisplayList();
        invalidateSelf();
    }

    /** Drawables drawn by hand are not reached by the engine: they see a settings change when drawn. */
    private void checkGlassSettings() {
        final int generation = GlassEngine.getGlassSettingsGenerationId();
        if (glassSettingsGeneration != generation) {
            glassSettingsGeneration = generation;
            setGlassSettings(GlassEngine.getCurrentGlassSettings());
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        checkGlassSettings();
        super.draw(canvas);
    }

    @Override
    public boolean shouldHaveDisplayList() {
        // Only a capture-backed source needs its area captured by the engine;
        // a color/bitmap/empty source is recorded without one.
        return super.shouldHaveDisplayList() && isCaptureBacked(pickSource());
    }

    @Override
    public boolean hasDisplayList() {
        // Without a capture there is nothing to wait for: reporting no display
        // list would make the engine recapture on every frame.
        return !shouldHaveDisplayList() || super.hasDisplayList();
    }

    private static boolean isCaptureBacked(GlassSource source) {
        while (source instanceof GlassSourceWrapped) {
            source = ((GlassSourceWrapped) source).getSource();
        }
        return source != null
                && !(source instanceof GlassSourceColor)
                && !(source instanceof GlassSourceBitmap)
                && !(source instanceof GlassSourceEmpty);
    }
}
