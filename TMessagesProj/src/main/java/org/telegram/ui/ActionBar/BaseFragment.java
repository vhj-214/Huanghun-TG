/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.view.ViewParent;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.SimpleItemAnimator;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.GiftAuctionController;
import org.telegram.messenger.LocationController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.SecretChatHelper;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.utils.LeakDetector;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ArticleViewer;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.StoryViewer;
import tw.nekomimi.nekogram.settings.HuanghunWallpaperLayout;
import org.telegram.ui.bots.BotWebViewAttachedSheet;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;
import org.telegram.utils.glass.GlassEngine;

import java.util.ArrayList;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.CloudStorageHelper;
import tw.nekomimi.nekogram.helpers.UserHelper;
import tw.nekomimi.nekogram.helpers.MessageHelper;
import tw.nekomimi.nekogram.utils.AndroidUtil;
import xyz.nextalone.nagram.NaConfig;
import tw.nekomimi.nekogram.helpers.TypefaceHelper;

public abstract class BaseFragment {
    protected SimpleActionBar simpleActionBar;
    private SimpleActionBarMenuOverlay simpleMenuOverlay;

    @Nullable
    public SimpleActionBarMenuOverlay getSimpleMenuOverlay() {
        final ViewGroup root;
        if (fragmentView instanceof FrameLayout) {
            root = (ViewGroup) fragmentView;
        } else if (simpleActionBar != null && simpleActionBar.getParent() instanceof FrameLayout) {
            root = (ViewGroup) simpleActionBar.getParent();
        } else {
            return null;
        }
        if (simpleMenuOverlay == null || simpleMenuOverlay.getParent() != root) {
            if (simpleMenuOverlay != null) {
                simpleMenuOverlay.close(false);
                AndroidUtilities.removeFromParent(simpleMenuOverlay);
            }
            simpleMenuOverlay = new SimpleActionBarMenuOverlay(root.getContext());
            root.addView(simpleMenuOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return simpleMenuOverlay;
    }


    public boolean isFinished;
    protected boolean finishing;
    public Dialog visibleDialog;
    protected int currentAccount = UserConfig.selectedAccount;

    public View fragmentView;
    protected INavigationLayout parentLayout;
    protected ActionBar actionBar;
    protected boolean inPreviewMode;
    protected boolean inMenuMode;
    protected boolean inBubbleMode;
    protected int classGuid;
    protected Bundle arguments;
    protected boolean hasOwnBackground = false;
    protected boolean isPaused = true;
    protected Dialog parentDialog;
    protected boolean inTransitionAnimation = false;
    protected boolean fragmentBeginToShow;
    private boolean removingFromStack;
    private PreviewDelegate previewDelegate;
    protected Theme.ResourcesProvider resourceProvider;
    private boolean isFullyVisible;
//    public ArrayList<StoryViewer> storyViewerStack;
//    public ArrayList<BotWebViewAttachedSheet> botsStack;
//
    public ArrayList<AttachedSheet> sheetsStack;

    public static interface AttachedSheet {
        public View getWindowView();
        public boolean isShown();
        public void dismiss();
        default void dismiss(boolean tabs) { dismiss(); }
        public void release();

        public boolean isFullyVisible();

        public boolean attachedToParent();

        public boolean onAttachedBackPressed();
        public boolean showDialog(Dialog dialog);

        public void setKeyboardHeightFromParent(int keyboardHeight);

        public boolean isAttachedLightStatusBar();
        public int getNavigationBarColor(int color);

        public void setOnDismissListener(Runnable onDismiss);

        default void setLastVisible(boolean lastVisible) {};

        default public BulletinFactory getBulletinFactory() {
            return null;
        }
    }

    public static interface AttachedSheetWindow {}

    @Nullable
    public StoryViewer getLastStoryViewer() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return null;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i) instanceof StoryViewer && sheetsStack.get(i).isShown()) {
                return (StoryViewer) sheetsStack.get(i);
            }
        }
        return null;
    }

    public AttachedSheet getLastSheet() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return null;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown()) {
                return sheetsStack.get(i);
            }
        }
        return null;
    }

    public boolean hasStoryViewer() {
        return getLastStoryViewer() != null;
    }

    public boolean hasSheet() {
        return sheetsStack != null && !sheetsStack.isEmpty();
    }

    public boolean hasShownSheet() {
        if (!hasSheet()) return false;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasShownFullyVisibleSheet() {
        if (!hasSheet()) return false;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            if (sheetsStack.get(i).isShown() && sheetsStack.get(i).isFullyVisible()) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasSheets(BaseFragment fragment) {
        if (fragment == null) return false;
        if (fragment.hasShownSheet()) return true;
        if (!(fragment.getParentLayout() instanceof ActionBarLayout)) return false;
        final BaseFragment sheetFragment = ((ActionBarLayout) fragment.getParentLayout()).getSheetFragment(false);
        return sheetFragment != null && sheetFragment.hasShownSheet();
    }

    public static boolean hasFullyVisibleSheets(BaseFragment fragment) {
        if (fragment == null) return false;
        if (fragment.hasShownFullyVisibleSheet()) return true;
        if (!(fragment.getParentLayout() instanceof ActionBarLayout)) return false;
        final BaseFragment sheetFragment = ((ActionBarLayout) fragment.getParentLayout()).getSheetFragment(false);
        return sheetFragment != null && sheetFragment.hasShownFullyVisibleSheet();
    }

    public void clearSheets() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return;
        for (int i = sheetsStack.size() - 1; i >= 0; --i) {
            sheetsStack.get(i).dismiss(true);
        }
        sheetsStack.clear();
    }

    public BaseFragment() {
        this(null);
    }

    public BaseFragment(Bundle args) {
        arguments = args;
        classGuid = ConnectionsManager.generateClassGuid();
        if (BuildConfig.DEBUG) {
            LeakDetector.getInstance().add(this);
        }

        Bulletin.addDelegate(this, new Bulletin.Delegate() {
            @Override
            public int getBottomOffset(int tag) {
                return isSupportEdgeToEdge() ? AndroidUtilities.navigationBarHeight : 0;
            }
        });
    }

    public void setCurrentAccount(int account) {
        if (fragmentView != null) {
            throw new IllegalStateException("trying to set current account when fragment UI already created");
        }
        currentAccount = account;
    }

    public boolean hasOwnBackground() {
        return hasOwnBackground;
    }

    public void setHasOwnBackground(boolean hasOwnBackground) {
        this.hasOwnBackground = hasOwnBackground;
    }

    public boolean getFragmentBeginToShow() {
        return fragmentBeginToShow;
    }

    public ActionBar getActionBar() {
        return actionBar;
    }

    public View getFragmentView() {
        return fragmentView;
    }

    public void setFragmentView(View fragmentView) {
        this.fragmentView = fragmentView;
    }

    /**
     * Official simple-glass host: create the screen, then mount its header over the
     * list scrolling under it (BaseFragmentSimpleGlass.setViews) and run onViewCreated.
     * Navigation hosts must call this instead of createView() directly; screens that
     * mount their own header (News/BotProfileWidget via setViews) do not declare a
     * list here, so nothing is mounted twice.
     */
    public View performCreateView(Context context) {
        final View view = createView(context);
        if (view != null && useSimpleActionBar()) {
            final RecyclerListView listViewForGlass = getListViewForSimpleGlass();
            if (listViewForGlass != null && view instanceof FrameLayout) {
                final BaseFragmentSimpleGlass simpleGlass = getBaseSimpleGlass();
                final View header = simpleActionBar != null ? simpleActionBar : actionBar;
                simpleGlass.setViews((FrameLayout) view, listViewForGlass, header, resourceProvider);
                if (useFadeDrawableForActionBar() && header != null) {
                    header.setBackground(simpleGlass.createActionBarFadeDrawable(header));
                }
                BaseFragmentSimpleGlass.setListViewParams(listViewForGlass,
                        simpleActionBar != null && simpleActionBar.getOccupyStatusBar() ? AndroidUtilities.statusBarHeight : 0,
                        bottomInset, ActionBar.getCurrentActionBarHeight(), 0);
            }
        }
        if (view != null) {
            TypefaceHelper.applyToViewTree(view);
            onViewCreated(view);
        }
        return view;
    }

    public View createView(Context context) {
        return null;
    }

    // Simple glass (official): the engine of this screen's glass; subclasses use it directly
    // (WalletActivity adds its scrolled pages, BotProfileWidgetActivity invalidates it).
    protected final GlassEngine glassEngine = new GlassEngine();

    private @Nullable BaseFragmentSimpleGlass simpleGlass;

    /**
     * The simple glass of this screen, created on first use; never null, so callers may
     * dereference it directly (WalletActivity, BotProfileWidgetActivity).
     * Huanghun note: unlike official, Huanghun's ActionBarLayout still calls the public
     * createView() directly (no performCreateView), so nothing here auto-wires
     * getListViewForSimpleGlass()/useFadeDrawableForActionBar() into the created view yet;
     * screens that need the capture call setViews/setCapture on this glass themselves.
     */
    protected BaseFragmentSimpleGlass getBaseSimpleGlass() {
        if (simpleGlass == null) {
            simpleGlass = new BaseFragmentSimpleGlass(glassEngine, () -> getThemedColor(Theme.key_windowBackgroundGray));
        }
        if (fragmentView != null) {
            // onViewCreated is not called by Huanghun's createView path yet; keep the
            // engine rooted at the screen so its invalidation listeners work.
            glassEngine.setRoot(fragmentView);
        }
        return simpleGlass;
    }

    /** The list scrolling under this screen's simple-glass header, if any (official hook). */
    @Nullable
    protected RecyclerListView getListViewForSimpleGlass() {
        return null;
    }

    /** Whether the header gets the simple glass fade drawable (official default). */
    protected boolean useFadeDrawableForActionBar() {
        return true;
    }

    @CallSuper
    protected void onViewCreated(View view) {
        glassEngine.setRoot(view);
    }

    public Bundle getArguments() {
        return arguments;
    }

    public int getCurrentAccount() {
        return currentAccount;
    }

    public int getClassGuid() {
        return classGuid;
    }

    public boolean isSwipeBackEnabled(MotionEvent event) {
        return true;
    }

    public void setInBubbleMode(boolean value) {
        inBubbleMode = value;
    }

    public boolean isInBubbleMode() {
        return inBubbleMode;
    }

    public boolean isInPreviewMode() {
        return inPreviewMode;
    }

    public boolean getInPassivePreviewMode() {
        return parentLayout != null && parentLayout.isInPassivePreviewMode();
    }

    public boolean isActionBarCrossfadeEnabled() {
        if (NaConfig.INSTANCE.getBackAnimationStyle().Int() == ActionBarLayout.BACK_ANIMATION_SPRING) {
            if (getLastStoryViewer() != null && getLastStoryViewer().attachedToParent()) {
                return false;
            }
            return actionBar != null && !actionBar.isActionModeShowed();
        }
        return actionBar != null;
    }

    public INavigationLayout.BackButtonState getBackButtonState() {
        return actionBar != null ? actionBar.getBackButtonState() : null;
    }

    public void setInPreviewMode(boolean value) {
        inPreviewMode = value;
        if (actionBar != null) {
            actionBar.setOccupyStatusBar(!inPreviewMode);
        }
        if (simpleActionBar != null) {
            simpleActionBar.setOccupyStatusBar(!inPreviewMode);
        }
    }

    public void setInMenuMode(boolean value) {
        inMenuMode = value;
    }

    public void onPreviewOpenAnimationEnd() {
    }

    protected boolean hideKeyboardOnShow() {
        return true;
    }

    public void clearViews() {
        glassEngine.clear();
        setSettingsWallpaperViewport(null);
        setSettingsWallpaperObserverRegistered(false);
        if (fragmentView != null) {
            ViewGroup parent = (ViewGroup) fragmentView.getParent();
            if (parent != null) {
                try {
                    onRemoveFromParent();
                    parent.removeViewInLayout(fragmentView);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            fragmentView = null;
        }
        if (actionBar != null) {
            ViewGroup parent = (ViewGroup) actionBar.getParent();
            if (parent != null) {
                try {
                    parent.removeViewInLayout(actionBar);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            actionBar = null;
        }
        if (simpleActionBar != null) {
            AndroidUtilities.removeFromParent(simpleActionBar);
            simpleActionBar = null;
        }
        clearSheets();
        parentLayout = null;
    }

    public void onRemoveFromParent() {
        if (sheetsStack == null || sheetsStack.isEmpty())
            return;
        updateSheetsVisibility();
    }

    public void setParentFragment(BaseFragment fragment) {
        setParentLayout(fragment.parentLayout);
        fragmentView = performCreateView(parentLayout.getView().getContext());
        if (NekoConfig.disableVibration.Bool()) {
            AndroidUtil.disableHapticFeedback(fragmentView);
        }
    }

    public void setParentLayout(INavigationLayout layout) {
        if (parentLayout != layout) {
            setSettingsWallpaperViewport(null);
            setSettingsWallpaperObserverRegistered(false);
            parentLayout = layout;
            inBubbleMode = parentLayout != null && parentLayout.isInBubbleMode();
            if (fragmentView != null) {
                ViewGroup parent = (ViewGroup) fragmentView.getParent();
                if (parent != null) {
                    try {
                        onRemoveFromParent();
                        parent.removeViewInLayout(fragmentView);
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                }
                if (parentLayout != null && parentLayout.getView().getContext() != fragmentView.getContext()) {
                    fragmentView = null;
                    clearSheets();
                }
            }
            if (actionBar != null) {
                boolean differentParent = parentLayout != null && parentLayout.getView().getContext() != actionBar.getContext();
                if (actionBar.shouldAddToContainer() || differentParent) {
                    ViewGroup parent = (ViewGroup) actionBar.getParent();
                    if (parent != null) {
                        try {
                            parent.removeViewInLayout(actionBar);
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                }
                if (differentParent) {
                    actionBar = null;
                }
            }
            if (simpleActionBar != null && parentLayout != null && parentLayout.getView().getContext() != simpleActionBar.getContext()) {
                AndroidUtilities.removeFromParent(simpleActionBar);
                simpleActionBar = null;
            }
            if (parentLayout != null && useSimpleActionBar()) {
                if (simpleActionBar == null) {
                    simpleActionBar = createSimpleActionBar(parentLayout.getView().getContext());
                    simpleActionBar.setMenuOverlayProvider(this::getSimpleMenuOverlay);
                }
            } else if (parentLayout != null && actionBar == null) {
                actionBar = createActionBar(parentLayout.getView().getContext());
                if (actionBar != null) {
                    actionBar.parentFragment = this;
                }
            }
        }
    }

    public ActionBar createActionBar(Context context) {
        ActionBar actionBar = new ActionBar(context, getResourceProvider());
        actionBar.setBackgroundColor(getThemedColor(Theme.key_actionBarDefault));
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_actionBarDefaultSelector), false);
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_actionBarActionModeDefaultSelector), true);
        actionBar.setItemsColor(getThemedColor(Theme.key_actionBarDefaultIcon), false);
        actionBar.setItemsColor(getThemedColor(Theme.key_actionBarActionModeDefaultIcon), true);
        if (inPreviewMode || inBubbleMode || parentLayout != null && parentLayout.isLayersLayout()) {
            actionBar.setOccupyStatusBar(false);
        }
        return actionBar;
    }

    public SimpleActionBar createSimpleActionBar(Context context) {
        final SimpleActionBar simpleActionBar = new SimpleActionBar(context, getResourceProvider());
        if (inPreviewMode || inBubbleMode || parentLayout != null && parentLayout.isLayersLayout()) {
            simpleActionBar.setOccupyStatusBar(false);
        }
        return simpleActionBar;
    }

    @Nullable
    public SimpleActionBar getSimpleActionBar() {
        return simpleActionBar;
    }

    public void movePreviewFragment(float dy) {
        parentLayout.movePreviewFragment(dy);
    }

    public void finishPreviewFragment() {
        if (parentLayout != null) {
            parentLayout.finishPreviewFragment();
        }
    }

    public void finishFragment() {
        if (parentDialog != null) {
            parentDialog.dismiss();
            return;
        }
        if (inPreviewMode && previewDelegate != null) {
            previewDelegate.finishFragment();
        } else {
            finishFragment(true);
        }
    }

    public void setFinishing(boolean finishing) {
        this.finishing = finishing;
    }

    public boolean finishFragment(boolean animated) {
        if (isFinished || parentLayout == null) {
            return false;
        }
        finishing = true;
        parentLayout.closeLastFragment(animated);
        return true;
    }

    public void removeSelfFromStack() {
        removeSelfFromStack(false);
    }

    public void removeSelfFromStack(boolean immediate) {
        if (isFinished || parentLayout == null) {
            return;
        }
        if (parentDialog != null) {
            parentDialog.dismiss();
            return;
        }
        parentLayout.removeFragmentFromStack(this, immediate);
    }

    public boolean allowFinishFragmentInsteadOfRemoveFromStack() {
        return true;
    }

    protected boolean isFinishing() {
        return finishing;
    }

    public boolean onFragmentCreate() {
        return true;
    }

    @CallSuper
    public void onFragmentDestroy() {
        setSettingsWallpaperViewport(null);
        setSettingsWallpaperObserverRegistered(false);
        getConnectionsManager().cancelRequestsForGuid(classGuid);
        getMessagesStorage().cancelTasksForGuid(classGuid);
        isFinished = true;
        if (actionBar != null) {
            actionBar.setEnabled(false);
        }

        if (hasForceLightStatusBar() && !AndroidUtilities.isTablet() && getParentLayout().getLastFragment() == this && getParentActivity() != null && !finishing) {
            AndroidUtilities.setLightStatusBar(getParentActivity(), ColorUtils.calculateLuminance(Theme.getColor(Theme.key_actionBarDefault)) > 0.7f);
        }

        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                AttachedSheet sheet = sheetsStack.get(i);
                sheet.setLastVisible(false);
                sheet.dismiss(true);
                sheetsStack.remove(i);
            }
        }
    }

    public boolean needDelayOpenAnimation() {
        return false;
    }

    protected void resumeDelayedFragmentAnimation() {
        if (parentLayout != null) {
            parentLayout.resumeDelayedFragmentAnimation();
        }
    }

    public void onUserLeaveHint() {}

    @CallSuper
    public void onResume() {
        isPaused = false;
        // A previous visit may have exhausted the wallpaper retries while
        // the wallpaper was still loading; re-entering the same fragment
        // instance must get a fresh retry budget instead of keeping the
        // opaque fallback background for the whole visit.
        wallpaperApplyAttempt = 0;
        applySettingsGlassWallpaper();
        if (actionBar != null) {
            actionBar.onResume();
        }
        if (getLastStoryViewer() != null) {
            getLastStoryViewer().onResume();
            getLastStoryViewer().updatePlayingMode();
        }
    }

    /** Apply the settings wallpaper consistently to legacy settings fragments. */
    private void applySettingsGlassWallpaper() {
        if (fragmentView == null
                || fragmentView instanceof org.telegram.ui.Components.LoginBackgroundLayout
                || fragmentView instanceof HuanghunWallpaperLayout) {
            // Pages that own a wallpaper-backed root (login, NekoX settings, Huanghun
            // feature screens) paint the wallpaper themselves, including the area
            // behind the action bar. Applying the legacy surface on top would only
            // add a second, misaligned wallpaper layer.
            return;
        }
        final String name = getClass().getName();
        boolean huanghunServiceScreen = name.equals("com.Huanghun.HuanghunServiceActivity")
                || name.equals("com.Huanghun.HuanghunDeviceDetailsActivity");
        if ((!name.startsWith("org.telegram.ui.") && !huanghunServiceScreen) || name.equals("org.telegram.ui.SettingsActivity")) return;
        final String simpleName = name.substring(name.lastIndexOf('.') + 1);
        // This covers the complete Settings -> Chat through Power Saving
        // navigation chain, including child screens opened from those entries.
        final boolean namedGlassPage = simpleName.contains("Settings") || simpleName.contains("Privacy")
                || simpleName.contains("Stickers") || simpleName.contains("Theme")
                || simpleName.contains("Sessions") || simpleName.contains("LanguageSelect")
                || simpleName.contains("Passcode") || simpleName.contains("Passkeys")
                || simpleName.contains("TwoStepVerification") || simpleName.contains("DataAutoDownload")
                || simpleName.contains("DataUsage") || simpleName.contains("Notifications")
                || simpleName.contains("ArchiveSettings") || simpleName.contains("Cache")
                || simpleName.contains("Filter") || simpleName.contains("Proxy")
                || simpleName.contains("QuickReplies") || simpleName.contains("SaveToGallery")
                || simpleName.contains("LiteMode") || simpleName.contains("AutoDeleteMessages")
                || simpleName.contains("WallpapersList") || simpleName.contains("PeerColor")
                || simpleName.contains("Reactions") || simpleName.contains("PinnedReactions")
                || simpleName.contains("Logout")
                || simpleName.contains("HuanghunService") || simpleName.contains("HuanghunDeviceDetails");
        // Huanghun iOS 液态水晶：不再只靠类名白名单。
        // 液态玻璃开关打开时，任何“还没有自己背景”（透明底）或仍是白底/灰底的
        // 页面都纳入玻璃化；开关关闭时完全回到原来的白名单行为，便于回退。
        if (!namedGlassPage
                && !(org.telegram.ui.Components.blur3.HuanghunLiquidGlass.isEnabled()
                        && needsLiquidGlassSurface(fragmentView))) return;
        // 已经有自己玻璃标题栏的页面（聊天、主界面、话题、统计等）由各自的
        // setupGlass / setDrawBlurBackground 处理。再在这里铺一层壁纸切片
        // 只会重复绘制壁纸，表现为标题栏错位和滚动闪烁。
        if (actionBar != null && actionBar.hasOwnGlassSurface()) return;

        setSettingsWallpaperObserverRegistered(true);
        // Never wait for the wallpaper worker on the UI thread. Keep the native
        // background until it is ready, including on unusually slow devices.
        final Drawable cachedWallpaper = Theme.getCachedWallpaperNonBlocking();
        if (cachedWallpaper == null) {
            // Wallpaper still loading (cold start, reconnect backlog, theme
            // queue busy): install the translucent section renderer and
            // clear opaque cell fills right away so the page does not sit
            // as solid beige/gray with white cards while waiting, then keep
            // retrying well past the old 4 x 220ms budget, which slow
            // wallpaper loads regularly outlived. The didSetNewWallpapper
            // observer above remains the primary wake-up; this retry only
            // covers wallpaper becoming available without that notification.
            applyTransparentSettingsSections(fragmentView);
            clearOpaqueSettingsFills(fragmentView);
            if (wallpaperApplyAttempt == 0) {
                // If the startup wallpaper load never ran or failed, nothing
                // would ever post didSetNewWallpapper and the retry below
                // would poll a permanently empty cache. Kick the async load
                // once per resume; it is a no-op once a wallpaper exists.
                try {
                    Theme.loadWallpaper(true);
                } catch (Throwable error) {
                    FileLog.e(error);
                }
            }
            if (wallpaperApplyAttempt < 40) {
                wallpaperApplyAttempt++;
                final View retryTarget = fragmentView;
                retryTarget.postDelayed(() -> {
                    if (fragmentView == retryTarget && !isPaused && !isFinished) {
                        applySettingsGlassWallpaper();
                    }
                }, 250);
            }
            return;
        }
        wallpaperApplyAttempt = 0;

        // Both surfaces normally share the same page container. Use that moving
        // container as the viewport: measuring against the stationary navigation
        // layout would include the transient horizontal offset during transitions.
        // A hardware display list can otherwise keep the cropped first frame after
        // the transition, leaving an uncovered strip at the edge of the action bar.
        View wallpaperViewport = findSettingsWallpaperViewport();
        setSettingsWallpaperViewport(wallpaperViewport);
        final int scrim = Theme.isCurrentThemeDark() ? 0x1F000000 : 0x14FFFFFF;
        boolean rootWallpaperMatches = isWallpaperViewportDrawable(fragmentView.getBackground(), cachedWallpaper, fragmentView, wallpaperViewport);
        boolean actionBarWallpaperMatches = false;
        if (actionBar != null) {
            Drawable currentActionBarBackground = actionBar.getBackground();
            if (currentActionBarBackground instanceof LayerDrawable) {
                LayerDrawable layers = (LayerDrawable) currentActionBarBackground;
                actionBarWallpaperMatches = layers.getNumberOfLayers() >= 2
                        && isWallpaperViewportDrawable(layers.getDrawable(0), cachedWallpaper, actionBar, wallpaperViewport)
                        && layers.getDrawable(1) instanceof ColorDrawable
                        && ((ColorDrawable) layers.getDrawable(1)).getColor() == scrim;
            }
        }
        if (!rootWallpaperMatches) {
            Drawable rootWallpaper = createWallpaperViewportDrawable(cachedWallpaper, fragmentView, wallpaperViewport);
            if (rootWallpaper == null) {
                rootWallpaper = cloneWallpaperForView(cachedWallpaper, fragmentView);
            }
            if (rootWallpaper == null) {
                rootWallpaper = cachedWallpaper;
            }
            fragmentView.setBackground(rootWallpaper);
        }
        glassWallpaperRoots.put(fragmentView, Boolean.TRUE);
        if (actionBar != null) {
            glassWallpaperRoots.put(actionBar, Boolean.TRUE);
        }
        // Motion wallpapers are shared by Theme and cannot be cloned. Rebind the
        // animation owner on resume even when both viewport wrappers were reused.
        if (cachedWallpaper instanceof org.telegram.ui.Components.MotionBackgroundDrawable) {
            bindWallpaperAnimation(cachedWallpaper, wallpaperViewport);
        }
        if (getParentActivity() != null && getParentActivity().getWindow() != null) {
            getParentActivity().getWindow().setStatusBarColor(Color.TRANSPARENT);
        }
        if (actionBar != null) {
            actionBar.disableAdaptiveBackground();
            if (!actionBarWallpaperMatches) {
                Drawable actionBarWallpaper = createWallpaperViewportDrawable(cachedWallpaper, actionBar, wallpaperViewport);
                if (actionBarWallpaper != null) {
                    actionBar.setWallpaperBackground(new LayerDrawable(new Drawable[]{
                            actionBarWallpaper,
                            new ColorDrawable(scrim)
                    }));
                } else {
                    actionBar.setBackgroundColor(getThemedColor(Theme.key_actionBarDefault));
                }
            }
            actionBar.setCastShadows(false);
        }
        applyTransparentSettingsSections(fragmentView);
        clearOpaqueSettingsFills(fragmentView);
        // Native settings lists may bind their first cells after onResume().
        // Perform one cleanup after that initial layout, but never mutate
        // backgrounds from a per-frame drawing callback: doing so races
        // RecyclerView/blurred wallpaper rendering and briefly exposes the
        // window black fallback on every scroll frame.
        final View targetView = fragmentView;
        targetView.post(() -> {
            if (fragmentView == targetView && !isPaused && !isFinished && targetView.getParent() != null) {
                clearOpaqueSettingsFills(targetView);
            }
        });
    }

    protected final boolean refreshSettingsGlassWallpaper() {
        Drawable oldRootBackground = fragmentView != null ? fragmentView.getBackground() : null;
        Drawable oldActionBarBackground = actionBar != null ? actionBar.getBackground() : null;
        applySettingsGlassWallpaper();
        return fragmentView != null && oldRootBackground != fragmentView.getBackground()
                || actionBar != null && oldActionBarBackground != actionBar.getBackground();
    }

    private int wallpaperApplyAttempt;
    private View settingsWallpaperViewport;
    private boolean settingsWallpaperObserverRegistered;
    private final NotificationCenter.NotificationCenterDelegate settingsWallpaperObserver = (id, account, args) ->
            AndroidUtilities.runOnUIThread(() -> {
                if (!isPaused && !isFinished && fragmentView != null) {
                    applySettingsGlassWallpaper();
                    invalidateSettingsWallpaper();
                }
            });
    private final View.OnLayoutChangeListener settingsWallpaperLayoutListener = (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
            invalidateSettingsWallpaper();
        }
    };

    private void setSettingsWallpaperObserverRegistered(boolean registered) {
        if (settingsWallpaperObserverRegistered == registered) {
            return;
        }
        settingsWallpaperObserverRegistered = registered;
        if (registered) {
            NotificationCenter.getGlobalInstance().addObserver(settingsWallpaperObserver, NotificationCenter.didSetNewWallpapper);
        } else {
            NotificationCenter.getGlobalInstance().removeObserver(settingsWallpaperObserver, NotificationCenter.didSetNewWallpapper);
        }
    }

    private View findSettingsWallpaperViewport() {
        if (actionBar == null) {
            ViewParent parent = fragmentView.getParent();
            if (parent instanceof View) {
                return (View) parent;
            }
        } else {
            // The action bar is usually a sibling, but some settings pages put
            // it inside the fragment. Find their nearest shared view in both cases.
            for (View candidate = fragmentView; candidate != null; ) {
                for (View current = actionBar; current != null; ) {
                    if (candidate == current) {
                        return candidate;
                    }
                    ViewParent parent = current.getParent();
                    current = parent instanceof View ? (View) parent : null;
                }
                ViewParent parent = candidate.getParent();
                candidate = parent instanceof View ? (View) parent : null;
            }
        }
        if (parentLayout != null && parentLayout.getView() != null) {
            return parentLayout.getView();
        }
        View root = fragmentView.getRootView();
        return root != null ? root : fragmentView;
    }

    private void setSettingsWallpaperViewport(@Nullable View viewport) {
        if (settingsWallpaperViewport == viewport) {
            return;
        }
        if (settingsWallpaperViewport != null) {
            settingsWallpaperViewport.removeOnLayoutChangeListener(settingsWallpaperLayoutListener);
        }
        settingsWallpaperViewport = viewport;
        if (viewport != null) {
            viewport.addOnLayoutChangeListener(settingsWallpaperLayoutListener);
        }
    }

    /** Re-record wallpaper surfaces after window resizing or a navigation transition. */
    void invalidateSettingsWallpaper() {
        if (fragmentView == null || !(glassWallpaperRoots.containsKey(fragmentView)
                || fragmentView instanceof HuanghunWallpaperLayout)) {
            return;
        }
        if (fragmentView instanceof HuanghunWallpaperLayout) {
            HuanghunWallpaperLayout wallpaperLayout = (HuanghunWallpaperLayout) fragmentView;
            wallpaperLayout.invalidateBackground();
            wallpaperLayout.invalidateBlur();
        }
        fragmentView.invalidate();
        if (actionBar != null) {
            actionBar.invalidate();
        }
    }

    /** Roots that paint the settings wallpaper themselves; theme refreshes must not repaint them. */
    private static final java.util.WeakHashMap<View, Boolean> glassWallpaperRoots = new java.util.WeakHashMap<>();
    /** Recycler lists that already received the glass section renderer and child cleanup. */
    private static final java.util.WeakHashMap<View, Boolean> glassSettingsLists = new java.util.WeakHashMap<>();

    public static boolean isInGlassPage(@Nullable View view) {
        View current = view;
        while (current != null) {
            if (glassWallpaperRoots.containsKey(current)) {
                return true;
            }
            final ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    /**
     * 页面根视图是否还是“白底 / 黑底”：背景是主题 surface 的不透明纯色。
     *
     * <p>这类页面正是需要换成 iOS 液态水晶玻璃的页面。判断只读背景，不改任何
     * 状态；任何异常都按“不是纯色”处理，因此不会因为某个自定义 Drawable
     * 抛错而影响页面打开。</p>
     */
    private boolean needsLiquidGlassSurface(@Nullable View view) {
        if (view == null) {
            return false;
        }
        final Drawable background;
        try {
            background = view.getBackground();
        } catch (Throwable error) {
            FileLog.e(error);
            return false;
        }
        if (!(background instanceof ColorDrawable)) {
            // 自绘背景（聊天壁纸、相册、画布）不碰，避免重复铺层和错位。
            return false;
        }
        final int color;
        try {
            color = ((ColorDrawable) background).getColor();
        } catch (Throwable error) {
            FileLog.e(error);
            return false;
        }
        // 透明底说明这个页面还没有自己的底 —— ActionBarLayout 现在给页面铺的
        // 就是 Color.TRANSPARENT，这类页面正是需要壁纸的那一类。
        // 半透明底则说明已经有玻璃层，保持原样。
        if (Color.alpha(color) == 0) {
            return true;
        }
        if (Color.alpha(color) < 254) {
            return false;
        }
        // 仍然是白底 / 灰底的页面：正是用户看到“一整片白”的地方。
        return sameRgb(color, Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()))
                || sameRgb(color, Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider()));
    }

    private static boolean sameRgb(int a, int b) {
        return Color.red(a) == Color.red(b)
                && Color.green(a) == Color.green(b)
                && Color.blue(a) == Color.blue(b);
    }
    @Nullable
    private Drawable cloneWallpaperForView(@NonNull Drawable source, @NonNull View target) {
        Drawable.ConstantState constantState = source.getConstantState();
        if (constantState == null) {
            return null;
        }
        try {
            return constantState.newDrawable(target.getResources()).mutate();
        } catch (Throwable error) {
            FileLog.e(error);
            return null;
        }
    }

    @Nullable
    private Drawable createWallpaperViewportDrawable(@NonNull Drawable source, @NonNull View target, @NonNull View viewport) {
        Drawable wallpaper = cloneWallpaperForView(source, target);
        if (wallpaper == null) {
            wallpaper = source;
        }
        bindWallpaperAnimation(wallpaper, viewport);
        return new WallpaperViewportDrawable(wallpaper, source, target, viewport);
    }

    private void bindWallpaperAnimation(@NonNull Drawable wallpaper, @NonNull View viewport) {
        // LayoutContainer instances are swapped/reused during navigation. Keep the
        // shared motion drawable's callback on the stable navigation layout instead
        // of leaving it attached to a hidden, recycled page container.
        View owner = parentLayout != null && parentLayout.getView() != null ? parentLayout.getView() : viewport;
        wallpaper.setCallback(owner);
        if (wallpaper instanceof org.telegram.ui.Components.MotionBackgroundDrawable) {
            ((org.telegram.ui.Components.MotionBackgroundDrawable) wallpaper).setParentView(owner);
        }
    }

    private boolean isWallpaperViewportDrawable(@Nullable Drawable drawable, @NonNull Drawable source, @NonNull View target, @NonNull View viewport) {
        if (!(drawable instanceof WallpaperViewportDrawable)) {
            return false;
        }
        WallpaperViewportDrawable wallpaper = (WallpaperViewportDrawable) drawable;
        return wallpaper.source == source && wallpaper.target == target && wallpaper.viewport == viewport;
    }

    /** Draw one clipped part of a wallpaper against a shared full-page coordinate system. */
    private static final class WallpaperViewportDrawable extends Drawable {
        private final Drawable wallpaper;
        private final Drawable source;
        private final View target;
        private final View viewport;

        private WallpaperViewportDrawable(Drawable wallpaper, Drawable source, View target, View viewport) {
            this.wallpaper = wallpaper;
            this.source = source;
            this.target = target;
            this.viewport = viewport;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect bounds = getBounds();
            if (bounds.isEmpty()) {
                return;
            }
            int width = viewport.getWidth();
            int height = viewport.getHeight();
            if (width <= 0) {
                width = Math.max(target.getWidth(), bounds.width());
            }
            if (height <= 0) {
                height = Math.max(target.getHeight(), bounds.height());
            }

            Matrix targetToViewport = new Matrix();
            target.transformMatrixToGlobal(targetToViewport);
            viewport.transformMatrixToLocal(targetToViewport);
            float[] targetOrigin = {0, 0};
            targetToViewport.mapPoints(targetOrigin);
            final Rect previousBounds = wallpaper.copyBounds();
            final int saveCount = canvas.save();
            try {
                // Motion wallpapers do not consistently honor a non-zero bounds
                // origin. Translate the canvas instead, so bitmap, gradient and
                // motion drawables all use the same full-viewport coordinates.
                canvas.translate(bounds.left - targetOrigin[0], bounds.top - targetOrigin[1]);
                wallpaper.setBounds(0, 0, width, height);
                wallpaper.draw(canvas);
            } finally {
                canvas.restoreToCount(saveCount);
                wallpaper.setBounds(previousBounds);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            wallpaper.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            wallpaper.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Replace the legacy opaque white section renderer only on wallpaper-backed settings pages. */
    private void applyTransparentSettingsSections(View view) {
        if (view instanceof WebView) {
            return;
        }
        if (view instanceof RecyclerListView) {
            RecyclerListView listView = (RecyclerListView) view;
            if (!glassSettingsLists.containsKey(listView)) {
                glassSettingsLists.put(listView, Boolean.TRUE);
                // Cells are recycled and rebound while scrolling; a one-shot cleanup in
                // onResume leaves every newly bound white cell visible.
                listView.addOnChildAttachStateChangeListener(new RecyclerListView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(@NonNull View child) {
                        clearOpaqueSettingsFills(child);
                    }

                    @Override
                    public void onChildViewDetachedFromWindow(@NonNull View child) {
                    }
                });
            }
            // Wallpaper-backed glass rows are translucent. RecyclerView's default
            // change cross-fade draws old and new holders over one another, which
            // appears as ghosted text and panels during async refreshes.
            if (listView.getItemAnimator() instanceof SimpleItemAnimator) {
                ((SimpleItemAnimator) listView.getItemAnimator()).setSupportsChangeAnimations(false);
            }
            final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            listView.setSections(
                    sectionView -> !(sectionView instanceof org.telegram.ui.Cells.ShadowSectionCell),
                    AndroidUtilities.dp(12),
                    AndroidUtilities.dp(16),
                    (canvas, rect, topRadius, bottomRadius, alpha) -> {
                        int baseColor = Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider());
                        boolean darkSurface = ColorUtils.calculateLuminance(baseColor) < 0.5f;
                        int glassAlpha = Math.round((darkSurface ? 0x26 : 0x20) * alpha);
                        glassPaint.setColor(ColorUtils.setAlphaComponent(baseColor, glassAlpha));
                        float radius = Math.max(topRadius, bottomRadius);
                        canvas.drawRoundRect(rect, radius, radius, glassPaint);
                    },
                    false
            );
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyTransparentSettingsSections(group.getChildAt(i));
            }
        }
    }

    private void clearOpaqueSettingsFills(View view) {
        // WebView owns an internal rendering hierarchy; its page background is
        // controlled by the HTML/CSS and must not be rewritten recursively.
        if (view instanceof WebView) {
            return;
        }
        if (view != fragmentView && view.getBackground() instanceof ColorDrawable) {
            final int color = ((ColorDrawable) view.getBackground()).getColor();
            // 液态水晶开启后，这两个根背景 key 返回的是半透明玻璃色，而 View 上
            // 残留的仍然是旧的不透明纯白/纯灰。直接比较 ARGB 永远不相等，
            // 白底就清不掉；按 RGB 比较才能把白底、灰底真的刷成透明。
            if (sameRgb(color, Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()))
                    || sameRgb(color, Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider()))) {
                view.setBackgroundColor(Color.TRANSPARENT);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearOpaqueSettingsFills(group.getChildAt(i));
            }
        }
    }

    @CallSuper
    public void onPause() {
        setSettingsWallpaperViewport(null);
        setSettingsWallpaperObserverRegistered(false);
        if (actionBar != null) {
            actionBar.onPause();
        }
        isPaused = true;
        try {
            if (visibleDialog != null && visibleDialog.isShowing() && dismissDialogOnPause(visibleDialog)) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (getLastStoryViewer() != null) {
            getLastStoryViewer().onPause();
            getLastStoryViewer().updatePlayingMode();
        }
    }

    public void setPaused(boolean paused) {
        if (isPaused == paused) {
            return;
        }

        if (paused) {
            onPause();
        } else {
            onResume();
        }
    }

    public boolean isPaused() {
        return isPaused;
    }

    public BaseFragment getFragmentForAlert(int offset) {
        if (parentLayout == null || parentLayout.getFragmentStack().size() <= 1 + offset) {
            return this;
        }
        return parentLayout.getFragmentStack().get(parentLayout.getFragmentStack().size() - 2 - offset);
    }

    public void onConfigurationChanged(android.content.res.Configuration newConfig) {

    }

    public boolean onBackPressed(boolean invoked) {
        if (hasShownSheet()) {
            if (invoked) closeSheet();
            return false;
        }
        return true;
    }

    public boolean closeSheet() {
        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                if (sheetsStack.get(i).isShown()) {
                    return sheetsStack.get(i).onAttachedBackPressed();
                }
            }
        }
        return false;
    }

    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {

    }

    public void onRequestPermissionsResultFragment(int requestCode, String[] permissions, int[] grantResults) {

    }

    public void saveSelfArgs(Bundle args) {

    }

    public void restoreSelfArgs(Bundle args) {

    }

    public boolean isLastFragment() {
        return parentLayout != null && parentLayout.getLastFragment() == this;
    }

    public INavigationLayout getParentLayout() {
        return parentLayout;
    }

    public FrameLayout getLayoutContainer() {
        if (fragmentView != null) {
            final ViewParent parent = fragmentView.getParent();
            if (parent instanceof FrameLayout) {
                return (FrameLayout) parent;
            }
        }
        return null;
    }

    public FrameLayout getBulletinLayoutContainer() {
        return getLayoutContainer();
    }

    public boolean presentFragmentAsPreview(BaseFragment fragment) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragmentAsPreview(fragment);
    }

    public boolean presentFragmentAsPreviewWithMenu(BaseFragment fragment, ActionBarPopupWindow.ActionBarPopupWindowLayout menu) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragmentAsPreviewWithMenu(fragment, menu);
    }

    public boolean presentFragment(BaseFragment fragment) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment);
    }

    public boolean presentFragment(BaseFragment fragment, boolean removeLast) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment, removeLast);
    }

    public boolean presentFragment(BaseFragment fragment, boolean removeLast, boolean forceWithoutAnimation) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(fragment, removeLast, forceWithoutAnimation, true, false, null);
    }

    public boolean presentFragment(INavigationLayout.NavigationParams params) {
        return allowPresentFragment() && parentLayout != null && parentLayout.presentFragment(params);
    }

    public Activity getParentActivity() {
        if (parentLayout != null) {
            return parentLayout.getParentActivity();
        }
        return null;
    }

    public Context getContext() {
        return getParentActivity();
    }

    protected void setParentActivityTitle(CharSequence title) {
        Activity activity = getParentActivity();
        if (activity != null) {
            activity.setTitle(title);
        }
    }

    public void startActivityForResult(final Intent intent, final int requestCode) {
        if (parentLayout != null) {
            parentLayout.startActivityForResult(intent, requestCode);
        }
    }

    public void dismissCurrentDialog() {
        if (visibleDialog == null) {
            return;
        }
        try {
            visibleDialog.dismiss();
            visibleDialog = null;
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public boolean dismissDialogOnPause(Dialog dialog) {
        return true;
    }

    public boolean canBeginSlide() {
        return true;
    }

    public void onBeginSlide() {
        try {
            if (visibleDialog != null && visibleDialog.isShowing()) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (actionBar != null) {
            actionBar.onPause();
        }
    }

    public void onSlideProgress(boolean isOpen, float progress) {

    }

    public void onTransitionAnimationProgress(boolean isOpen, float progress) {

    }

    public void onTransitionAnimationStart(boolean isOpen, boolean backward) {
        inTransitionAnimation = true;
        if (isOpen) {
            fragmentBeginToShow = true;
        }
    }

    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        inTransitionAnimation = false;
    }

    public void onBecomeFullyVisible() {
        isFullyVisible = true;
        AccessibilityManager mgr = (AccessibilityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (mgr.isEnabled()) {
            ActionBar actionBar = getActionBar();
            if (actionBar != null) {
                String title = actionBar.getTitle();
                if (!TextUtils.isEmpty(title)) {
                    setParentActivityTitle(title);
                }
            }
        }
        if (fullyVisibleListener != null) {
            Runnable c = fullyVisibleListener;
            fullyVisibleListener = null;
            c.run();
        }
        updateSheetsVisibility();
        checkSystemBarColors();
    }

    protected void checkSystemBarColors() {
        Activity activity = getParentActivity();
        if (activity instanceof LaunchActivity) {
            ((LaunchActivity) activity).checkSystemBarColors(true, true, true);
        }
    }

    protected void updateSheetsVisibility() {
        if (sheetsStack == null) return;
        for (int i = 0; i < sheetsStack.size(); ++i) {
            AttachedSheet sheet = sheetsStack.get(i);
            sheet.setLastVisible(i == sheetsStack.size() - 1 && isFullyVisible);
        }
    }

    private Runnable fullyVisibleListener;
    public void whenFullyVisible(Runnable callback) {
        fullyVisibleListener = callback;
    }

    public int getPreviewHeight() {
        return LayoutHelper.MATCH_PARENT;
    }

    public void onBecomeFullyHidden() {
        isFullyVisible = false;
        updateSheetsVisibility();
    }

    public AnimatorSet onCustomTransitionAnimation(boolean isOpen, Runnable callback) {
        return null;
    }

    public void onLowMemory() {

    }

    public Dialog showDialog(Dialog dialog) {
        return showDialog(dialog, false, null);
    }

    public Dialog showDialog(Dialog dialog, Dialog.OnDismissListener onDismissListener) {
        return showDialog(dialog, false, onDismissListener);
    }

    public Dialog showDialog(Dialog dialog, boolean allowInTransition, final Dialog.OnDismissListener onDismissListener) {
        if (dialog == null || parentLayout == null || parentLayout.isTransitionAnimationInProgress() || parentLayout.isSwipeInProgress() || !allowInTransition && parentLayout.checkTransitionAnimation()) {
            return null;
        }
        if (sheetsStack != null) {
            for (int i = sheetsStack.size() - 1; i >= 0; --i) {
                if (sheetsStack.get(i).isShown()) {
                    if (sheetsStack.get(i).showDialog(dialog)) {
                        return dialog;
                    }
                }
            }
        }
        try {
            if (visibleDialog != null) {
                visibleDialog.dismiss();
                visibleDialog = null;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        try {
            visibleDialog = dialog;
            visibleDialog.setCanceledOnTouchOutside(true);
            visibleDialog.setOnDismissListener(dialog1 -> {
                if (onDismissListener != null) {
                    onDismissListener.onDismiss(dialog1);
                }
                onDialogDismiss((Dialog) dialog1);
                if (dialog1 == visibleDialog) {
                    visibleDialog = null;
                }
            });
            visibleDialog.show();
            return visibleDialog;
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    protected void onDialogDismiss(Dialog dialog) {

    }

    protected void onPanTranslationUpdate(float y) {

    }

    protected void onPanTransitionStart() {

    }

    protected void onPanTransitionEnd() {

    }

    public Dialog getVisibleDialog() {
        return visibleDialog;
    }

    public void setVisibleDialog(Dialog dialog) {
        visibleDialog = dialog;
    }

    public boolean extendActionMode(Menu menu) {
        return false;
    }

    public ArrayList<ThemeDescription> getThemeDescriptions() {
        return new ArrayList<>();
    }

    public AccountInstance getAccountInstance() {
        return AccountInstance.getInstance(currentAccount);
    }

    public MessagesController getMessagesController() {
        return getAccountInstance().getMessagesController();
    }

    public GiftAuctionController getGiftAuctionsController() {
        return getAccountInstance().getGiftAuctionsController();
    }

    protected ContactsController getContactsController() {
        return getAccountInstance().getContactsController();
    }

    public MediaDataController getMediaDataController() {
        return getAccountInstance().getMediaDataController();
    }

    public ConnectionsManager getConnectionsManager() {
        return getAccountInstance().getConnectionsManager();
    }

    public LocationController getLocationController() {
        return getAccountInstance().getLocationController();
    }

    protected NotificationsController getNotificationsController() {
        return getAccountInstance().getNotificationsController();
    }

    public MessagesStorage getMessagesStorage() {
        return getAccountInstance().getMessagesStorage();
    }

    public SendMessagesHelper getSendMessagesHelper() {
        return getAccountInstance().getSendMessagesHelper();
    }

    public FileLoader getFileLoader() {
        return getAccountInstance().getFileLoader();
    }

    protected SecretChatHelper getSecretChatHelper() {
        return getAccountInstance().getSecretChatHelper();
    }

    public DownloadController getDownloadController() {
        return getAccountInstance().getDownloadController();
    }

    protected SharedPreferences getNotificationsSettings() {
        return getAccountInstance().getNotificationsSettings();
    }

    public NotificationCenter getNotificationCenter() {
        return getAccountInstance().getNotificationCenter();
    }

    public MediaController getMediaController() {
        return MediaController.getInstance();
    }

    public UserConfig getUserConfig() {
        return getAccountInstance().getUserConfig();
    }

    public void setFragmentPanTranslationOffset(int offset) {
        if (parentLayout != null) {
            parentLayout.setFragmentPanTranslationOffset(offset);
        }
    }

    public MessageHelper getMessageHelper() {
        return getAccountInstance().getMessageHelper();
    }

    public UserHelper getUserHelper() {
        return getAccountInstance().getUserHelper();
    }

    public CloudStorageHelper getCloudStorageHelper() {
        return getAccountInstance().getCloudStorageHelper();
    }

    public void saveKeyboardPositionBeforeTransition() {

    }

    public Animator getCustomSlideTransition(boolean topFragment, boolean backAnimation, float distanceToMove) {
        return null;
    }

    protected boolean shouldOverrideSlideTransition(boolean topFragment, boolean backAnimation) {
        return false;
    }

    public void prepareFragmentToSlide(boolean topFragment, boolean beginSlide) {

    }

    public INavigationLayout[] showAsSheet(BaseFragment fragment) {
        return showAsSheet(fragment, null);
    }

    public INavigationLayout[] showAsSheet(BaseFragment fragment, BottomSheetParams params) {
        if (getParentActivity() == null) {
            return null;
        }
        BottomSheet[] bottomSheet = new BottomSheet[1];
        INavigationLayout[] actionBarLayout = new INavigationLayout[]{INavigationLayout.newLayout(getParentActivity(), false, () -> bottomSheet[0])};
        actionBarLayout[0].setIsSheet(true);
        LaunchActivity.instance.sheetFragmentsStack.add(actionBarLayout[0]);
        fragment.onTransitionAnimationStart(true, false);
        bottomSheet[0] = new BottomSheet(getParentActivity(), true, fragment.getResourceProvider()) {
            {
                occupyNavigationBar = params != null && params.occupyNavigationBar;
                drawNavigationBar = !occupyNavigationBar;
                actionBarLayout[0].setFragmentStack(new ArrayList<>());
                actionBarLayout[0].addFragmentToStack(fragment);
                actionBarLayout[0].showLastFragment();
                actionBarLayout[0].getView().setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, 0);
                ViewGroup view = actionBarLayout[0].getView();
                containerView = view;
                setApplyBottomPadding(false);
                setOnDismissListener(dialog -> {
                    fragment.onPause();
                    fragment.onFragmentDestroy();
                    if (params != null && params.onDismiss != null) {
                        params.onDismiss.run();
                    }
                });
            }

            @Override
            protected void onCreate(Bundle savedInstanceState) {
                super.onCreate(savedInstanceState);
                actionBarLayout[0].setWindow(bottomSheet[0].getWindow());
                if (params == null || !params.occupyNavigationBar) {
                    fixNavigationBar(Theme.getColor(Theme.key_dialogBackgroundGray, fragment.getResourceProvider()));
                } else {
                    AndroidUtilities.setLightNavigationBar(bottomSheet[0], true);
                }
                AndroidUtilities.setLightStatusBar(this, fragment.isLightStatusBar());
                fragment.onBottomSheetCreated();
            }

            @Override
            protected boolean canDismissWithSwipe() {
                return false;
            }

            @Override
            protected boolean canSwipeToBack(MotionEvent event) {
                if (params != null && params.transitionFromLeft && actionBarLayout[0] != null && actionBarLayout[0].getFragmentStack().size() <= 1) {
                    if (actionBarLayout[0].getFragmentStack().size() == 1) {
                        BaseFragment lastFragment = actionBarLayout[0].getFragmentStack().get(0);
                        if (!lastFragment.isSwipeBackEnabled(event)) {
                            return false;
                        }
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void onBackPressed() {
                if (actionBarLayout[0] == null || actionBarLayout[0].getFragmentStack().size() <= 1) {
                    super.onBackPressed();
                } else {
                    actionBarLayout[0].onBackPressed();
                }
            }

            @Override
            public void dismiss() {
                if (!isDismissed()) {
                    if (params != null && params.onPreFinished != null) {
                        params.onPreFinished.run();
                    }
                }
                super.dismiss();
                LaunchActivity.instance.sheetFragmentsStack.remove(actionBarLayout[0]);
                actionBarLayout[0] = null;
            }

            @Override
            public void onOpenAnimationEnd() {
                fragment.onTransitionAnimationEnd(true, false);
                if (params != null && params.onOpenAnimationFinished != null) {
                    params.onOpenAnimationFinished.run();
                }
            }

            @Override
            protected void onInsetsChanged() {
                if (actionBarLayout[0] != null) {
                    for (BaseFragment baseFragment : actionBarLayout[0].getFragmentStack()) {
                        if (baseFragment.getFragmentView() != null) {
                            baseFragment.getFragmentView().requestLayout();
                        }
                    }
                }
            }
        };
        if (params != null) {
            bottomSheet[0].setAllowNestedScroll(params.allowNestedScroll);
            bottomSheet[0].transitionFromRight(params.transitionFromLeft);
        }
        fragment.setParentDialog(bottomSheet[0]);
        bottomSheet[0].setOpenNoDelay(true);
        bottomSheet[0].show();

        return actionBarLayout;
    }

    public int getThemedColor(int key) {
        return Theme.getColor(key, getResourceProvider());
    }

    public Paint getThemedPaint(String paintKey) {
        Paint paint = getResourceProvider() != null ? getResourceProvider().getPaint(paintKey) : null;
        return paint != null ? paint : Theme.getThemePaint(paintKey);
    }

    public Drawable getThemedDrawable(String key) {
        return Theme.getThemeDrawable(key);
    }

    /**
     * @return If this fragment should have light status bar even if it's disabled in debug settings
     */
    public boolean hasForceLightStatusBar() {
        return false;
    }

    public int getNavigationBarColor() {
        int color = Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider());
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet.attachedToParent()) {
                    color = sheet.getNavigationBarColor(color);
                }
            }
        }
        return color;
    }

    public void setNavigationBarColor(int color) {
        if (isSupportEdgeToEdge()) {
            return;
        }

        Activity activity = getParentActivity();
        if (activity instanceof LaunchActivity) {
            LaunchActivity launchActivity = (LaunchActivity) activity;
            launchActivity.setNavigationBarColor(color);
        } else {
            if (activity != null) {
                Window window = activity.getWindow();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null && window.getNavigationBarColor() != color) {
                    // window.setNavigationBarColor(color);
                }
            }
        }

        final float brightness = AndroidUtilities.computePerceivedBrightness(color);
        AndroidUtilities.setLightNavigationBar(activity, brightness >= 0.721f);

        if (parentLayout != null) {
            parentLayout.setNavigationBarColor(color);
        }
    }

    public boolean isBeginToShow() {
        return fragmentBeginToShow;
    }

    private void setParentDialog(Dialog dialog) {
        parentDialog = dialog;
    }

    public Theme.ResourcesProvider getResourceProvider() {
        return resourceProvider;
    }

    protected boolean allowPresentFragment() {
        return true;
    }

    public boolean isRemovingFromStack() {
        return removingFromStack;
    }

    public void setRemovingFromStack(boolean b) {
        removingFromStack = b;
    }

    public boolean isLightStatusBar() {
        if (getLastStoryViewer() != null && getLastStoryViewer().isShown()) {
            return false;
        }
        if (hasForceLightStatusBar() && !Theme.getCurrentTheme().isDark()) {
            return true;
        }
        Theme.ResourcesProvider resourcesProvider = getResourceProvider();
        int color;
        int key = Theme.key_actionBarDefault;
        if (actionBar != null && actionBar.isActionModeShowed()) {
            key = Theme.key_actionBarActionModeDefault;
        }
        if (resourcesProvider != null) {
            color = resourcesProvider.getColorOrDefault(key);
        } else {
            color = Theme.getColor(key, null, true);
        }
        return ColorUtils.calculateLuminance(color) > 0.7f;
    }

    public void setPreviewOpenedProgress(float progress) {

    }

    public void setPreviewReplaceProgress(float progress) {

    }

    public boolean closeLastFragment() {
        return false;
    }

    public void setPreviewDelegate(PreviewDelegate previewDelegate) {
        this.previewDelegate = previewDelegate;
    }

    public void resetFragment() {
        if (isFinished) {
            clearViews();
            isFinished = false;
            finishing = false;
        }
    }

    public void setResourceProvider(Theme.ResourcesProvider resourceProvider) {
        this.resourceProvider = resourceProvider;
    }

    public void onFragmentClosed() {

    }

    public void attachSheets(ActionBarLayout.LayoutContainer parentLayout) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet != null && sheet.attachedToParent()) {
                    AndroidUtilities.removeFromParent(sheet.getWindowView());
                    parentLayout.addView(sheet.getWindowView());
                }
            }
        }
    }

    public void detachSheets() {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet != null && sheet.attachedToParent()) {
                    AndroidUtilities.removeFromParent(sheet.getWindowView());
                }
            }
        }
    }

    public boolean isStoryViewer(View child) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet instanceof StoryViewer && child == sheet.getWindowView()) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isBotView(View child) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet sheet = sheetsStack.get(i);
                if (sheet instanceof BotWebViewAttachedSheet && child == sheet.getWindowView()) {
                    return true;
                }
            }
        }
        return false;
    }

    public void setKeyboardHeightFromParent(int keyboardHeight) {
        if (sheetsStack != null) {
            for (int i = 0; i < sheetsStack.size(); ++i) {
                AttachedSheet storyViewer = sheetsStack.get(i);
                if (storyViewer != null) {
                    storyViewer.setKeyboardHeightFromParent(keyboardHeight);
                }
            }
        }
    }

    public interface PreviewDelegate {
        void finishFragment();
    }

    public StoryViewer getOrCreateStoryViewer() {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = null;
        if (!sheetsStack.isEmpty() && sheetsStack.get(sheetsStack.size() - 1) instanceof StoryViewer) {
            storyViewer = (StoryViewer) sheetsStack.get(sheetsStack.size() - 1);
        }
        if (storyViewer == null) {
            storyViewer = new StoryViewer(this);
            if (parentLayout != null && parentLayout.isSheet()) {
                storyViewer.fromBottomSheet = true;
            }
            sheetsStack.add(storyViewer);
            updateSheetsVisibility();
        }
        return storyViewer;
    }

    public StoryViewer getOrCreateStoryViewer(int account) {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = null;
        if (!sheetsStack.isEmpty() && sheetsStack.get(sheetsStack.size() - 1) instanceof StoryViewer) {
            storyViewer = (StoryViewer) sheetsStack.get(sheetsStack.size() - 1);
        }
        if (storyViewer != null && storyViewer.currentAccount != account) {
            storyViewer.close(true);
            removeSheet(storyViewer);
            storyViewer = null;
        }
        if (storyViewer == null) {
            storyViewer = new StoryViewer(this);
            if (parentLayout != null && parentLayout.isSheet()) {
                storyViewer.fromBottomSheet = true;
            }
            sheetsStack.add(storyViewer);
            updateSheetsVisibility();
        }
        return storyViewer;
    }


    public void setTitleOverlayTextIfActionBarAttached(String title, int titleId, Runnable action) {
        if (actionBar != null && actionBar.shouldAddToContainer()) {
            setTitleOverlayText(title, titleId, action);
        }
    }

    public void setTitleOverlayText(String title, int titleId, Runnable action) {
        if (actionBar != null) {
            actionBar.setTitleOverlayText(title, titleId, action);
        }
    }

    public void removeSheet(BaseFragment.AttachedSheet sheet) {
        if (sheetsStack == null) return;
        sheetsStack.remove(sheet);
        updateSheetsVisibility();
    }

    public void addSheet(BaseFragment.AttachedSheet sheet) {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = getLastStoryViewer();
        if (storyViewer != null) {
            storyViewer.listenToAttachedSheet(sheet);
        }
        sheetsStack.add(sheet);
        updateSheetsVisibility();
    }

    public StoryViewer createOverlayStoryViewer() {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        StoryViewer storyViewer = new StoryViewer(this);
        if (parentLayout != null && parentLayout.isSheet()) {
            storyViewer.fromBottomSheet = true;
        }
        sheetsStack.add(storyViewer);
        updateSheetsVisibility();
        return storyViewer;
    }

    public ArticleViewer getArticleViewer() {
        if (getLastSheet() instanceof ArticleViewer.Sheet && getLastSheet().isShown()) {
            return ((ArticleViewer.Sheet) getLastSheet()).getArticleViewer();
        }
        if (
            parentLayout instanceof ActionBarLayout &&
            ((ActionBarLayout) parentLayout).getSheetFragment(false) != null &&
            ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet() instanceof ArticleViewer.Sheet
        ) {
            ArticleViewer.Sheet lastSheet = (ArticleViewer.Sheet) ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet();
            if (lastSheet.isShown()) {
                return lastSheet.getArticleViewer();
            }
        }
        return null;
    }

    public ArticleViewer createArticleViewer(boolean forceRecreate) {
        if (sheetsStack == null) {
            sheetsStack = new ArrayList<>();
        }
        if (!forceRecreate) {
            if (getLastSheet() instanceof ArticleViewer.Sheet && getLastSheet().isShown()) {
                return ((ArticleViewer.Sheet) getLastSheet()).getArticleViewer();
            }
            if (
                parentLayout instanceof ActionBarLayout &&
                ((ActionBarLayout) parentLayout).getSheetFragment(false) != null &&
                ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet() instanceof ArticleViewer.Sheet
            ) {
                ArticleViewer.Sheet lastSheet = (ArticleViewer.Sheet) ((ActionBarLayout) parentLayout).getSheetFragment(false).getLastSheet();
                if (lastSheet.isShown()) {
                    return lastSheet.getArticleViewer();
                }
            }
        }
        ArticleViewer articleViewer = ArticleViewer.makeSheet(this);
        addSheet(articleViewer.sheet);
        BottomSheetTabDialog.checkSheet(articleViewer.sheet);
        return articleViewer;
    }

    public void onBottomSheetCreated() {

    }

    public static class BottomSheetParams {
        public boolean transitionFromLeft;
        public boolean allowNestedScroll;
        public Runnable onDismiss;
        public Runnable onOpenAnimationFinished;
        public Runnable onPreFinished;
        public boolean occupyNavigationBar;
    }

    public EdgeToEdgeSupportMode getEdgeToEdgeSupportMode() {
        return isSupportEdgeToEdge() ?
            EdgeToEdgeSupportMode.VERTICAL :
            EdgeToEdgeSupportMode.NONE;
    }

    @Deprecated
    public boolean isSupportEdgeToEdge() {
        // warn: overridden method must return a constant
        return false;
    }

    public boolean drawEdgeNavigationBar() {
        return isSupportEdgeToEdge();
    }

    public WindowInsetsCompat onInsetsInternal(@NonNull View view, @NonNull WindowInsetsCompat windowInsets) {
        final Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.statusBars());
        onInsets(insets.left, insets.top, insets.right, bottomInset = insets.bottom);
        return WindowInsetsCompat.CONSUMED;
    }

    private int bottomInset;
    public int getBottomInset() {
        return bottomInset;
    }

    public void onInsets(int left, int top, int right, int bottom) {

    }


    private Bulletin.Delegate bulletinDelegate;

    public void setBulletinDelegate(Bulletin.Delegate bulletinDelegate) {
        this.bulletinDelegate = bulletinDelegate;
    }

    public Bulletin.Delegate getBulletinDelegate() {
        return bulletinDelegate;
    }


    protected void dumpCanvas() {
        AndroidUtilities.dumpCanvas(fragmentView);
    }
    public void setupBulletinGlass(org.telegram.ui.Components.Bulletin bulletin) { }

    public void onThemeColorsChanged() { }

    public int getThemedColor(int key, Theme.ResourcesProvider provider) { return Theme.getColor(key, provider != null ? provider : getResourceProvider()); }
    protected boolean useSimpleActionBar() { return false; }
    public boolean clipsScrimUnderOccluders() { return false; }
    public void onParentTabAppear() { }

}
