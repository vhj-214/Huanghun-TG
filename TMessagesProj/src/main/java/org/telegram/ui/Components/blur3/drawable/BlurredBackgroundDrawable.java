package org.telegram.ui.Components.blur3.drawable;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.Blur3HashImpl;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceBitmap;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceColor;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceRenderNode;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSourceWrapped;
import org.telegram.ui.Components.blur3.utils.NinePatchBuilder;
import org.telegram.utils.glass.GlassDrawable;

import java.util.Arrays;

import org.telegram.messenger.LiteMode;

import xyz.nextalone.nagram.NaConfig;

/**
 * Huanghun's glass drawable (LiteMode liquid glass included), hosted on the official
 * {@link GlassDrawable} so the official glass engine/components can register and drive it.
 * The drawing itself stays Huanghun's; official glass sources are adapted onto it
 * (see BlurredBackgroundDrawableGlass) instead of replacing this implementation.
 */
public abstract class BlurredBackgroundDrawable extends GlassDrawable {
    public BlurredBackgroundDrawable() {
        boundProps.strokeWidthTop = dpf2(1);
        boundProps.strokeWidthBottom = dpf2(2 / 3f);

        shadowLayerRadius = dpf2(1);
        shadowLayerDx = 0;
        shadowLayerDy = dpf2(1 / 3f);
    }

    // Mirrors GlassDrawable's source offset (its setter is final): kept in sync in
    // onSourceOffsetChange below for the existing Huanghun drawing code.
    protected float sourceOffsetX;
    protected float sourceOffsetY;

    public BlurredBackgroundDrawable setClipToOutline(boolean clipToOutline) {
        return this;
    }

    public BlurredBackgroundDrawable setPadding(int padding) {
        if (boundProps.padding != padding) {
            boundProps.padding = padding;
            boundProps.build();

            onBoundPropsChanged();
        }
        return this;
    }

    /**
     * 单独指定水平方向的内缩。当里面的内容本身带水平 padding(例如分类标签栏)时,
     * 用它把玻璃绘制区域对齐到内容上,避免玻璃比内容多出一圈"空边"。
     * 不调用时行为与 {@link #setPadding(int)} 完全一致。
     */
    public BlurredBackgroundDrawable setPaddingHorizontal(int paddingHorizontal) {
        if (boundProps.paddingHorizontal != paddingHorizontal) {
            boundProps.paddingHorizontal = paddingHorizontal;
            boundProps.build();

            onBoundPropsChanged();
        }
        return this;
    }

    public BlurredBackgroundDrawable setHasPadding(boolean hasPadding) {
        boundProps.hasPadding = hasPadding;
        return this;
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        final int h = boundProps.paddingHorizontal >= 0 ? boundProps.paddingHorizontal : boundProps.padding;
        padding.set(h, boundProps.padding, h, boundProps.padding);
        return boundProps.hasPadding;
    }

    public BlurredBackgroundDrawable setRadius(float radius) {
        Arrays.fill(boundProps.radii, radius);
        Arrays.fill(boundProps.shaderRadii, radius);
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }

    public BlurredBackgroundDrawable setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft) {
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = bottomLeft;
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }

    public void setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft, boolean forceBottomZero) {
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = forceBottomZero ? 0 : bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = forceBottomZero ? 0 : bottomLeft;
        boundProps.shaderRadii[0] = boundProps.shaderRadii[1] = topLeft;
        boundProps.shaderRadii[2] = boundProps.shaderRadii[3] = topRight;
        boundProps.shaderRadii[4] = boundProps.shaderRadii[5] = bottomRight;
        boundProps.shaderRadii[6] = boundProps.shaderRadii[7] = bottomLeft;
        boundProps.build();

        onBoundPropsChanged();
    }

    public BlurredBackgroundDrawable setThickness(int thickness) {
        boundProps.liquidThickness = thickness;
        onBoundPropsChanged();
        return this;
    }

    public void setIntensity(float intensity) {
        boundProps.liquidIntensity = intensity;
        onBoundPropsChanged();
    }

    // Reserved bounds are GlassDrawable's (final there); the engine captures the
    // reserved area as a whole while the glass grows inside it.
    @Override
    public void getBoundsWithPaddingInset(@NonNull Rect rect) {
        rect.set(boundProps.boundsWithPadding);
    }

    public void invalidateDisplayList() { invalidateSelf(); }

    /* GlassDrawable display-list contract: canvas-drawn by default, the render-node
       subclass overrides these. hasDisplayList() is true so the engine does not
       treat a drawable without a display list as perpetually (in)visible. */
    @Override
    public void buildDisplayList() {
    }

    @Override
    public boolean hasDisplayList() {
        return true;
    }

    @Override
    public boolean shouldHaveDisplayList() {
        return false;
    }

    private int outsetX, outsetY;

    /** How far the capture under this glass extends past its bounds (official glass). */
    public BlurredBackgroundDrawable setOutset(int dx, int dy) {
        outsetX = dx;
        outsetY = dy;
        return this;
    }

    @Override
    public int getOutsetX() {
        return outsetX;
    }

    @Override
    public int getOutsetY() {
        return outsetY;
    }

    /**
     * The screen wants the liquid glass here. No-op for canvas-drawn glass; the
     * render-node subclass creates Huanghun's LiteMode liquid-glass effect.
     */
    public void setLiquidGlassEffectAllowed() {
    }

    /**
     * Whether Huanghun's liquid glass may be drawn on this drawable at all.
     * Legacy Huanghun drawables: always (LiteMode alone decides, as before).
     * The official-glass adapter overrides it with the screen's allowance, so
     * e.g. frosted glass stays frosted even with the liquid glass on.
     */
    protected boolean isLiquidGlassEffectAllowedByOwner() {
        return true;
    }

    /* Rim (official glass): an edge of its own, over the result. Null for Huanghun's strokes. */
    private final GlassRimRenderer rimRenderer = new GlassRimRenderer();
    private @Nullable GlassRim rim;

    public BlurredBackgroundDrawable setRim(@Nullable GlassRim rim) {
        this.rim = rim;
        invalidateSelf();
        return this;
    }

    protected final void drawRimOverlay(@NonNull Canvas canvas) {
        if (rim == null || alpha == 0) {
            return;
        }
        final Rect r = boundProps.boundsWithPadding;
        rimRenderer.draw(canvas, r.left, r.top, r.right, r.bottom, boundProps.radii, rim, alpha / 255f);
    }
    public Rect getPaddedBounds() {
        return boundProps.boundsWithPadding;
    }

    public Path getPath() {
        return boundProps.path;
    }

    @Override
    protected final void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        boundProps.bounds.set(bounds);
        boundProps.build();

        onBoundPropsChanged();
    }

    @CallSuper
    protected void onBoundPropsChanged() {
        dispatchSourceRelativePositionChange();
    }

    @CallSuper
    @Override
    protected void onSourceOffsetChange(float sourceOffsetX, float sourceOffsetY) {
        this.sourceOffsetX = sourceOffsetX;
        this.sourceOffsetY = sourceOffsetY;
        dispatchSourceRelativePositionChange();
    }

    public abstract BlurredBackgroundSource getSource();

    public BlurredBackgroundSource getUnwrappedSource() {
        BlurredBackgroundSource source = getSource();
        while (source instanceof BlurredBackgroundSourceWrapped) {
            source = ((BlurredBackgroundSourceWrapped) source).getSource();
        }

        return source;
    }



    /* Colors */

    protected BlurredBackgroundColorProvider colorProvider;
    protected int shadowColor, backgroundColor, strokeColorTop, strokeColorBottom;

    public BlurredBackgroundColorProvider getColorProvider() {
        return colorProvider;
    }

    public BlurredBackgroundDrawable setColorProvider(BlurredBackgroundColorProvider colorProvider) {
        this.colorProvider = colorProvider;
        updateColors();

        if (colorProvider instanceof BlurredBackgroundProvider) {
            BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setStrokeWidth(provider.getStrokeWidthTop(), provider.getStrokeWidthBottom());
            setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
        }
        if (colorProvider != null) {
            setBackdropAlpha(colorProvider.getBackdropAlpha());
        }
        return this;
    }

    @CallSuper
    public void updateColors() {
        if (colorProvider == null) return;

        backgroundColor = colorProvider.getBackgroundColor();
        shadowColor = colorProvider.getShadowColor();
        strokeColorTop = colorProvider.getStrokeColorTop();
        strokeColorBottom = colorProvider.getStrokeColorBottom();
    }



    /* Bound Props */
    private static final float[] tmpRadii = new float[8];
    protected final Props boundProps = new Props();

    protected static class Props {
        public final Rect bounds = new Rect();
        public final float[] radii = new float[8];
        public final float[] shaderRadii = new float[8];
        public int padding;
        /** 水平方向独立内缩;< 0 表示跟随 {@link #padding} */
        public int paddingHorizontal = -1;
        public boolean hasPadding;
        public int liquidThickness;
        public float liquidIntensity = 0.75f;
        public float liquidIndex = 1.5f;

        public float strokeWidthTop;
        public float strokeWidthBottom;

        public final Path path = new Path();
        public boolean radiiAreSame = true;

        public final Rect boundsWithPadding = new Rect();

        public final Path strokePathTop = new Path();
        public final Path strokePathBottom = new Path();

        public void build() {
            radiiAreSame = radiiAreSame(radii);

            boundsWithPadding.set(bounds);
            boundsWithPadding.inset(
                paddingHorizontal >= 0 ? paddingHorizontal : padding,
                padding);

            path.rewind();
            path.addRoundRect(
                boundsWithPadding.left,
                boundsWithPadding.top,
                boundsWithPadding.right,
                boundsWithPadding.bottom,
                radii, Path.Direction.CW);
            path.close();

            final float radiusMax = Math.min(boundsWithPadding.width(), boundsWithPadding.height()) / 2f;

            Arrays.fill(tmpRadii, 0);
            tmpRadii[0] = radii[0]; tmpRadii[1] = radii[1]; tmpRadii[2] = radii[2]; tmpRadii[3] = radii[3];
            if (radiiAreSame && radii[0] > radiusMax) {
                tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = radiusMax;
            }
            strokePathTop.rewind();
            strokePathTop.addRoundRect(
                boundsWithPadding.left, boundsWithPadding.top, boundsWithPadding.right,
                Math.min(boundsWithPadding.top + radii[0], boundsWithPadding.bottom), tmpRadii, Path.Direction.CW);
            strokePathTop.addRoundRect(
                boundsWithPadding.left, boundsWithPadding.top + strokeWidthTop, boundsWithPadding.right,
                Math.min(boundsWithPadding.top + radii[0], boundsWithPadding.bottom), tmpRadii, Path.Direction.CCW);
            strokePathTop.close();

            Arrays.fill(tmpRadii, 0);
            tmpRadii[4] = radii[4]; tmpRadii[5] = radii[5]; tmpRadii[6] = radii[6]; tmpRadii[7] = radii[7];
            if (radiiAreSame && radii[0] > radiusMax) {
                tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = radiusMax;
            }
            strokePathBottom.rewind();
            strokePathBottom.addRoundRect(
                boundsWithPadding.left, Math.max(boundsWithPadding.bottom - radii[4], boundsWithPadding.top),
                boundsWithPadding.right, boundsWithPadding.bottom, tmpRadii, Path.Direction.CW);
            strokePathBottom.addRoundRect(
                boundsWithPadding.left, Math.max(boundsWithPadding.bottom - radii[4], boundsWithPadding.top),
                boundsWithPadding.right, boundsWithPadding.bottom - strokeWidthBottom, tmpRadii, Path.Direction.CCW);
            strokePathBottom.close();
        }

        public void drawShadows(Canvas canvas, Paint paint, boolean useInAppKeyboardOptimization) {
            if (useInAppKeyboardOptimization) {
                final float bottom = MathUtils.clamp(boundsWithPadding.top + radii[0] * 2,
                        boundsWithPadding.top, boundsWithPadding.bottom);

                canvas.save();
                canvas.clipRect(bounds.left, bounds.top, bounds.right, bottom);
                canvas.drawRoundRect(boundsWithPadding.left, boundsWithPadding.top,
                        boundsWithPadding.right, bottom, radii[0], radii[0], paint);
                canvas.restore();
            } else {
                draw(canvas, paint);
            }
        }

        public void draw(Canvas canvas, Paint paint) {
            if (radiiAreSame) {
                canvas.drawRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii[0], radii[0], paint);
            } else {
                canvas.drawPath(path, paint);
            }
        }
    }



    /* Outline */

    private ViewOutlineProvider viewOutlineProvider;

    public ViewOutlineProvider getViewOutlineProvider() {
        if (viewOutlineProvider == null) {
            viewOutlineProvider = new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    BlurredBackgroundDrawable.getOutline(outline, boundProps.boundsWithPadding, boundProps.radii);
                }
            };
        }

        return viewOutlineProvider;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        BlurredBackgroundDrawable.getOutline(outline, boundProps.boundsWithPadding, boundProps.radii);
    }

    private static Path tmpPath = new Path();
    protected static void getOutline(Outline outline, Rect rect, float[] radii) {
        final boolean radiiAreSame = radiiAreSame(radii);

        if (radiiAreSame) {
            outline.setRoundRect(rect, Math.min(radii[0], Math.min(rect.width(), rect.height()) / 2f));
        } else {
            if (tmpPath == null) {
                tmpPath = new Path();
            } else {
                tmpPath.rewind();
            }
            tmpPath.addRoundRect(
                rect.left, rect.top,
                rect.right, rect.bottom,
                radii, Path.Direction.CW
            );
            outline.setConvexPath(tmpPath);
        }
    }

    private static boolean radiiAreSame(float[] radii) {
        return radii[0] == radii[1]
            && radii[0] == radii[2]
            && radii[0] == radii[3]
            && radii[0] == radii[4]
            && radii[0] == radii[5]
            && radii[0] == radii[6]
            && radii[0] == radii[7];
    }

    protected int alpha = 255;

    /**
     * Opacity of the glass fill itself (blurred backdrop + liquid-glass veil +
     * tint). The view alpha ({@link #alpha}) stays independent so visibility
     * animations keep working; this value only controls how much of the
     * surface is composed over the wallpaper underneath.
     */
    protected float backdropAlpha = 1f;

    public BlurredBackgroundDrawable setBackdropAlpha(float backdropAlpha) {
        this.backdropAlpha = Math.max(0f, Math.min(1f, backdropAlpha));
        return this;
    }

    public float getBackdropAlpha() {
        return backdropAlpha;
    }

    // GlassDrawable.setAlpha/getAlpha are final; mirror the value into the field
    // the Huanghun drawing code reads.
    @Override
    protected void onAlphaChanged(int oldAlpha, int newAlpha) {
        this.alpha = newAlpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }



    public static void drawStroke(
        Canvas canvas,
        float left, float top, float right, float bottom,
        float[] radii, float strokeWidth, boolean isTop,
        Paint paint
    ) {
        if (!NaConfig.INSTANCE.getStrokeOnViews().Bool()) return;

        final boolean radiiAreSame = isTop ?
            radii[0] == radii[1] && radii[1] == radii[2] && radii[2] == radii[3]:
            radii[4] == radii[5] && radii[5] == radii[6] && radii[6] == radii[7];

        final float strokeHalf = strokeWidth / 2f;

        if (isTop) {
            // float topLeft, float topRight, float bottomRight, float bottomLeft

            if (radiiAreSame) {
                canvas.save();
                if (canvas.clipRect(left, top, right, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[0], radii[0],
                            paint
                    );
                }
                canvas.restore();
            } else {
                final float cx = (left + right) / 2f;
                canvas.save();
                if (canvas.clipRect(left, top, cx, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[0], radii[1],
                            paint
                    );
                }
                canvas.restore();
                canvas.save();
                if (canvas.clipRect(cx, top, right, MathUtils.clamp(top + radii[0] * 2, top, bottom))) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top + strokeHalf,
                            right + strokeHalf,
                            bottom + strokeHalf,
                            radii[2], radii[3],
                            paint
                    );
                }
                canvas.restore();
            }
        } else {
            if (radiiAreSame) {
                canvas.save();
                if (canvas.clipRect(left, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), right, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[4], radii[4],
                            paint
                    );
                }
                canvas.restore();
            } else {
                final float cx = (left + right) / 2f;
                canvas.save();
                if (canvas.clipRect(left, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), cx, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[6], radii[7],
                            paint
                    );
                }
                canvas.restore();
                canvas.save();
                if (canvas.clipRect(cx, MathUtils.clamp(bottom - radii[4] * 2, top, bottom), right, bottom)) {
                    canvas.drawRoundRect(
                            left - strokeHalf,
                            top - strokeHalf,
                            right + strokeHalf,
                            bottom - strokeHalf,
                            radii[4], radii[5],
                            paint
                    );
                }
                canvas.restore();
            }
        }
    }

    public static void drawStroke(Canvas canvas, RectF rect,
                                     float radii, float strokeWidth, boolean isTop, Paint paint) {
        drawStroke(canvas, rect.left, rect.top, rect.right, rect.bottom, radii, strokeWidth, isTop, paint);
    }

    public static void drawStroke(Canvas canvas, float left, float top, float right, float bottom,
                                     float radii, float strokeWidth, boolean isTop, Paint paint) {
        if (!NaConfig.INSTANCE.getStrokeOnViews().Bool()) return;
        final float strokeHalf = strokeWidth / 2f;
        canvas.save();
        if (isTop) {
            if (canvas.clipRect(left - strokeHalf, top, right + strokeHalf, MathUtils.clamp(top + radii * 2, top, bottom))) {
                canvas.drawRoundRect(
                    left - strokeHalf,
                    top + strokeHalf,
                    right + strokeHalf,
                    bottom + strokeHalf,
                    radii, radii,
                    paint
                );
            }
        } else {
            if (canvas.clipRect(left - strokeHalf, MathUtils.clamp(bottom - radii * 2, top, bottom), right + strokeHalf, bottom)) {
                canvas.drawRoundRect(
                    left - strokeHalf,
                    top - strokeHalf,
                    right + strokeHalf,
                    bottom - strokeHalf,
                    radii, radii,
                    paint
                );
            }
        }
        canvas.restore();
    }

    protected boolean inAppKeyboardOptimization;
    public void enableInAppKeyboardOptimization() {
        inAppKeyboardOptimization = true;
    }


    protected float shadowLayerRadius;
    protected float shadowLayerDx;
    protected float shadowLayerDy;
    protected float shadowAlpha = 1.0f;

    public void setShadowParams(float radius, float dx, float dy) {
        shadowLayerRadius = radius;
        shadowLayerDx = dx;
        shadowLayerDy = dy;
    }

    public void setShadowAlpha(float alpha) {
        shadowAlpha = alpha;
    }

    public void setStrokeWidth(float strokeWidthTop, float strokeWidthBottom) {
        boundProps.strokeWidthTop = strokeWidthTop;
        boundProps.strokeWidthBottom = strokeWidthBottom;
    }



    /* Universal */

    protected void drawSource(Canvas canvas, BlurredBackgroundSource source) {
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        if (Color.alpha(backgroundColor) == 255) {
            drawSourceColorImpl(canvas, 0);
            return;
        }

        if (source instanceof BlurredBackgroundSourceColor) {
            drawSourceColor(canvas, (BlurredBackgroundSourceColor) source);
        } else if (source instanceof BlurredBackgroundSourceBitmap) {
            drawSourceBitmap(canvas, (BlurredBackgroundSourceBitmap) source);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof BlurredBackgroundSourceRenderNode) {
            drawSourceRenderNode(canvas, (BlurredBackgroundSourceRenderNode) source);
        } else if (source instanceof BlurredBackgroundSourceWrapped) {
            drawSource(canvas, ((BlurredBackgroundSourceWrapped) source).getSource());
        } else if (source != null) {
            drawSourceAny(canvas, source);
        }
    }

    private final Paint backgroundColorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintStrokeFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint backgroundBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backgroundBitmapFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint liquidGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint liquidGlassRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix bitmapShaderMatrix = new Matrix();
    private @Nullable Bitmap bitmapInShader;
    private @Nullable BitmapShader bitmapShader;

    {
        shadowPaint.setColor(0);
        backgroundBitmapPaint.setFilterBitmap(true);
    }


    private void drawSourceAny(Canvas canvas, BlurredBackgroundSource source) {
        if (alpha == 0 || backdropAlpha == 0) {
            return;
        }

        // The view alpha is applied by the save-layer below, so the fill parts
        // only carry the surface translucency here; multiplying both would fade
        // the glass twice during visibility animations.
        final int backgroundColor = Theme.multAlpha(this.backgroundColor, backdropAlpha);
        if (Color.alpha(shadowColor) > 0 && alpha == 255 && shadowAlpha > 0) {
            shadowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, Theme.multAlpha(shadowColor, shadowAlpha));
            boundProps.drawShadows(canvas, shadowPaint, inAppKeyboardOptimization);
        }

        final float offsetX = sourceOffsetX;
        final float offsetY = sourceOffsetY;
        final float sL = boundProps.boundsWithPadding.left + offsetX;
        final float sT = boundProps.boundsWithPadding.top + offsetY;
        final float sR = boundProps.boundsWithPadding.right + offsetX;
        final float sB = boundProps.boundsWithPadding.bottom + offsetY;

        final boolean needSaveLayer = alpha != 255;
        if (needSaveLayer) {
            canvas.saveLayerAlpha(boundProps.boundsWithPadding.left, boundProps.boundsWithPadding.top,
                    boundProps.boundsWithPadding.right, boundProps.boundsWithPadding.bottom, alpha);
        }

        final int surfaceAlpha = Math.round(255 * backdropAlpha);
        final boolean fadeSource = surfaceAlpha != 255;
        if (fadeSource) {
            canvas.saveLayerAlpha(boundProps.boundsWithPadding.left, boundProps.boundsWithPadding.top,
                    boundProps.boundsWithPadding.right, boundProps.boundsWithPadding.bottom, surfaceAlpha);
        }
        canvas.save();
        canvas.clipPath(boundProps.path);
        canvas.translate(
            boundProps.boundsWithPadding.left,
            boundProps.boundsWithPadding.top
        );
        canvas.translate(-sL, -sT);
        source.draw(canvas, sL, sT, sR, sB);
        canvas.restore();
        if (fadeSource) {
            canvas.restore();
        }

        if (Color.alpha(backgroundColor) > 0) {
            backgroundColorPaint.setColor(backgroundColor);
            boundProps.draw(canvas, backgroundColorPaint);
        }

        drawCrossVersionLiquidGlass(canvas, surfaceAlpha);
        drawStrokeInternalIfNeeded(canvas);

        if (needSaveLayer) {
            canvas.restore();
        }
    }

    private void drawSourceColor(Canvas canvas, BlurredBackgroundSourceColor source) {
        drawSourceColorImpl(canvas, source.getColor());
    }

    private void drawSourceColorImpl(Canvas canvas, int sourceColor) {
        final int effectiveAlpha = Math.round(alpha * backdropAlpha);
        if (effectiveAlpha == 0) {
            return;
        }
        final int fillColor = ColorUtils.compositeColors(this.backgroundColor, sourceColor);
        if (Color.alpha(fillColor) == 0 && Color.alpha(shadowColor) == 0) {
            drawCrossVersionLiquidGlass(canvas, effectiveAlpha);
            return;
        }

        final NinePatchDrawable ninePatchDrawable = checkNinePatchDrawable(fillColor, NaConfig.INSTANCE.getStrokeOnViews().Bool());
        ninePatchDrawable.setBounds(
            boundProps.boundsWithPadding.left - ninePatchDrawablePadding.left,
            boundProps.boundsWithPadding.top - ninePatchDrawablePadding.top,
            boundProps.boundsWithPadding.right + ninePatchDrawablePadding.right,
            boundProps.boundsWithPadding.bottom + ninePatchDrawablePadding.bottom
        );
        ninePatchDrawable.setAlpha(effectiveAlpha);
        ninePatchDrawable.draw(canvas);
        drawCrossVersionLiquidGlass(canvas, effectiveAlpha);
    }

    private void drawSourceBitmap(Canvas canvas, BlurredBackgroundSourceBitmap source) {
        final int effectiveAlpha = Math.round(alpha * backdropAlpha);
        if (effectiveAlpha == 0) {
            return;
        }
        final Bitmap newBitmap = source.getBitmap();
        final Bitmap oldBitmap = bitmapInShader;

        if (newBitmap != oldBitmap) {
            if (newBitmap != null && !newBitmap.isRecycled()) {
                bitmapShader = new BitmapShader(newBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                backgroundBitmapPaint.setShader(bitmapShader);
                bitmapInShader = newBitmap;
            } else {
                bitmapShader = null;
                backgroundBitmapPaint.setShader(null);
                bitmapInShader = null;
            }
        }

        if (Color.alpha(shadowColor) > 0) {
            final NinePatchDrawable ninePatchDrawable = checkNinePatchDrawable(0, false);
            ninePatchDrawable.setBounds(
                boundProps.boundsWithPadding.left - ninePatchDrawablePadding.left,
                boundProps.boundsWithPadding.top - ninePatchDrawablePadding.top,
                boundProps.boundsWithPadding.right + ninePatchDrawablePadding.right,
                boundProps.boundsWithPadding.bottom + ninePatchDrawablePadding.bottom
            );
            ninePatchDrawable.setAlpha(effectiveAlpha);
            ninePatchDrawable.draw(canvas);
        }

        if (bitmapShader != null && newBitmap != null && !newBitmap.isRecycled() && effectiveAlpha > 0) {
            bitmapShaderMatrix.set(source.getMatrix());
            bitmapShaderMatrix.postTranslate(-sourceOffsetX, -sourceOffsetY);
            bitmapShader.setLocalMatrix(bitmapShaderMatrix);
            backgroundBitmapPaint.setAlpha(effectiveAlpha);
            boundProps.draw(canvas, backgroundBitmapPaint);
        }

        final int backgroundColor = Theme.multAlpha(this.backgroundColor, effectiveAlpha / 255f);
        if (Color.alpha(backgroundColor) > 0) {
            backgroundBitmapFill.setColor(backgroundColor);
            boundProps.draw(canvas, backgroundBitmapFill);
        }

        drawCrossVersionLiquidGlass(canvas, effectiveAlpha);
        drawStrokeInternalIfNeeded(canvas);
    }

    /**
     * AGSL is only available on Android 13, but the visual material is not
     * tied to that API. Older devices use the same captured/blurred source and
     * receive this software-composited glass pass: milky tint, diagonal sheen,
     * and a two-sided rim for the thick iOS-style edge.
     */
    private void drawCrossVersionLiquidGlass(Canvas canvas, int effectiveAlpha) {
        if (!isLiquidGlassEffectAllowedByOwner() || !LiteMode.isLiquidGlassEnabled() || effectiveAlpha == 0
                || boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        final Rect bounds = boundProps.boundsWithPadding;
        final boolean dark = Theme.isCurrentThemeDark();
        final float a = effectiveAlpha / 255f;
        canvas.save();
        canvas.clipPath(boundProps.path);

        liquidGlassPaint.setStyle(Paint.Style.FILL);
        liquidGlassPaint.setShader(new LinearGradient(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                dark
                        ? new int[] { Theme.multAlpha(0x38FFFFFF, a), Theme.multAlpha(0x0CFFFFFF, a), Theme.multAlpha(0x18000000, a) }
                        : new int[] { Theme.multAlpha(0x58FFFFFF, a), Theme.multAlpha(0x14FFFFFF, a), Theme.multAlpha(0x10000000, a) },
                new float[] { 0f, 0.44f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawPath(boundProps.path, liquidGlassPaint);
        liquidGlassPaint.setShader(null);

        liquidGlassRimPaint.setStyle(Paint.Style.STROKE);
        liquidGlassRimPaint.setStrokeWidth(Math.max(dpf2(0.7f), 1f));
        liquidGlassRimPaint.setColor(Theme.multAlpha(dark ? 0x58FFFFFF : 0x72FFFFFF, a));
        canvas.drawPath(boundProps.path, liquidGlassRimPaint);

        liquidGlassRimPaint.setStrokeWidth(Math.max(dpf2(0.55f), 1f));
        liquidGlassRimPaint.setColor(Theme.multAlpha(dark ? 0x28000000 : 0x22000000, a));
        canvas.drawPath(boundProps.path, liquidGlassRimPaint);
        canvas.restore();
    }

    protected final void drawCrossVersionLiquidGlassRect(Canvas canvas,
            float left, float top, float right, float bottom, float radius) {
        if (!isLiquidGlassEffectAllowedByOwner() || !LiteMode.isLiquidGlassEnabled() || alpha == 0
                || right <= left || bottom <= top) {
            // LinearGradient throws IllegalArgumentException when its two
            // points coincide; a zero-size surface during first layout
            // must not crash the draw pass.
            return;
        }
        final boolean dark = Theme.isCurrentThemeDark();
        liquidGlassPaint.setStyle(Paint.Style.FILL);
        liquidGlassPaint.setShader(new LinearGradient(
                left, top, right, bottom,
                dark
                        ? new int[] { 0x38FFFFFF, 0x0CFFFFFF, 0x18000000 }
                        : new int[] { 0x58FFFFFF, 0x14FFFFFF, 0x10000000 },
                new float[] { 0f, 0.44f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, liquidGlassPaint);
        liquidGlassPaint.setShader(null);
        liquidGlassRimPaint.setStyle(Paint.Style.STROKE);
        liquidGlassRimPaint.setStrokeWidth(Math.max(dpf2(0.7f), 1f));
        liquidGlassRimPaint.setColor(dark ? 0x58FFFFFF : 0x72FFFFFF);
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, liquidGlassRimPaint);
        liquidGlassRimPaint.setStrokeWidth(Math.max(dpf2(0.55f), 1f));
        liquidGlassRimPaint.setColor(dark ? 0x28000000 : 0x22000000);
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, liquidGlassRimPaint);
    }

    private void drawStrokeInternalIfNeeded(Canvas canvas) {
        if (!NaConfig.INSTANCE.getStrokeOnViews().Bool()) return;
        final int strokeColorTop = Theme.multAlpha(this.strokeColorTop, alpha / 255f);
        final int strokeColorBottom = Theme.multAlpha(this.strokeColorBottom, alpha / 255f);

        if (Color.alpha(strokeColorTop) > 0) {
            paintStrokeFill.setColor(strokeColorTop);
            canvas.drawPath(boundProps.strokePathTop, paintStrokeFill);
        }
        if (Color.alpha(strokeColorBottom) > 0) {
            paintStrokeFill.setColor(strokeColorBottom);
            canvas.drawPath(boundProps.strokePathBottom, paintStrokeFill);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private void drawSourceRenderNode(Canvas canvas, BlurredBackgroundSourceRenderNode source) {
        if (!canvas.isHardwareAccelerated()) {
            drawSource(canvas, source.getFallbackSource());
            return;
        }

        // todo: move from drawableRenderNode
    }

    private final RectF cmpRectF1 = new RectF();
    private final RectF cmpRectF2 = new RectF();
    private void dispatchSourceRelativePositionChange() {
        getPositionRelativeSource(cmpRectF1);
        if (!cmpRectF1.equals(cmpRectF2)) {
            cmpRectF2.set(cmpRectF1);
            onSourceRelativePositionChanged(cmpRectF1);
        }
    }

    @CallSuper
    protected void onSourceRelativePositionChanged(RectF position) {

    }

    public void getPositionRelativeSource(RectF position) {
        position.set(boundProps.boundsWithPadding);
        position.offset(sourceOffsetX, sourceOffsetY);
    }




    /* * */

    //private static final Map<Long, NinePatchDrawable> ninePatchDrawablesPool = new MapMaker()
    //    .weakValues()
    //    .makeMap();

    private final Blur3HashImpl ninePatchHashBuilder = new Blur3HashImpl();
    private final Rect ninePatchDrawablePadding = new Rect();
    private NinePatchDrawable ninePatchDrawable;
    private long ninePatchDrawableHash;
    private Bitmap[] ninePatchRef;

    @NonNull
    private NinePatchDrawable checkNinePatchDrawable(int fillColor, boolean withStroke) {
        ninePatchHashBuilder.start();
        ninePatchHashBuilder.add(fillColor);
        ninePatchHashBuilder.add(shadowColor);
        ninePatchHashBuilder.add(boundProps.radii);
        ninePatchHashBuilder.addF(shadowLayerRadius);
        ninePatchHashBuilder.addF(shadowLayerDx);
        ninePatchHashBuilder.addF(shadowLayerDy);
        ninePatchHashBuilder.add(withStroke);
        if (withStroke) {
            ninePatchHashBuilder.add(strokeColorTop);
            ninePatchHashBuilder.add(strokeColorBottom);
            ninePatchHashBuilder.addF(boundProps.strokeWidthTop);
            ninePatchHashBuilder.addF(boundProps.strokeWidthBottom);
        }

        final long hash = ninePatchHashBuilder.get();

        if (ninePatchDrawable == null || ninePatchDrawableHash != hash) {
            ninePatchDrawableHash = hash;

            final int colorHint = Color.alpha(fillColor) == 255 ? fillColor : NinePatchBuilder.NO_COLOR;

            ninePatchDrawable = NinePatchBuilder.createNinePatch(
                ninePatchRef,
                boundProps.radii, shadowLayerRadius,
                shadowLayerDx, shadowLayerDy,
                colorHint, (canvas, rect, radii1) -> {
                    final Path path = new Path();
                    path.addRoundRect(rect, radii1, Path.Direction.CW);
                    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    if (shadowLayerRadius > 0f) {
                        paint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, shadowColor);
                    }
                    canvas.drawPath(path, paint);
                    if (shadowLayerRadius > 0f) {
                        paint.clearShadowLayer();
                        canvas.drawPath(path, paint);
                    }


                    if (withStroke) {
                        final float[] radii = Arrays.copyOf(boundProps.radii, 8);
                        final boolean radiiAreSame = radiiAreSame(radii);
                        final float radiusMax = Math.min(rect.width(), rect.height()) / 2f;
                        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

                        if (Color.alpha(strokeColorTop) > 0 && radii[0] > 0) {
                            Arrays.fill(tmpRadii, 0);
                            tmpRadii[0] = radii[0]; tmpRadii[1] = radii[1]; tmpRadii[2] = radii[2]; tmpRadii[3] = radii[3];
                            if (radiiAreSame && radii[0] > radiusMax) {
                                tmpRadii[0] = tmpRadii[1] = tmpRadii[2] = tmpRadii[3] = radiusMax;
                            }

                            final Path strokePathTop = new Path();

                            strokePathTop.addRoundRect(
                                    rect.left, rect.top, rect.right,
                                    Math.min(rect.top + Math.max(radii[0], radii[2]), rect.bottom), tmpRadii, Path.Direction.CW);
                            strokePathTop.addRoundRect(
                                    rect.left, rect.top + boundProps.strokeWidthTop, rect.right,
                                    Math.min(rect.top + Math.max(radii[0], radii[2]), rect.bottom), tmpRadii, Path.Direction.CCW);
                            strokePaint.setColor(strokeColorTop);
                            canvas.drawPath(strokePathTop, strokePaint);
                        }

                        if (Color.alpha(strokeColorBottom) > 0 && radii[4] > 0) {
                            Arrays.fill(tmpRadii, 0);
                            tmpRadii[4] = radii[4]; tmpRadii[5] = radii[5]; tmpRadii[6] = radii[6]; tmpRadii[7] = radii[7];
                            if (radiiAreSame && radii[0] > radiusMax) {
                                tmpRadii[4] = tmpRadii[5] = tmpRadii[6] = tmpRadii[7] = radiusMax;
                            }

                            final Path strokePathBottom = new Path();
                            strokePathBottom.addRoundRect(
                                    rect.left, Math.max(rect.bottom - Math.max(radii[4], radii[6]), rect.top),
                                    rect.right, rect.bottom, tmpRadii, Path.Direction.CW);
                            strokePathBottom.addRoundRect(
                                    rect.left, Math.max(rect.bottom - Math.max(radii[4], radii[6]), rect.top),
                                    rect.right, rect.bottom - boundProps.strokeWidthBottom, tmpRadii, Path.Direction.CCW);
                            strokePaint.setColor(strokeColorBottom);
                            canvas.drawPath(strokePathBottom, strokePaint);
                        }
                    }
                }
            );

            ninePatchDrawable.getPadding(ninePatchDrawablePadding);
        }

        return ninePatchDrawable;
    }
}
