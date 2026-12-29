package tw.nekomimi.nekogram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarLayout;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.CreationTextCell;
import org.telegram.ui.Cells.NotificationsCheckCell;
import org.telegram.ui.Cells.ShadowSectionCell;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextCheckCell2;
import org.telegram.ui.Cells.TextCheckbox2Cell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextRadioCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BlurredRecyclerView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.FlickerLoadingView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.URLSpanNoUnderline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

import tw.nekomimi.nekogram.ui.cells.AccountCell;
import tw.nekomimi.nekogram.ui.cells.EmojiSetCell;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;
import tw.nekomimi.nekogram.helpers.DynamicVideoWallpaperHelper;

public abstract class BaseNekoSettingsActivity extends BaseFragment {

    public static final String HUANGHUN_SETTINGS_LINK_PREFIX = "https://t.me/hqsh_db/";

    public static final Object PARTIAL = new Object();

    public static final int TYPE_SHADOW = 1;
    public static final int TYPE_SETTINGS = 2;
    public static final int TYPE_CHECK = 3;
    public static final int TYPE_HEADER = 4;
    public static final int TYPE_NOTIFICATION_CHECK = 5;
    public static final int TYPE_DETAIL_SETTINGS = 6;
    public static final int TYPE_INFO_PRIVACY = 7;
    public static final int TYPE_TEXT = 8;
    public static final int TYPE_CHECKBOX = 9;
    public static final int TYPE_RADIO = 10;
    public static final int TYPE_ACCOUNT = 11;
    public static final int TYPE_EMOJI = 12;
    public static final int TYPE_EMOJI_SELECTION = 13;
    public static final int TYPE_CREATION = 14;
    public static final int TYPE_FLICKER = 15;
    public static final int TYPE_CHECK2 = 16;
    public static final int TYPE_CHECKBOX2 = 17;

    protected BlurredRecyclerView listView;
    protected BaseListAdapter listAdapter;
    protected LinearLayoutManager layoutManager;
    protected Theme.ResourcesProvider resourcesProvider;

    protected int rowCount;
    protected HashMap<String, Integer> rowMap = new HashMap<>(20);
    protected HashMap<Integer, String> rowMapReverse = new HashMap<>(20);
    private DynamicVideoWallpaperHelper.Player settingsDynamicVideoWallpaperPlayer;
    private boolean settingsDynamicVideoWallpaperPaused;
    private int settingsBottomInset;
    private final DynamicVideoWallpaperHelper.WallpaperChangeListener settingsDynamicVideoWallpaperChangeListener = (account, dialogId) -> {
        if (account == currentAccount && dialogId == 0L && fragmentView != null) {
            AndroidUtilities.runOnUIThread(this::refreshSettingsWallpaper);
        }
    };


    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();

        updateRows();

        return true;
    }

    @Override
    public View createView(Context context) {
        fragmentView = new BlurContentView(context);
        SizeNotifierFrameLayout frameLayout = (SizeNotifierFrameLayout) fragmentView;
        // Let the wallpaper root sit behind the separate ActionBar sibling, including the status bar.
        frameLayout.setFitsSystemWindows(true);
        // Use the same wallpaper-backed root as the NekoX settings pages.
        // A neutral ColorDrawable here was the source of the remaining white
        // panels on emoji, sticker and privacy-related pages.
        updateSettingsWallpaperBackground(frameLayout);

        actionBar.setDrawBlurBackground(frameLayout);

        listView = new BlurredRecyclerView(context);
        // Keep the list surface transparent so section glass can reveal the
        // wallpaper supplied by the parent frame.
        listView.setBackgroundColor(Color.TRANSPARENT);
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                frameLayout.invalidateBlur();
            }
        });
        listView.additionalClipBottom = dp(200);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);

        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setChangeDuration(350);
        itemAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        itemAnimator.setDelayAnimations(false);
        listView.setItemAnimator(itemAnimator);
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listAdapter = createAdapter(context);

        listView.setAdapter(listAdapter);
        listView.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override
            public void onChildViewAttachedToWindow(@NonNull View child) {
                clearOpaqueSettingsBackgrounds(child);
            }

            @Override
            public void onChildViewDetachedFromWindow(@NonNull View child) {
            }
        });
        listView.setOnItemClickListener(this::onItemClick);
        listView.setClipToPadding(false);
        actionBar.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateSettingsListInsets());
        updateSettingsListInsets();
        listView.setOnItemLongClickListener((view, position, x, y) -> {
            if (onItemLongClick(view, position, x, y)) {
                return true;
            }
                var holder = listView.findViewHolderForAdapterPosition(position);
                var key = getKey();
                if (key != null && holder != null && listAdapter.isEnabled(holder) && rowMapReverse.containsKey(position)) {
                String keyValue = rowMapReverse.get(position);
                String backupValue = getBackupValue(position);
                CharSequence[] items = backupValue == null
                        ? new CharSequence[]{getString(R.string.CopyLink)}
                        : new CharSequence[]{getString(R.string.CopyLink), getString(R.string.BackupSettings)};
                showDialog(new AlertDialog.Builder(context).setItems(items, (dialogInterface, i) -> {
                    String link = HUANGHUN_SETTINGS_LINK_PREFIX + getKey() + "?r=" + keyValue;
                    if (i == 1) {
                        link += "&v=" + backupValue;
                    }
                    AndroidUtilities.addToClipboard(link);
                    BulletinFactory.of(BaseNekoSettingsActivity.this).createCopyLinkBulletin().show();
                }).create());
                return true;
            }
            return false;
        });

        // The default RecyclerListView section renderer paints an opaque white card.
        // This is the actual background behind every Huanghun settings group, so keep
        // the wallpaper/video visible and use one low-alpha, borderless glass surface.
        final Paint sectionGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        listView.setSections(
                view -> view.getParent() == listView && !(view instanceof ShadowSectionCell),
                dp(12),
                18,
                (canvas, rect, topRadius, bottomRadius, alpha) -> {
                    // setAlpha replaces the alpha from setColor. Keep the section
                    // surface genuinely translucent so the wallpaper is visible.
                    sectionGlassPaint.setColor(Theme.isCurrentThemeDark() ? Color.BLACK : Color.WHITE);
                    sectionGlassPaint.setAlpha(Math.round((Theme.isCurrentThemeDark() ? 0x26 : 0x20) * alpha));
                    float radius = Math.max(topRadius, bottomRadius);
                    canvas.drawRoundRect(rect, radius, radius, sectionGlassPaint);
                },
                false
        );
        applyHuanghunSettingsActionBarGlass();
        return fragmentView;
    }

    private boolean hasSettingsWallpaperLayer(SizeNotifierFrameLayout frameLayout) {
        return settingsDynamicVideoWallpaperPlayer != null || frameLayout.getBackgroundImage() != null;
    }

    private void updateSettingsWallpaperBackground(SizeNotifierFrameLayout frameLayout) {
        frameLayout.setBackgroundColor(hasSettingsWallpaperLayer(frameLayout)
                ? Color.TRANSPARENT
                : getThemedColor(Theme.key_windowBackgroundGray));
    }

    /** Keep every Huanghun settings page in the same wallpaper-backed glass mode. */
    private void applyHuanghunSettingsActionBarGlass() {
        if (actionBar == null) {
            return;
        }
        // Never restore the opaque adaptive action-bar on Huanghun settings pages.
        actionBar.disableAdaptiveBackground();
        if (!hasWhiteActionBar()) {
            return;
        }
        // The root owns the complete surface, including the status-bar area.
        actionBar.setBackgroundColor(0x20FFFFFF);
        actionBar.setCastShadows(false);
    }

    private void refreshSettingsWallpaper() {
        if (!(fragmentView instanceof SizeNotifierFrameLayout)) {
            return;
        }
        SizeNotifierFrameLayout frameLayout = (SizeNotifierFrameLayout) fragmentView;
        if (settingsDynamicVideoWallpaperPlayer != null) {
            settingsDynamicVideoWallpaperPlayer.release();
            settingsDynamicVideoWallpaperPlayer = null;
        }
        updateSettingsWallpaperBackground(frameLayout);
        applyHuanghunSettingsActionBarGlass();
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    public void onResume() {
        super.onResume();
        applyHuanghunSettingsActionBarGlass();
        settingsDynamicVideoWallpaperPaused = false;
        if (settingsDynamicVideoWallpaperPlayer != null
                && settingsDynamicVideoWallpaperPlayer.matchesCurrentSource(getContext(), currentAccount, 0L)) {
            settingsDynamicVideoWallpaperPlayer.resume();
        } else {
            refreshSettingsWallpaper();
        }
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onPause() {
        settingsDynamicVideoWallpaperPaused = true;
        // 页面切换只改变可见性，不暂停或重置壁纸播放器；返回时继续当前时间轴。
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        DynamicVideoWallpaperHelper.removeChangeListener(settingsDynamicVideoWallpaperChangeListener);
        if (settingsDynamicVideoWallpaperPlayer != null) {
            settingsDynamicVideoWallpaperPlayer.release();
            settingsDynamicVideoWallpaperPlayer = null;
        }
        super.onFragmentDestroy();
    }

    // @Override
    protected void setParentLayout(ActionBarLayout layout) {
        if (layout != null && !hasWhiteActionBar()) {
            resourcesProvider = layout.getLastFragment().getResourceProvider();
        }
        super.setParentLayout(layout);
    }

    @Override
    public ActionBar createActionBar(Context context) {
        ActionBar actionBar = super.createActionBar(context);
        if (hasWhiteActionBar()) {
            actionBar.setBackgroundColor(Color.TRANSPARENT);
            actionBar.setItemsColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), false);
            actionBar.setTitleColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            actionBar.setCastShadows(false);
        }
        actionBar.setTitle(getActionBarTitle());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        if (AndroidUtilities.isTablet()) {
            actionBar.setOccupyStatusBar(false);
        }
        return actionBar;
    }

    protected String getKey() {
        return null;
    }

    protected String getBackupValue(int position) {
        return null;
    }

    public void importToRow(String key, String value, Runnable unknown) {
        Integer position = rowMap.get(key);
        if (position == null || !applyBackupValue(position, value)) {
            unknown.run();
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(position);
            }
            if (layoutManager != null) {
                layoutManager.scrollToPositionWithOffset(position, dp(60));
            }
        });
    }

    protected boolean applyBackupValue(int position, String value) {
        return false;
    }

    protected abstract void onItemClick(View view, int position, float x, float y);

    protected boolean onItemLongClick(View view, int position, float x, float y) {
        return false;
    }

    protected abstract BaseListAdapter createAdapter(Context context);

    protected abstract String getActionBarTitle();

    protected boolean hasWhiteActionBar() {
        return true;
    }

    protected CharSequence getSpannedString(int id) {
        var text = getString(id);
        var builder = new SpannableStringBuilder(text);
        int index1 = text.indexOf("**");
        int index2 = text.lastIndexOf("**");
        if (index1 >= 0 && index2 >= 0 && index1 != index2) {
            builder.replace(index2, index2 + 2, "");
            builder.replace(index1, index1 + 2, "");
            builder.setSpan(new URLSpanNoUnderline("https://core.telegram.org/api/datacenter"), index1, index2 - 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return builder;
    }

    @Override
    public boolean isLightStatusBar() {
        if (!hasWhiteActionBar()) return super.isLightStatusBar();
        int color = getThemedColor(Theme.key_windowBackgroundWhite);
        return ColorUtils.calculateLuminance(color) > 0.7f;
    }

    protected int addRow() {
        int row = rowCount++;
        String key = String.valueOf(row);
        rowMap.put(key, row);
        rowMapReverse.put(row, key);
        return row;
    }

    // TODO: refactor the whole settings
    protected int addRow(String... keys) {
        var row = rowCount++;
        for (var key : keys) {
            rowMap.put(key, row);
        }
        rowMapReverse.put(row, keys[0]);
        return row;
    }

    public void scrollToRow(String key, Runnable unknown) {
        if (key != null && rowMap.containsKey(key) && listView != null && layoutManager != null) {
            listView.highlightRow(() -> {
                // noinspection ConstantConditions
                int position = rowMap.get(key);
                layoutManager.scrollToPositionWithOffset(position, dp(60));
                return position;
            });
        } else if (unknown != null) {
            unknown.run();
        }
    }

    protected void updateRows() {
        rowCount = 0;
        rowMap.clear();
        rowMapReverse.clear();
    }

    @Override
    public Theme.ResourcesProvider getResourceProvider() {
        return resourcesProvider;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        settingsBottomInset = bottom;
        updateSettingsListInsets();
    }

    private void updateSettingsListInsets() {
        if (listView == null || actionBar == null) {
            return;
        }
        int topInset = actionBar.getMeasuredHeight();
        if (!actionBar.getOccupyStatusBar()) {
            topInset += AndroidUtilities.statusBarHeight;
        }
        if (listView.getPaddingTop() != topInset || listView.getPaddingBottom() != settingsBottomInset) {
            listView.setPadding(0, topInset, 0, settingsBottomInset);
            listView.setClipToPadding(false);
        }
    }

    private class BlurContentView extends HuanghunWallpaperLayout {

        public Paint blurScrimPaint = new Paint();
        Rect rectTmp = new Rect();

        public BlurContentView(Context context) {
            super(context, currentAccount);
            needBlur = hasWhiteActionBar();
            blurBehindViews.add(this);
        }

        @Override
        protected boolean isActionBarVisible() {
            return false;
        }

        @Override
        protected boolean isStatusBarVisible() {
            return false;
        }

        @Override
        protected void drawList(Canvas blurCanvas, boolean top, ArrayList<IViewWithInvalidateCallback> views) {
            for (int j = 0; j < listView.getChildCount(); j++) {
                View child = listView.getChildAt(j);
                if (child.getY() < listView.blurTopPadding + dp(100)) {
                    int restore = blurCanvas.save();
                    blurCanvas.translate(getX() + child.getX(), getY() + listView.getY() + child.getY());
                    child.draw(blurCanvas);
                    blurCanvas.restoreToCount(restore);
                }
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (hasWhiteActionBar() && listView.canScrollVertically(-1)) {
                rectTmp.set(0, 0, getMeasuredWidth(), 1);
                blurScrimPaint.setColor(getThemedColor(Theme.key_divider));
                drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint, true);
            }
        }
    }

    /** Remove legacy opaque white/gray fills from every recycled settings cell. */
    private void clearOpaqueSettingsBackgrounds(View view) {
        if (view == null || view instanceof ShadowSectionCell) {
            return;
        }
        if (view != fragmentView && view.getBackground() instanceof ColorDrawable) {
            int color = ((ColorDrawable) view.getBackground()).getColor();
            if (color == getThemedColor(Theme.key_windowBackgroundWhite)
                    || color == getThemedColor(Theme.key_windowBackgroundGray)) {
                view.setBackgroundColor(Color.TRANSPARENT);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearOpaqueSettingsBackgrounds(group.getChildAt(i));
            }
        }
    }


    /**
     * Glass surfaces must never swallow row labels: if a recycled cell ends up
     * with transparent or wallpaper-coloured text (white on the light glass,
     * black on the dark glass), restore the themed opaque text colour.
     * Accent/header/value colours are left untouched.
     */
    protected void ensureReadableSettingsText(View view) {
        if (view instanceof android.widget.TextView) {
            android.widget.TextView textView = (android.widget.TextView) view;
            if (textView.getText() != null && textView.getText().length() > 0) {
                int color = textView.getCurrentTextColor();
                int alpha = Color.alpha(color);
                double luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
                boolean dark = Theme.isCurrentThemeDark();
                if (alpha < 200 || (!dark && luminance > 0.88) || (dark && luminance < 0.12)) {
                    textView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText) | 0xFF000000);
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ensureReadableSettingsText(group.getChildAt(i));
            }
        }
    }

    protected abstract class BaseListAdapter extends RecyclerListView.SelectionAdapter {

        protected final Context mContext;

        public BaseListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_SETTINGS || type == TYPE_CHECK || type == TYPE_NOTIFICATION_CHECK || type == TYPE_DETAIL_SETTINGS || type == TYPE_TEXT | type == TYPE_CHECKBOX || type == TYPE_RADIO || type == TYPE_ACCOUNT || type == TYPE_EMOJI || type == TYPE_EMOJI_SELECTION || type == TYPE_CREATION || type == TYPE_CHECK2 || type == TYPE_CHECKBOX2;
        }

        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {

        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder.getItemViewType() != TYPE_SHADOW) {
                // Subclasses bind their own cells after this method is entered;
                // clear recycled theme backgrounds before that binding happens.
                holder.itemView.setBackgroundColor(Color.TRANSPARENT);
            }
            var payload = holder.getPayload();
            onBindViewHolder(holder, position, PARTIAL.equals(payload));
            clearOpaqueSettingsBackgrounds(holder.itemView);
            ensureReadableSettingsText(holder.itemView);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = null;
            switch (viewType) {
                case TYPE_SHADOW:
                    view = new ShadowSectionCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_SETTINGS:
                    view = new TextSettingsCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_CHECK:
                    view = new TextCheckCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_HEADER:
                    view = new HeaderCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_NOTIFICATION_CHECK:
                    view = new NotificationsCheckCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_DETAIL_SETTINGS:
                    view = new TextDetailSettingsCell(mContext);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_INFO_PRIVACY:
                    view = new TextInfoPrivacyCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_TEXT:
                    view = new TextCell(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_CHECKBOX:
                    view = new TextCheckbox2Cell(mContext);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_RADIO:
                    view = new TextRadioCell(mContext);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_ACCOUNT:
                    view = new AccountCell(mContext);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_EMOJI:
                case TYPE_EMOJI_SELECTION:
                    view = new EmojiSetCell(mContext, viewType == TYPE_EMOJI_SELECTION);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_CREATION:
                    CreationTextCell creationTextCell = new CreationTextCell(mContext, 70, resourcesProvider);
                    creationTextCell.startPadding = 61;
                    view = creationTextCell;
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_FLICKER:
                    view = new FlickerLoadingView(mContext, resourcesProvider);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_CHECK2:
                    view = new TextCheckCell2(mContext);
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
                case TYPE_CHECKBOX2:
                    CheckBoxCell checkBoxCell = new CheckBoxCell(mContext, CheckBoxCell.TYPE_CHECK_BOX_ROUND, 21, getResourceProvider());
                    checkBoxCell.getCheckBoxRound().setDrawBackgroundAsArc(14);
                    checkBoxCell.getCheckBoxRound().setColor(Theme.key_switch2TrackChecked, Theme.key_radioBackground, Theme.key_checkboxCheck);
                    checkBoxCell.setEnabled(true);
                    view = checkBoxCell;
                    view.setBackgroundColor(Color.TRANSPARENT);
                    break;
            }
            // noinspection ConstantConditions
            view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }
    }


}
