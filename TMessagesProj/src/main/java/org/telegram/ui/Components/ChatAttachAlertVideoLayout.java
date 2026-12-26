package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.HuanghunVideoLibraryHelper;
import tw.nekomimi.nekogram.settings.NekoExtensionsActivity;

/**
 * 黄昏独有「内置视频」在附件面板内的明确入口。
 * 设置与黄昏插件功能设置共用同一份 NekoConfig，任一处修改另一处同步。
 */
public class ChatAttachAlertVideoLayout extends ChatAttachAlert.AttachAlertLayout {

    private final int currentAccount;
    private final TextView statusView;
    private final Switch enabledSwitch;
    private final Switch roundSwitch;
    private final Switch squareSwitch;
    private final Switch soundSwitch;
    private final TextView startButton;
    private boolean refreshing;

    public ChatAttachAlertVideoLayout(ChatAttachAlert alert, Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        super(alert, context, resourcesProvider);
        this.currentAccount = currentAccount;

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(96));
        scrollView.addView(root, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView title = text("内置视频", 20, true);
        root.addView(title);
        TextView subtitle = text("黄昏插件独有功能 · 用导入的视频录制圆形 / 方形视频消息", 13, false);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        root.addView(subtitle);

        statusView = text("", 14, false);
        statusView.setPadding(dp(14), dp(12), dp(14), dp(12));
        statusView.setBackground(cardBackground());
        root.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        enabledSwitch = addSwitchRow(root, "开启内置视频", "关闭时恢复官方真实相机录制");
        roundSwitch = addSwitchRow(root, "圆形视频", "按官方圆形视频消息发送");
        squareSwitch = addSwitchRow(root, "方形视频", "按方形视频发送，与圆形二选一");
        soundSwitch = addSwitchRow(root, "视频声音", "保留导入视频的原声");

        enabledSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (refreshing) return;
            NekoConfig.huanghunBuiltinCameraEnabled.setConfigBool(checked);
            refresh();
        });
        roundSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (refreshing) return;
            NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(checked);
            if (checked) NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(false);
            refresh();
        });
        squareSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (refreshing) return;
            NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(checked);
            if (checked) NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(false);
            refresh();
        });
        soundSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (refreshing) return;
            NekoConfig.huanghunBuiltinVideoSound.setConfigBool(checked);
            refresh();
        });

        startButton = button("开始录制并发送");
        startButton.setOnClickListener(v -> startRecording());
        root.addView(startButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 0, 16, 0, 10));

        TextView importButton = button("导入视频");
        importButton.setOnClickListener(v -> importVideos());
        root.addView(importButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 0, 0, 0, 10));

        TextView settingsButton = button("黄昏插件功能设置 · 视频专区");
        settingsButton.setOnClickListener(v -> {
            if (parentAlert.baseFragment != null) {
                parentAlert.dismiss();
                parentAlert.baseFragment.presentFragment(new NekoExtensionsActivity(NekoExtensionsActivity.Section.VIDEO));
            }
        });
        root.addView(settingsButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 0, 0, 0, 16));

        TextView help = text("操作步骤：\n1. 开启内置视频，选圆形或方形；\n2. 导入至少一个视频；\n3. 点「开始录制并发送」，在预览里调整取景后点确认开始；\n4. 录制中点发送键即发出，点取消不发送。\n也可以直接长按聊天底部录制键，效果一致。", 13, false);
        help.setLineSpacing(dp(3), 1f);
        root.addView(help);

        refresh();
    }

    private TextView text(String value, int sizeDp, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setTextColor(Theme.getColor(bold ? Theme.key_windowBackgroundWhiteBlackText : Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        return view;
    }

    private GradientDrawable cardBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(dp(14));
        drawable.setColor(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider), 0.12f));
        return drawable;
    }

    private Switch addSwitchRow(LinearLayout root, String title, String subtitle) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(8), dp(10));
        row.setBackground(cardBackground());

        LinearLayout texts = new LinearLayout(getContext());
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 16, true));
        TextView sub = text(subtitle, 12, false);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        Switch sw = new Switch(getContext());
        row.addView(sw, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
        return sw;
    }

    private TextView button(String value) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
        view.setBackground(cardBackground());
        return view;
    }

    private int videoCount() {
        return HuanghunVideoLibraryHelper.getVideoCount(ApplicationLoader.applicationContext, currentAccount);
    }

    public void refresh() {
        refreshing = true;
        boolean enabled = NekoConfig.huanghunBuiltinCameraEnabled.Bool();
        boolean round = NekoConfig.huanghunBuiltinRoundVideo.Bool();
        boolean square = NekoConfig.huanghunBuiltinSquareVideo.Bool();
        enabledSwitch.setChecked(enabled);
        roundSwitch.setChecked(round);
        squareSwitch.setChecked(square);
        soundSwitch.setChecked(NekoConfig.huanghunBuiltinVideoSound.Bool());
        refreshing = false;

        int count = videoCount();
        String mode = round ? "圆形" : square ? "方形" : "未选模式";
        if (!enabled) {
            statusView.setText("当前未开启。打开下方开关后即可录制；已导入 " + count + " 个视频。");
            startButton.setText("开启并开始录制");
        } else if (!round && !square) {
            statusView.setText("已开启，但圆形和方形都没选。先选一种模式。已导入 " + count + " 个视频。");
            startButton.setText("选择模式后录制");
        } else if (count == 0) {
            statusView.setText("已开启（" + mode + "），但还没有导入视频。先点「导入视频」。");
            startButton.setText("先导入视频");
        } else {
            statusView.setText("已就绪：" + mode + "模式，已导入 " + count + " 个视频。点下方按钮开始录制。");
            startButton.setText("开始录制并发送（" + mode + "）");
        }
    }

    private void importVideos() {
        if (parentAlert.baseFragment instanceof ChatActivity) {
            ((ChatActivity) parentAlert.baseFragment).chooseHuanghunBuiltinVideos();
        }
    }

    private void startRecording() {
        if (!NekoConfig.huanghunBuiltinCameraEnabled.Bool()) {
            NekoConfig.huanghunBuiltinCameraEnabled.setConfigBool(true);
            refresh();
        }
        if (!NekoConfig.huanghunBuiltinRoundVideo.Bool() && !NekoConfig.huanghunBuiltinSquareVideo.Bool()) {
            Toast.makeText(getContext(), "先选择圆形或方形模式", Toast.LENGTH_SHORT).show();
            return;
        }
        if (videoCount() == 0) {
            Toast.makeText(getContext(), "先导入至少一个视频", Toast.LENGTH_SHORT).show();
            importVideos();
            return;
        }
        if (!(parentAlert.baseFragment instanceof ChatActivity)) return;
        ChatActivity chat = (ChatActivity) parentAlert.baseFragment;
        parentAlert.dismiss();
        AndroidUtilities.runOnUIThread(() -> {
            if (!chat.startHuanghunBuiltinVideoFromAttach()) {
                Toast.makeText(getContext(), "内置视频启动失败，请检查导入的视频", Toast.LENGTH_SHORT).show();
            }
        }, 250);
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onOpenAnimationEnd() {
        super.onOpenAnimationEnd();
        refresh();
    }
}
