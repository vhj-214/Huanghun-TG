package org.telegram.ui.Components.blur3.drawable;

import org.telegram.ui.Components.blur3.HuanghunLiquidGlass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;

@RequiresApi(api = Build.VERSION_CODES.Q)
public class BlurredBackgroundDrawableRenderNode extends BlurredBackgroundDrawable {
    private final BlurredBackgroundSource source;
    private final Outline outline = new Outline();
    private final Rect outlineRect = new Rect();

    private final RenderNode renderNode;
    private final RenderNode renderNodeFill;

    private final Paint paintShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintStrokeTop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintStrokeBottom = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean renderNodeInvalidated;
    private boolean colorsApplied;
    private int appliedBackgroundColor;
    private int appliedShadowColor;
    private int appliedStrokeColorTop;
    private int appliedStrokeColorBottom;

    public BlurredBackgroundDrawableRenderNode(BlurredBackgroundSource source) {
        this.renderNode = new RenderNode("BlurredNode");
        this.renderNodeFill = new RenderNode("BlurredFill");
        this.renderNode.setClipToOutline(true);
        this.renderNode.setClipToBounds(true);

        this.source = source;

        this.paintShadow.setColor(0);
        this.paintStrokeTop.setStyle(Paint.Style.STROKE);
        this.paintStrokeBottom.setStyle(Paint.Style.STROKE);
    }

    @Override
    public BlurredBackgroundDrawable setClipToOutline(boolean clipToOutline) {
        renderNode.setClipToOutline(clipToOutline);
        return super.setClipToOutline(clipToOutline);
    }

    private LiquidGlassEffect liquidGlassEffect;

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    @Override
    public void setLiquidGlassEffectAllowed() {
        // Emergency degradation (2026-12-26 startup crash): with the liquid
        // glass flag previously off, the AGSL RuntimeShader was constructed
        // but stripped before recording, so it never executed on GPU. The
        // default-on migration made every surface (bottom tabs, folder tabs,
        // search, each dialog row) execute it on the first frame, and the
        // app crashed on open on the user's device — a native RenderThread
        // failure there cannot be caught in Java. Keep the liquid-glass
        // material via the software cross-version pass
        // (drawCrossVersionLiquidGlassRect) and do not create the shader
        // until a crash log proves the GPU path is safe on that device.
        liquidGlassEffect = null;
    }

    private void disableLiquidGlassEffect(Throwable error) {
        liquidGlassEffect = null;
        try {
            renderNodeFill.setRenderEffect(null);
        } catch (RuntimeException ignored) {
        }
        // A shader can fail during RuntimeShader construction on devices whose
        // GPU/system implementation does not support this AGSL program. Do not
        // leave the persisted switch enabled: otherwise every new drawable,
        // including the first screen after launch, retries the same failure.
        try {
            if (LiteMode.isEnabledSetting(LiteMode.FLAG_LIQUID_GLASS)) {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, false);
            }
        } catch (Throwable ignored) {
            // The visual fallback below must remain available even if settings
            // are not ready yet during app startup.
        }
        Log.e("BlurredBackground", "Liquid Glass shader unavailable; using translucent glass fallback", error);
    }


    @Override
    public BlurredBackgroundSource getSource() {
        return source;
    }

    @Override
    protected void onBoundPropsChanged() {
        super.onBoundPropsChanged();

        paintStrokeTop.setStrokeWidth(boundProps.strokeWidthTop);
        paintStrokeBottom.setStrokeWidth(boundProps.strokeWidthBottom);

        outlineRect.set(0, 0,
            boundProps.boundsWithPadding.width(),
            boundProps.boundsWithPadding.height()
        );
        getOutline(outline, outlineRect, boundProps.radii);
        outline.setAlpha(1);

        if (!boundProps.boundsWithPadding.isEmpty()) {
            renderNodeFill.setPosition(0, 0, boundProps.boundsWithPadding.width(), boundProps.boundsWithPadding.height());
            renderNode.setPosition(0, 0, boundProps.boundsWithPadding.width(), boundProps.boundsWithPadding.height());
            renderNode.setOutline(outline);

            renderNodeInvalidated = true;
        }
    }

    @Override
    protected void onSourceOffsetChange(float sourceOffsetX, float sourceOffsetY) {
        super.onSourceOffsetChange(sourceOffsetX, sourceOffsetY);
        renderNodeInvalidated = true;
    }

    @Override
    public boolean hasDisplayList() {
        return renderNode.hasDisplayList();
    }

    @Override
    public boolean shouldHaveDisplayList() {
        return !boundProps.boundsWithPadding.isEmpty();
    }

    /** Records the display list now (the glass engine, after a capture), instead of on the next draw. */
    @Override
    public void buildDisplayList() {
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }
        if (!renderNode.hasDisplayList()) {
            source.dispatchOnDrawablesRelativePositionChange();
        }
        updateDisplayList();
        renderNodeInvalidated = false;
    }

    @Override
    public boolean isInvalidated() {
        return renderNodeInvalidated;
    }

    private void updateDisplayList() {
        final float offsetX = sourceOffsetX;
        final float offsetY = sourceOffsetY;

        final boolean liquidGlassEnabled = LiteMode.isLiquidGlassEnabled() && isLiquidGlassEffectAllowedByOwner();
        if (liquidGlassEffect == null && liquidGlassEnabled && Build.VERSION.SDK_INT >= 33) {
            setLiquidGlassEffectAllowed();
        } else if (liquidGlassEffect != null && !liquidGlassEnabled) {
            liquidGlassEffect = null;
            try {
                renderNodeFill.setRenderEffect(null);
            } catch (Throwable ignored) {
            }
        }

        Canvas c;

        final float sL = boundProps.boundsWithPadding.left + offsetX;
        final float sT = boundProps.boundsWithPadding.top + offsetY;
        final float sR = boundProps.boundsWithPadding.right + offsetX;
        final float sB = boundProps.boundsWithPadding.bottom + offsetY;

        c = renderNodeFill.beginRecording();
        try {
        c.save();
        c.translate(-sL, -sT);
        if (liquidGlassEffect != null && Build.VERSION.SDK_INT >= 33) {
            final int thickness = Math.max(Math.min(
                boundProps.liquidThickness <= 0 ? dp(11) : boundProps.liquidThickness,
                Math.min(boundProps.boundsWithPadding.width(), boundProps.boundsWithPadding.height()) / 5), 1);

            try {
                liquidGlassEffect.update(
                    0, 0, boundProps.boundsWithPadding.width(), boundProps.boundsWithPadding.height(),
                    boundProps.shaderRadii[0], boundProps.shaderRadii[2], boundProps.shaderRadii[4], boundProps.shaderRadii[6],
                    thickness,
                    boundProps.liquidIntensity,
                    boundProps.liquidIndex,
                    backgroundColor,
                    // 折射 / 高光参数统一由 HuanghunLiquidGlass 提供，
                    // 不再在调用处散落硬编码。
                    HuanghunLiquidGlass.SPECULAR,   // 边缘镜面高光
                    HuanghunLiquidGlass.DISPERSION, // 边缘色散
                    HuanghunLiquidGlass.FROST,      // 磨砂体厚度
                    HuanghunLiquidGlass.FRESNEL,    // 菲涅尔边缘反射
                    HuanghunLiquidGlass.REFLECTION, // 环境反射
                    HuanghunLiquidGlass.GRAIN       // 微表面颗粒
                );
            } catch (Throwable error) {
                disableLiquidGlassEffect(error);
            }
        }
        source.draw(c, sL, sT, sR, sB);
        if (liquidGlassEffect == null && liquidGlassEnabled) {
            drawCrossVersionLiquidGlassRect(c, 0, 0,
                    boundProps.boundsWithPadding.width(),
                    boundProps.boundsWithPadding.height(),
                    boundProps.radii[0]);
        }
        c.restore();
        } finally {
            // A draw failure must not leave the node in recording state:
            // every later frame would re-throw and crash the page.
            renderNodeFill.endRecording();
        }

        c = renderNode.beginRecording();
        try {
        if (Color.alpha(backgroundColor) == 255) {
            c.drawColor(backgroundColor);
        } else {
            // Let the sharp wallpaper show through the frosted snapshot. The
            // fill node contains the blurred source, the milky liquid-glass
            // veil and (for AGSL) the refraction effect, so fading this node
            // keeps every layer consistent instead of turning the surface into
            // an opaque sheet.
            renderNodeFill.setAlpha(backdropAlpha);
            c.drawRenderNode(renderNodeFill);
            if (liquidGlassEffect == null && Color.alpha(backgroundColor) != 0) {
                c.drawColor(Theme.multAlpha(backgroundColor, backdropAlpha));
            }
        }
        if (strokeColorTop != 0) {
            drawStroke(c, 0, 0, boundProps.boundsWithPadding.width(),
                    boundProps.boundsWithPadding.height(), boundProps.radii,
                    boundProps.strokeWidthTop, true, paintStrokeTop);
        }
        if (strokeColorBottom != 0) {
            drawStroke(c, 0, 0, boundProps.boundsWithPadding.width(),
                    boundProps.boundsWithPadding.height(), boundProps.radii,
                    boundProps.strokeWidthBottom, false, paintStrokeBottom);
        }
        } finally {
            renderNode.endRecording();
        }
    }

    @Override
    public void updateColors() {
        super.updateColors();

        // Called on every dialog-row bind: unchanged colors must not force
        // a RenderNode re-record per row per reload during catch-up.
        if (colorsApplied
                && appliedBackgroundColor == backgroundColor
                && appliedShadowColor == shadowColor
                && appliedStrokeColorTop == strokeColorTop
                && appliedStrokeColorBottom == strokeColorBottom) {
            return;
        }
        colorsApplied = true;
        appliedBackgroundColor = backgroundColor;
        appliedShadowColor = shadowColor;
        appliedStrokeColorTop = strokeColorTop;
        appliedStrokeColorBottom = strokeColorBottom;

        paintShadow.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, shadowColor);
        paintStrokeTop.setColor(strokeColorTop);
        paintStrokeBottom.setColor(strokeColorBottom);

        renderNodeInvalidated = true;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        if (!canvas.isHardwareAccelerated()) {
            drawSource(canvas, source);
            drawRimOverlay(canvas);
            return;
        }

        try {
            if (!renderNode.hasDisplayList()) {
                source.dispatchOnDrawablesRelativePositionChange();
                updateDisplayList();
            } else if (renderNodeInvalidated) {
                updateDisplayList();
            }
        } catch (Throwable error) {
            // Glass capture must never crash drawing: degrade to the plain
            // source for this frame and retry on the next invalidation.
            org.telegram.messenger.FileLog.e(error);
            renderNodeInvalidated = false;
            drawSource(canvas, source);
            drawRimOverlay(canvas);
            return;
        }
        renderNodeInvalidated = false;

        int color = Theme.multAlpha(shadowColor, renderNode.getAlpha() * shadowAlpha);
        if (Color.alpha(color) != 0) {
            paintShadow.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, color);
            boundProps.drawShadows(canvas, paintShadow, inAppKeyboardOptimization);
        }

        canvas.save();
        canvas.translate(boundProps.boundsWithPadding.left, boundProps.boundsWithPadding.top);
        canvas.drawRenderNode(renderNode);
        canvas.restore();
        drawRimOverlay(canvas);
    }

    public void invalidateDisplayList() {
        renderNodeInvalidated = true;
    }

    @Override
    public BlurredBackgroundDrawable setBackdropAlpha(float backdropAlpha) {
        super.setBackdropAlpha(backdropAlpha);
        renderNodeInvalidated = true;
        return this;
    }

    // GlassDrawable.setAlpha is final and reports through here.
    @Override
    protected void onAlphaChanged(int oldAlpha, int newAlpha) {
        super.onAlphaChanged(oldAlpha, newAlpha);
        renderNode.setAlpha(newAlpha / 255f);
        renderNodeInvalidated = true;

        if (oldAlpha == 0 && newAlpha > 0) {
            source.dispatchOnDrawablesRelativePositionChange();
        }
    }

    @Override
    protected void onSourceRelativePositionChanged(RectF position) {
        super.onSourceRelativePositionChanged(position);
        source.dispatchOnDrawablesRelativePositionChange();
    }
}
