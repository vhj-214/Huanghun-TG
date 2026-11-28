package org.telegram.ui.Components.blur3;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;

/**
 * Huanghun iOS 液态水晶玻璃（Liquid Glass）统一色板。
 *
 * <p>整个界面的玻璃外观只在这里调参：所有表面、标题栏、列表卡片、输入框、
 * 弹窗都从这组常量取不透明度，不再各自硬编码 0.85f / 0.76f 之类的实心值。
 * 这样“全站透明”只需要改一处，也不会出现某些页面透明、某些页面还是白板。</p>
 *
 * <p>三条硬约束（防止闪退 / 黑边 / 黑底）：</p>
 * <ol>
 *   <li>任何返回值都不返回纯 {@link Color#TRANSPARENT}（除非调用方明确要求），
 *       玻璃体始终带一点主题色，所以即使下面没有壁纸也不会露出窗口黑底；</li>
 *   <li>模糊源不可用（低端机、关闭模糊、正在重建）时，自动切换到
 *       {@link #fallbackBodyColor} 的不透明兜底，保证文字可读，绝不把白字
 *       直接铺在透明背景上；</li>
 *   <li>所有方法都是纯函数，不持有 View、不注册监听、不抛异常，
 *       可以在任意绘制/测量线程安全调用。</li>
 * </ol>
 */
public final class HuanghunLiquidGlass {

    private HuanghunLiquidGlass() {
    }

    // ---------------------------------------------------------------------
    // 液态水晶玻璃体：极低不透明度，让壁纸与模糊真正透出
    // ---------------------------------------------------------------------

    /** 浅色模式玻璃体不透明度：一层薄乳白，壁纸几乎完全透出。 */
    public static final float BODY_LIGHT = 0.10f;
    /** 深色模式玻璃体不透明度：稍高一点，保证深色壁纸上的文字分离度。 */
    public static final float BODY_DARK = 0.18f;

    /** 液态玻璃主题着色（叠在模糊层之上的乳白高光）。 */
    public static final float TINT_LIGHT = 0.08f;
    public static final float TINT_DARK = 0.12f;

    /**
     * 模糊层整体缩放。1f 是原有的实心磨砂玻璃；0.55f 让模糊快照只提供
     * “磨砂感”而不再盖住清晰壁纸，这是 iOS 液态玻璃的关键手感。
     */
    public static final float BACKDROP = 0.55f;

    /**
     * 没有模糊源时的玻璃体兜底不透明度。仍然半透明（能透出壁纸），
     * 但比 {@link #BODY_LIGHT} 实一些，避免文字直接压在杂乱背景上。
     */
    public static final float FALLBACK_LIGHT = 0.34f;
    public static final float FALLBACK_DARK = 0.42f;

    // ---------------------------------------------------------------------
    // 边缘高光 / 描边：液态水晶的“折射感”全部来自这两道描边
    // ---------------------------------------------------------------------

    /** 顶部高光描边（浅色 / 深色）。 */
    public static final int STROKE_TOP_LIGHT = 0x62FFFFFF;
    public static final int STROKE_TOP_DARK = 0x44FFFFFF;

    /** 底部折射描边（浅色 / 深色）。 */
    public static final int STROKE_BOTTOM_LIGHT = 0x26000000;
    public static final int STROKE_BOTTOM_DARK = 0x2AFFFFFF;

    // ---------------------------------------------------------------------
    // AGSL 液态玻璃着色器的折射 / 高光参数
    //
    // 这 6 个值原来硬编码在 BlurredBackgroundDrawableRenderNode 的 update()
    // 调用处，改一次要翻文件。现在统一放在这里，是“水晶感”的唯一来源：
    //   SPECULAR   边缘镜面高光强度 —— iOS 液态玻璃最明显的特征
    //   DISPERSION 边缘色散（彩虹边），越高越像水晶
    //   FROST      磨砂体厚度，越低越通透
    //   FRESNEL    菲涅尔边缘反射，负责玻璃的“厚度感”
    //   REFLECTION 环境反射
    //   GRAIN      微表面颗粒，防止大面积玻璃过于干净而发假
    // ---------------------------------------------------------------------

    public static final float SPECULAR = 1.55f;
    public static final float DISPERSION = 1.05f;
    public static final float FROST = 0.30f;
    public static final float FRESNEL = 1.35f;
    public static final float REFLECTION = 1.25f;
    public static final float GRAIN = 0.10f;

    // ---------------------------------------------------------------------
    // 开关
    // ---------------------------------------------------------------------

    /** 液态玻璃管线是否启用（用户在设置里开关，低端机默认关闭）。 */
    public static boolean isEnabled() {
        try {
            return LiteMode.isLiquidGlassEnabled();
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static boolean isDark(Theme.ResourcesProvider resourcesProvider) {
        try {
            if (resourcesProvider != null) {
                return resourcesProvider.isDark();
            }
            return Theme.isCurrentThemeDark();
        } catch (Throwable ignore) {
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // 取色
    // ---------------------------------------------------------------------

    /**
     * 全透明表面的玻璃体颜色：主题底色 + 极低不透明度。
     *
     * @param baseColor 该表面原本的不透明主题色（例如 windowBackgroundWhite）
     */
    @ColorInt
    public static int bodyColor(@ColorInt int baseColor, boolean isDark) {
        return Theme.multAlpha(baseColor | 0xFF000000, isDark ? BODY_DARK : BODY_LIGHT);
    }

    /**
     * 没有模糊源时的兜底玻璃体。比 {@link #bodyColor} 实，但仍是半透明，
     * 不会退回纯白或纯黑。
     */
    @ColorInt
    public static int fallbackBodyColor(@ColorInt int baseColor, boolean isDark) {
        return Theme.multAlpha(baseColor | 0xFF000000, isDark ? FALLBACK_DARK : FALLBACK_LIGHT);
    }

    /**
     * 液态玻璃着色层：白色乳光，叠在模糊快照之上形成“水晶”质感。
     */
    @ColorInt
    public static int tintColor(@ColorInt int baseColor, boolean isDark) {
        return Theme.multAlpha(baseColor | 0xFF000000, isDark ? TINT_DARK : TINT_LIGHT);
    }

    /**
     * 决定某个表面该用透明玻璃还是兜底玻璃。
     *
     * @param blurAvailable 模糊源是否可用（{@code SharedConfig.chatBlurEnabled()} 且配置允许）
     */
    @ColorInt
    public static int surfaceColor(@ColorInt int baseColor, boolean isDark, boolean blurAvailable) {
        return blurAvailable ? bodyColor(baseColor, isDark) : fallbackBodyColor(baseColor, isDark);
    }

    /**
     * 列表分组 / 卡片底板用的玻璃色。比标题栏稍实一点点，保证行与行的分隔。
     */
    @ColorInt
    public static int cardColor(@ColorInt int baseColor, boolean isDark) {
        return Theme.multAlpha(baseColor | 0xFF000000, isDark ? 0.16f : 0.09f);
    }

    /**
     * 计算在玻璃表面上仍然可读的遮罩色。用于需要压暗背景的浮层（例如
     * 照片查看器菜单、搜索结果浮层），永不返回全黑。
     */
    @ColorInt
    public static int scrimColor(@ColorInt int baseColor, boolean isDark) {
        final int scrim = ColorUtils.blendARGB(baseColor | 0xFF000000, Color.BLACK, 0.5f);
        return Theme.multAlpha(scrim, isDark ? 0.30f : 0.18f);
    }

    /**
     * 把任意主题色压缩到液态玻璃的不透明度区间。用于旧代码里大片的
     * {@code 0.85f / 0.76f} 实心填充，一次性降到水晶级透明。
     *
     * @param legacyAlpha 原本的不透明度（仅用于判断“原本是否几乎不透明”）
     */
    @ColorInt
    public static int soften(@ColorInt int color, boolean isDark, float legacyAlpha) {
        if (legacyAlpha >= 0.7f) {
            // 原本几乎不透明的表面 → 直接降到玻璃体
            return bodyColor(color, isDark);
        }
        // 原本就是半透明的表面 → 在原基础上再让壁纸多透出一点
        final int alpha = Color.alpha(color);
        if (alpha == 0) {
            return color;
        }
        final float scaled = Math.min(alpha / 255f, isDark ? BODY_DARK * 1.6f : BODY_LIGHT * 1.6f);
        return Theme.multAlpha(color, scaled);
    }
}
