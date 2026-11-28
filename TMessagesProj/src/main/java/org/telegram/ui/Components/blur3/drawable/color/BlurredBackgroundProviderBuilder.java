package org.telegram.ui.Components.blur3.drawable.color;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.os.Build;

import androidx.annotation.ColorInt;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stories.DarkThemeResourceProvider;

public class BlurredBackgroundProviderBuilder implements BlurredBackgroundProvider {
    private final Theme.ResourcesProvider resourcesProvider;

    public BlurredBackgroundProviderBuilder(Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
        setShadowLayer(dpf2(1), 0, dpf2(1 / 3f));
        setStrokeWidth(dpf2(1), dpf2(2 / 3f));
    }

    public interface ColorProvider {
        int getColor(Theme.ResourcesProvider resourcesProvider, boolean isDark);
    }

    private ColorProvider shadowColor;
    private ColorProvider strokeColorTop;
    private ColorProvider strokeColorBottom;
    private ColorProvider backgroundColor;
    private ColorProvider liquidGlassTintColor;
    private float strokeWidthTop, strokeWidthBottom, shadowRadius, shadowDx, shadowDy;
    /**
     * -1 表示调用方没有显式设置过值。此时 {@link #getBackdropAlpha()} 会
     * 使用液态水晶的默认档位，而不是历史遗留的 1f。
     */
    private static final float UNSET_BACKDROP_ALPHA = -1f;
    private float backdropAlpha = UNSET_BACKDROP_ALPHA;

    public BlurredBackgroundProviderBuilder setShadowColor(@ColorInt int light, @ColorInt int dark) {
        shadowColor = create(light, dark);
        return this;
    }

    public BlurredBackgroundProviderBuilder setStrokeColorTop(@ColorInt int light, @ColorInt int dark) {
        strokeColorTop = create(light, dark);
        return this;
    }

    public BlurredBackgroundProviderBuilder setStrokeColorBottom(@ColorInt int light, @ColorInt int dark) {
        strokeColorBottom = create(light, dark);
        return this;
    }

    public BlurredBackgroundProviderBuilder setBackgroundColor(ColorProvider colorProvider) {
        backgroundColor = colorProvider;
        return this;
    }

    public BlurredBackgroundProviderBuilder setLiquidGlassTintColor(ColorProvider colorProvider) {
        liquidGlassTintColor = colorProvider;
        return this;
    }

    /**
     * Scales the opacity of the entire glass fill, including the blurred
     * backdrop and the milky liquid-glass pass. Lower values keep the sharp
     * wallpaper behind the surface visible instead of replacing it with the
     * frosted snapshot.
     */
    public BlurredBackgroundProviderBuilder setBackdropAlpha(float backdropAlpha) {
        this.backdropAlpha = Math.max(0f, Math.min(1f, backdropAlpha));
        return this;
    }

    public BlurredBackgroundProviderBuilder setShadowLayer(float radius, float dx, float dy) {
        shadowRadius = radius;
        shadowDx = dx;
        shadowDy = dy;
        return this;
    }

    public BlurredBackgroundProviderBuilder setStrokeWidth(float top, float bottom) {
        strokeWidthTop = top;
        strokeWidthBottom = bottom;
        return this;
    }



    @Override
    public int getShadowColor() {
        if (useLiquidGlassMaterial()) {
            return Theme.multAlpha(get(shadowColor, 0), 0.32f);
        }
        return get(shadowColor, 0);
    }

    @Override
    public int getBackgroundColor() {
        if (useLiquidGlassMaterial()) {
            // Pass only an explicitly selected low-alpha tint to the shader;
            // keep the live source visible instead of covering it with a panel.
            return get(liquidGlassTintColor, 0);
        }
        if (useLiquidGlassFallbackMaterial()) {
            final int color = get(backgroundColor, 0);
            // Android 12 has the live blur source but not the AGSL refraction
            // effect. Keep the source visible and add only a milky glass veil.
            return color != 0 ? Theme.multAlpha(color, 0.24f)
                : (isDark() ? 0x24000000 : 0x24FFFFFF);
        }
        return get(backgroundColor, 0);
    }

    @Override
    public int getStrokeColorTop() {
        if (useLiquidGlassMaterial()) {
            return 0;
        }
        return get(strokeColorTop, 0);
    }

    @Override
    public int getStrokeColorBottom() {
        if (useLiquidGlassMaterial()) {
            return 0;
        }
        return get(strokeColorBottom, 0);
    }

    @Override
    public float getStrokeWidthTop() {
        return strokeWidthTop;
    }

    @Override
    public float getStrokeWidthBottom() {
        return strokeWidthBottom;
    }

    @Override
    public float getShadowRadius() {
        return shadowRadius;
    }

    @Override
    public float getShadowDx() {
        return shadowDx;
    }

    @Override
    public float getShadowDy() {
        return shadowDy;
    }

    @Override
    public float getBackdropAlpha() {
        if (backdropAlpha >= 0f) {
            return backdropAlpha;
        }
        // Huanghun iOS 液态水晶：默认值不再是 1f。1f 会把模糊快照和乳白玻璃层
        // 完整覆盖在壁纸之上，看起来就是一块实心磨砂白板 —— 这是全站
        // “实心玻璃 / 白底面板”的结构性根源，影响这里 20 多个 provider 和
        // 全仓近百个调用点。液态玻璃开启时统一降到 0.55 档，让清晰壁纸透出来，
        // 只保留磨砂质感；关闭时保持原来的 1f，低端机行为完全不变。
        try {
            if (LiteMode.isLiquidGlassEnabled()) {
                return org.telegram.ui.Components.blur3.HuanghunLiquidGlass.BACKDROP;
            }
        } catch (Throwable ignore) {
        }
        return 1f;
    }

    private static boolean useLiquidGlassMaterial() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && LiteMode.isLiquidGlassEnabled();
    }

    private static boolean useLiquidGlassFallbackMaterial() {
        return !useLiquidGlassMaterial()
            && LiteMode.isLiquidGlassEnabled();
    }


    public BlurredBackgroundProvider build() {
        return this;
    }

    private int get(ColorProvider provider, int defaultValue) {
        return provider != null ? provider.getColor(resourcesProvider, isDark()) : defaultValue;
    }

    private boolean isDark() {
        return resourcesProvider instanceof DarkThemeResourceProvider ||
            resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
    }

    private static ColorProvider create(@ColorInt int colorInLightMode, @ColorInt int colorInDarkMode) {
        return (p, idDark) -> (idDark ? colorInDarkMode : colorInLightMode);
    }
}
