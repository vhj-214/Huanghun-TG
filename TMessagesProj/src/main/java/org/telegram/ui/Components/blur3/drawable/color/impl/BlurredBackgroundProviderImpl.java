package org.telegram.ui.Components.blur3.drawable.color.impl;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.HuanghunLiquidGlass;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;

import tw.nekomimi.nekogram.NekoConfig;

public class BlurredBackgroundProviderImpl {
    /**
     * Opacity of the glass fill used by the chat action bar pills and the
     * chat top panel card (add contact / translate / pinned message...).
     * 0.50 keeps the frosted look while letting half of the sharp wallpaper
     * behind the chat chrome remain visible. Lower it to make the wallpaper
     * stronger, raise it for a more solid panel.
     */
    public static final float CHAT_TOP_GLASS_OPACITY = 0.50f;

    public static BlurredBackgroundProvider mainTabs(Theme.ResourcesProvider resourcesProvider) {
        if (LiteMode.isLiquidGlassEnabled()) {
            return mainNavigationTransparentGlass(resourcesProvider);
        }
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.85f : 0.76f;
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTabs, r);
                return solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0x11000000, 0x06FFFFFF)
            .setStrokeColorBottom(0x20000000, 0x11FFFFFF)
            .setShadowColor(0x20000000, 0x04FFFFFF)
            .setShadowLayer(dpf2(2.667f), 0, dpf2(0.85f))
            .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
            .build();
    }

    public static BlurredBackgroundProvider topPanel(Theme.ResourcesProvider resourcesProvider) {
        if (LiteMode.isLiquidGlassEnabled()) {
            return mainNavigationTransparentGlass(resourcesProvider);
        }
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.85f : 0.76f;
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTopPanel, r);
                return solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0x11000000, 0x06FFFFFF)
            .setStrokeColorBottom(0x20000000, 0x11FFFFFF)
            .setShadowColor(0x20000000, 0x04FFFFFF)
            .setShadowLayer(dpf2(2.667f), 0, dpf2(0.85f))
            .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
            .build();
    }

    /** 液态玻璃主材质：保留壁纸透光，并使用轻微的主题色玻璃体。 */
    private static BlurredBackgroundProvider mainNavigationTransparentGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> 0x00000000)
            .setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
            // No border/shadow box: stroke/shadow colours stay fully
            // transparent. Width keeps its pre-v16 non-zero geometry --
            // literal 0 stroke width is fed to RenderNode stroke paths
            // on the startup frame and is a needless native-crash risk.
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setShadowColor(0, 0)
            .setShadowLayer(0, 0, 0)
            .setStrokeWidth(dpf2(0.7f), dpf2(0.7f))
            .build();
    }

    /** Separate live-source glass surface for each dialog row. */
    public static BlurredBackgroundProvider mainChatRowGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                // Rows sit immediately below the full-width transparent header, search
                // field and folder tabs. An opaque theme fill here makes wallpaper
                // visibility jump at every row edge; use the same transparent base/tint.
                .setBackgroundColor((r, isDark) -> 0x00000000)
                .setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
                // Dialog rows have no card border or shadow box:
                // colours transparent, width keeps pre-v16 geometry
                // (see mainNavigationTransparentGlass).
                .setStrokeColorTop(0, 0)
                .setStrokeColorBottom(0, 0)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(dpf2(0.75f), dpf2(0.6f))
                .build();
    }

    /** Semi-transparent search rows that keep a glass tint even without a wallpaper source. */
    public static BlurredBackgroundProvider mainSearchResultsGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.cardColor(0xFFFFFFFF, isDark))
                .setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
                .setStrokeColorTop(0x62FFFFFF, 0x3CFFFFFF)
                .setStrokeColorBottom(0x26000000, 0x24000000)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(dpf2(0.6f), dpf2(0.6f))
                .build();
    }

    public static BlurredBackgroundProvider mainTabsTransparent(Theme.ResourcesProvider resourcesProvider) {
        return mainNavigationTransparentGlass(resourcesProvider);
    }

    public static BlurredBackgroundProvider mainFoldersTransparent(Theme.ResourcesProvider resourcesProvider) {
        return mainNavigationTransparentGlass(resourcesProvider);
    }

    /**
     * Extra-light transparent glass for page headers that sit over a
     * wallpaper (News, Wallet): no fill, only a faint white tint, so the
     * wallpaper shows through instead of a deep tinted block. Independent
     * of the global liquid-glass flag.
     */
    public static BlurredBackgroundProvider lightHeaderGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> 0x00000000)
            .setLiquidGlassTintColor((r, isDark) -> Theme.multAlpha(0xFFFFFFFF, isDark ? 0.08f : 0.05f))
            .setStrokeColorTop(0x40FFFFFF, 0x2EFFFFFF)
            .setStrokeColorBottom(0x1A000000, 0x1AFFFFFF)
            .setShadowColor(0, 0)
            .setShadowLayer(0, 0, 0)
            .setStrokeWidth(dpf2(0.6f), dpf2(0.6f))
            .build();
    }

    /** Full-width home/archive/forward header uses the same transparent glass as search and tabs. */
    public static BlurredBackgroundProvider mainDialogsHeaderGlass(Theme.ResourcesProvider resourcesProvider) {
        return mainNavigationTransparentGlass(resourcesProvider);
    }

    /** Translucent liquid glass for the in-app emoji/sticker panel. */
    public static BlurredBackgroundProvider chatEmojiPanelGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                // Keep the chat wallpaper visible through the blur, while supplying a
                // small theme-aware fallback tint so the panel never falls back to black.
                // 基色直接用不透明白：Theme.getColor(key_windowBackgroundWhite)
                // 现在是半透明玻璃值，再对它 multAlpha 会二次衰减，
                // 蛋化后着色几乎归零。
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.cardColor(0xFFFFFFFF, isDark))
                .setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
                .setStrokeColorTop(0x42FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x1FFFFFFF, 0x18FFFFFF)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
                .build();
    }

    public static BlurredBackgroundProvider emojiViewButton(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                        Theme.getColor(Theme.key_windowBackgroundWhite, r), isDark,
                        checkBlurEnabled(resourcesProvider)))
                .setStrokeColorTop(0xFFFFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
                .setShadowColor(0x40000000, 0)
                .setShadowLayer(dpf2(11 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
                .build();
    }

    public static BlurredBackgroundProvider counterMini(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = 0.075f;
                    final int colorBg = Color.BLACK;
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0x60FFFFFF, 0x50FFFFFF)
                .setStrokeColorBottom(0x24000000, 0x24000000)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(dpf2(0.43f), dpf2(0.43f))
                .build();
    }

    public static BlurredBackgroundProvider scrimMenuBackground(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            // Keep the captured background visible through the panel. The shader
            // supplies the refraction and reflection; this tint only establishes
            // the milky iOS glass body and adapts to dark mode.
            // 基色用不透明值：这个 key 在 Theme 里已经被降到厚玻璃档，
            // 再乘一次会二次衰减，菜单会淡到看不出边界。
            .setBackgroundColor((r, isDark) ->
                Theme.multAlpha(isDark ? 0xFF1C1C1E : 0xFFFFFFFF, isDark ? 0.34f : 0.26f))
            .setStrokeColorTop(0x72FFFFFF, 0x5AFFFFFF)
            .setStrokeColorBottom(0x22000000, 0x28FFFFFF)
            .setShadowColor(0x52000000, 0x22000000)
            .setShadowLayer(dpf2(10f), 0, dpf2(3f))
            .setStrokeWidth(dpf2(0.8f), dpf2(0.8f))
            .build();
    }

    public static BlurredBackgroundProvider attachMenuSearch(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                        Theme.getColor(Theme.key_windowBackgroundWhite, r), isDark,
                        checkBlurEnabled(resourcesProvider)))
                .setStrokeColorTop(0x17000000, 0x17FFFFFF)
                .setStrokeColorBottom(0x17000000, 0x17FFFFFF)
                .setShadowColor(0x11000000, 0x04FFFFFF)
                .setShadowLayer(dpf2(2), 0, dpf2(1 / 3f))
                .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
                .build();
    }

    public static BlurredBackgroundProvider searchFloatingDate(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> 0x26000000)
                .setStrokeColorTop(0x17000000, 0x17FFFFFF)
                .setStrokeColorBottom(0x17000000, 0x17FFFFFF)
                .setShadowColor(0, 0)
                .setStrokeWidth(1, 1)
                .build();
    }

    public static BlurredBackgroundProvider bottomPanelChatActivity(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                        Theme.getColor(Theme.key_chat_messagePanelBackground, r), isDark,
                        checkBlurEnabled(resourcesProvider)))
                .setStrokeColorTop(0xFFFFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
                .setShadowColor(0x20000000, 0)
                //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
                .build();
    }

    /**
     * Apple (iOS Telegram) basic style material: frosted rounded-capsule
     * glass — milky translucent fill, bright top rim, soft drop shadow.
     * Independent of the global liquid-glass flag (per-surface, like the
     * News/Wallet headers); gated only by the 苹果基础样式 switch.
     */
    public static BlurredBackgroundProvider appleGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                // High-transparency glass: no fill and only a whisper of tint.
                // The blurred backdrop snapshot must also be faded hard —
                // without an explicit backdrop alpha it defaults to 1f when
                // the global liquid-glass flag is off, so the capsule was
                // painted with the full-strength blurred photo/video behind
                // it (the brown opaque top/bottom bars). At 0.20 the sharp
                // wallpaper dominates and only a frosted hint remains; the
                // light rim stroke and soft shadow keep the capsule edge
                // and the text on it readable in both themes.
                .setBackgroundColor((r, isDark) -> 0x00000000)
                .setLiquidGlassTintColor((r, isDark) -> Theme.multAlpha(0xFFFFFFFF, isDark ? 0.03f : 0.04f))
                .setBackdropAlpha(0.20f)
                .setStrokeColorTop(0x66FFFFFF, 0x40FFFFFF)
                .setStrokeColorBottom(0x14000000, 0x12000000)
                .setShadowColor(0x1A000000, 0x33000000)
                .setShadowLayer(dpf2(6f), 0, dpf2(2f))
                .setStrokeWidth(dpf2(0.7f), dpf2(0.7f))
                .build();
    }

    public static boolean isAppleStyleEnabled() {
        try {
            return NekoConfig.huanghunAppleStyle.Bool();
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static BlurredBackgroundProvider topPanelChatActivity(Theme.ResourcesProvider resourcesProvider) {
        if (isAppleStyleEnabled()) {
            return appleGlass(resourcesProvider);
        }
        // Liquid glass: the chat top chrome (title pill, back/phone/menu
        // buttons, pinned-message and translate bars in the top panel) uses
        // the same transparent material as the chat list's folder tabs and
        // the News tabs. The previous chat_topPanelBackground fill at 0.20
        // alpha over a 0.50 backdrop read as a near-opaque blue-grey plate
        // and hid the wallpaper. Glass off keeps the previous surface.
        if (LiteMode.isLiquidGlassEnabled()) {
            return mainNavigationTransparentGlass(resourcesProvider);
        }
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final int colorBg = Theme.getColor(isDark
                            ? Theme.key_actionBarDefault
                            : Theme.key_chat_topPanelBackground, r);
                    if (!checkBlurEnabled(resourcesProvider)) {
                        // Keep the fallback translucent as well. A fully opaque
                        // fallback is the white card seen on devices where the
                        // blur source is unavailable or is still being rebuilt.
                        return Theme.multAlpha(colorBg, 0.14f);
                    }

                    // The previous 0.76/0.85 alpha hid the wallpaper and made
                    // the common header/pinned panel look like a white sheet.
                    // Keep a readable but genuinely translucent liquid-glass
                    // surface for every chat type.
                    final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.20f : 0.16f;
                    return Theme.multAlpha(colorBg, alpha);
                })
                // The blurred snapshot and the milky liquid-glass pass used to
                // be composed at full opacity, so even a low tint looked like a
                // solid panel. Half opacity keeps the frosted character while
                // letting the sharp wallpaper behind the chat header and the
                // "add contact / translate" card clearly show through.
                .setBackdropAlpha(CHAT_TOP_GLASS_OPACITY)
                .setStrokeColorTop(0xFFFFFFFF, 0x20FFFFFF)
                .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
                .setShadowColor(0x20000000, 0)
                //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.55f), dpf2(0.55f))
                .build();
    }

    public static BlurredBackgroundProvider attachMenuActionBar(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                        Theme.getColor(isDark ? Theme.key_windowBackgroundGray : Theme.key_dialogBackgroundGray, r),
                        isDark, checkBlurEnabled(resourcesProvider)))
                .setStrokeColorTop(0xFFFFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
                .setShadowColor(0x20000000, 0)
                //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(1), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider simpleActionBar(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.85f : 0.80f;
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundGray, r);
                final int colorTarget = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                return solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0xFFFFFFFF, 0x20FFFFFF)
            .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
            .setShadowColor(0x16333333, 0)
            .setShadowLayer(dpf2(24 / 3f), 0, dpf2(7f / 3f))
            .setStrokeWidth(dpf2(0.55f), dpf2(0.55f))
            .build();
    }

    public static BlurredBackgroundProvider topPanelChatActivityTags(Theme.ResourcesProvider resourcesProvider) {
        if (LiteMode.isLiquidGlassEnabled()) {
            // Same transparent material as topPanelChatActivity, without the
            // rim/shadow the tags row never had.
            return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> 0x00000000)
                .setLiquidGlassTintColor((r, isDark) -> HuanghunLiquidGlass.tintColor(0xFFFFFFFF, isDark))
                .setStrokeColorTop(0, 0)
                .setStrokeColorBottom(0, 0)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(0, 0)
                .build();
        }
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorBg = Theme.getColor(isDark
                        ? Theme.key_actionBarDefault
                        : Theme.key_chat_topPanelBackground, r);
                if (!checkBlurEnabled(resourcesProvider)) {
                    return Theme.multAlpha(colorBg, 0.14f);
                }

                final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.20f : 0.16f;
                return Theme.multAlpha(colorBg, alpha);
            })
            .setBackdropAlpha(CHAT_TOP_GLASS_OPACITY)
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setShadowColor(0, 0)
            .setShadowLayer(0, 0, 0)
            .setStrokeWidth(0, 0)
            .build();
    }

    /**
     * Search results live above the chat wallpaper.  Do not paint a white/grey
     * scrim here: the search list must use the same transparent glass surface
     * as the rest of the chat chrome, including on devices without blur.
     */
    public static BlurredBackgroundProvider topPanelChatActivitySearchListBg(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                // No black/white tint: the surface must inherit the actual
                // wallpaper/chat colors underneath the blur.
                .setBackgroundColor((r, isDark) -> 0x00000000)
                .setStrokeColorTop(0, 0)
                .setStrokeColorBottom(0, 0)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(0, 0)
                .build();
    }

    public static BlurredBackgroundProvider bulletin(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                    Theme.getColor(Theme.key_undo_background, r), isDark,
                    checkBlurEnabled(resourcesProvider)))
            //.setStrokeColorTop(0xFFFFFFFF, 0x28FFFFFF)
            //.setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
            //.setShadowColor(0x20000000, 0)
            //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
            .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
            .build();
    }

    /** A hint (HintView2): dark in both themes for its white text, an even 1px stroke along the edge and the arrow. */
    public static BlurredBackgroundProvider hint(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.82f : 0.76f;
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = 0xFF282828;
                return isDark ? Theme.multAlpha(0xFF111111, 0.9f) : solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0x33FFFFFF, 0x33FFFFFF)
            .setStrokeColorBottom(0x1AFFFFFF, 0x1AFFFFFF)
            .setShadowColor(0x30333333, 0x30000000)
            .setShadowLayer(dpf2(6f), 0, 0)
            .setStrokeWidth(1, 1)
            .build();
    }

    public static BlurredBackgroundProvider inputFieldDialogActivity(Theme.ResourcesProvider resourcesProvider) {
        return topPanel(resourcesProvider);
    }

    public static BlurredBackgroundProvider inputFieldShareAlert(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> HuanghunLiquidGlass.surfaceColor(
                        Theme.getColor(Theme.key_windowBackgroundWhite, r), isDark,
                        checkBlurEnabled(resourcesProvider)))
                .setStrokeColorTop(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x14FFFFFF, 0x14FFFFFF)
                .setShadowColor(0x20000000, 0)
                .setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(1), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider photoViewer(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = LiteMode.isLiquidGlassEnabled() ? 0.85f : 0.76f;
                    final int colorBg = 0xFF000000;
                    final int colorTarget = 0xFF1A1A1A;
                    return 0; // solveSrcColor(colorBg, colorTarget, alpha);
                })
                .setStrokeColorTop(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x14FFFFFF, 0x14FFFFFF)
                .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider photoViewerMenu(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> 0x2E000000)
                .setStrokeColorTop(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x14FFFFFF, 0x14FFFFFF)
                .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider premiumButton(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) ->
                HuanghunLiquidGlass.surfaceColor(Theme.getColor(Theme.key_dialogBackground, r), isDark,
                        checkBlurEnabled(resourcesProvider)))
            .setStrokeColorTop(0xFFFFFFFF, 0x20FFFFFF)
            .setStrokeColorBottom(0, 0x20FFFFFF)
            .setShadowColor(0x30000000, 0x04FFFFFF)
            .setShadowLayer(dpf2(12 / 3f), 0, dpf2(1 / 3f))
            .setStrokeWidth(dpf2(0.67f), dpf2(0.67f))
            .build();
    }

    public static BlurredBackgroundProvider shadow(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setStrokeColorTop(0, 0x28FFFFFF)
            .setStrokeColorBottom(0, 0x14FFFFFF)
            .setShadowColor(0x30000000, 0x04FFFFFF)
            .setShadowLayer(dpf2(12 / 3f), 0, dpf2(1 / 3f))
            .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
            .build();
    }

    public static int solveSrcColor(int bgColor, int outColor, float alpha) {
        alpha = MathUtils.clamp(alpha, 0, 1);

        // Edge cases
        if (alpha <= 0f) {
            return Color.argb(0, 0, 0, 0);
        }
        if (alpha >= 1f) {
            return Color.argb(255, Color.red(outColor), Color.green(outColor), Color.blue(outColor));
        }

        final int bgR = Color.red(bgColor);
        final int bgG = Color.green(bgColor);
        final int bgB = Color.blue(bgColor);

        final int outR = Color.red(outColor);
        final int outG = Color.green(outColor);
        final int outB = Color.blue(outColor);

        final float invA = 1f - alpha;

        final int srcR = MathUtils.clamp(Math.round((outR - bgR * invA) / alpha), 0, 255);
        final int srcG = MathUtils.clamp(Math.round((outG - bgG * invA) / alpha), 0, 255);
        final int srcB = MathUtils.clamp(Math.round((outB - bgB * invA) / alpha), 0, 255);

        final int a8 = MathUtils.clamp(Math.round(alpha * 255f), 0, 255);

        return Color.argb(a8, srcR, srcG, srcB);
    }

    public static boolean checkBlurEnabled(Theme.ResourcesProvider resourcesProvider) {
        return checkBlurEnabled(UserConfig.selectedAccount, resourcesProvider);
    }

    public static boolean checkBlurEnabled(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        final boolean isLight = !isDark;
        boolean blurEnabled = SharedConfig.chatBlurEnabled();
        if (blurEnabled && isLight) {
            if (MessagesController.getInstance(currentAccount).config.disableBlurInLightTheme.get()) {
                blurEnabled = false;
            }
        }
        if (blurEnabled && isDark) {
            if (MessagesController.getInstance(currentAccount).config.disableBlurInDarkTheme.get()) {
                blurEnabled = false;
            }
        }
        return blurEnabled;
    }
}
