package tw.nekomimi.nekogram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.HuanghunPetOverlay;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
import tw.nekomimi.nekogram.helpers.HuanghunPetHelper;

/** Huanghun resource-only desktop pet manager. */
public class NekoPetActivity extends BaseNekoSettingsActivity {
    private static final int REQUEST_IMPORT_PET = 18831;
    private static final int ROW_TUTORIAL = 0;
    private static final int ROW_IMPORT = 1;
    private static final int ROW_EMPTY = 2;
    private static final Random ACCOUNT_DELETE_RANDOM = new Random();
    private static final Set<String> USED_ACCOUNT_DELETE_QUESTIONS = new HashSet<>();
    private final ArrayList<HuanghunPetHelper.PetInfo> pets = new ArrayList<>();
    private int rowCountStart;

    @Override protected void updateRows() {
        super.updateRows();
        addRow();
        addRow();
        rowCountStart = pets.isEmpty() ? 3 : 2;
        if (pets.isEmpty()) addRow();
        for (int i = 0; i < pets.size(); i++) addRow();
    }
    @Override public boolean onFragmentCreate() {
        pets.clear();
        pets.addAll(HuanghunPetHelper.list(ApplicationLoader.applicationContext));
        return super.onFragmentCreate();
    }
    @Override public void onResume() {
        super.onResume();
        // The file picker returns asynchronously and the fragment can be resumed
        // without being recreated. Always re-read installed packages here so the
        // empty-state row cannot remain after an import.
        if (listAdapter != null) reloadPets();
    }
    @Override protected String getActionBarTitle() { return getString(R.string.HuanghunPet); }
    @Override protected void onItemClick(View view, int position, float x, float y) {
        if (position == ROW_TUTORIAL) { showTutorial(); return; }
        if (position == ROW_IMPORT) { openImporter(); return; }
        if (position >= rowCountStart && position < rowCountStart + pets.size()) { showPetActions(pets.get(position - rowCountStart)); }
    }
    private void openImporter() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        startActivityForResult(intent, REQUEST_IMPORT_PET);
    }
    @Override public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_IMPORT_PET && resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            new Thread(() -> {
                try {
                    String id = HuanghunPetHelper.importZip(ApplicationLoader.applicationContext, uri);
                    AndroidUtilities.runOnUIThread(() -> {
                        enablePetDialogAndChime();
                        reloadPets();
                        String message = containsPet(id)
                                ? "桌宠资源已保存。请在桌宠列表中点击它并选择“启用”。"
                                : "资源包已处理，但列表尚未读到该桌宠。请重新打开桌宠页面。";
                        showInfo(containsPet(id) ? "导入完成" : "列表刷新失败", message);
                    });
                } catch (Exception e) {
                    AndroidUtilities.runOnUIThread(() -> showInfo("导入失败", e.getMessage() == null ? "不是有效的桌宠包" : e.getMessage()));
                }
            }).start();
            return;
        }
        super.onActivityResultFragment(requestCode, resultCode, data);
    }
    private void reloadPets() {
        pets.clear(); pets.addAll(HuanghunPetHelper.list(ApplicationLoader.applicationContext));
        updateRows();
        if (listAdapter != null) {
            // The item count changes when the empty-state row is replaced by
            // imported pets. Re-attaching the adapter is intentional here:
            // notifyDataSetChanged() alone can leave the old empty row cached
            // while the file-picker fragment is being dismissed.
            if (listView != null) {
                listView.setAdapter(null);
                listView.setAdapter(listAdapter);
            } else {
                listAdapter.notifyDataSetChanged();
            }
        }
    }
    private boolean containsPet(String id) {
        for (HuanghunPetHelper.PetInfo pet : pets) {
            if (pet.id.equals(id)) return true;
        }
        return false;
    }

    private void enablePetDialogAndChime() {
        ApplicationLoader.applicationContext.getSharedPreferences("huanghun_pets", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("show_dialog", true)
                .putBoolean("hourly_chime", true)
                .apply();
        HuanghunPetOverlay.reloadActive();
    }
    private void showTutorial() {
        if (getParentActivity() == null) return;
        LinearLayout content = new LinearLayout(getParentActivity());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(8), dp(18), dp(18));

        addTutorialText(content, "一、复制完整生成口令", true);
        addTutorialText(content, "点击下面的“复制生成口令”按钮，完整口令会写入手机剪贴板，并提示复制成功。请使用网页版豆包，不要使用手机版豆包，否则生成完成后可能无法下载宠物压缩包。然后打开豆包，将口令粘贴到输入框。", false);
        Button copyButton = new Button(getParentActivity());
        copyButton.setText("复制生成口令");
        copyButton.setAllCaps(false);
        copyButton.setOnClickListener(v -> copyPrompt(copyButton));
        content.addView(copyButton, new LinearLayout.LayoutParams(-1, dp(48)));

        Button openDoubaoButton = new Button(getParentActivity());
        openDoubaoButton.setText("打开豆包官网");
        openDoubaoButton.setAllCaps(false);
        openDoubaoButton.setOnClickListener(v -> {
            try {
                getParentActivity().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.doubao.com")));
            } catch (Exception e) {
                showInfo("打开失败", "找不到可用的浏览器，请手动打开 https://www.doubao.com");
            }
        });
        content.addView(openDoubaoButton, new LinearLayout.LayoutParams(-1, dp(48)));

        addTutorialText(content, "二、在网页版豆包中选择工作和云电脑", true);
        addTutorialText(content, "打开豆包官网后选择“工作”，然后在左下角一定要选择“云电脑”。请按照下图所示操作。", false);
        addTutorialImage(content, R.drawable.huanghun_pet_tutorial_step3);

        addTutorialText(content, "三、图片选择", true);
        addTutorialText(content, "选择一张自己喜欢的图片点击添加并且将刚刚复制的口令发给豆包。", false);

        addTutorialText(content, "四、下载生成的压缩包（按图片顺序操作）", true);
        addTutorialText(content, "第1步：在浏览器中等待压缩包下载。下载过程中请根据压缩包大小和网络环境耐心等待，不要频繁重复请求。\n\n第2步：下载完成后点击下载按钮，在“保存压缩包文件”窗口点击“立即下载”。保存完成后回到黄昏客户端导入 ZIP 文件。", false);
        addTutorialImage(content, R.drawable.huanghun_pet_tutorial_step4_01);
        addTutorialImage(content, R.drawable.huanghun_pet_tutorial_step4_02);

        addTutorialText(content, "五、回到黄昏客户端导入并启用", true);
        addTutorialText(content, "点击教程页面右下角的“关闭”，再点击“导入宠物压缩包（ZIP）”，选择下载好的 ZIP。导入成功后点击宠物名称，可以选择启用、停用、预览、设置或删除。客户端只读取图片、音频、JSON 和说明文档，不会执行压缩包内的程序或脚本。", false);

        ScrollView scrollView = new ScrollView(getParentActivity());
        scrollView.addView(content, new ScrollView.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(getParentActivity(), resourceProvider)
                .setTitle("创建宠物教程")
                .setView(scrollView)
                .setPositiveButton("关闭", null)
                .create();
        showDialog(dialog);
    }

    private void addTutorialText(LinearLayout parent, String text, boolean heading) {
        TextView view = new TextView(getParentActivity());
        view.setText(text);
        view.setTextSize(heading ? 17 : 15);
        view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        view.setTypeface(null, heading ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        view.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        view.setPadding(0, dp(heading ? 14 : 6), 0, dp(heading ? 5 : 10));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addTutorialImage(LinearLayout parent, int resource) {
        ImageView image = new ImageView(getParentActivity());
        image.setImageResource(resource);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setContentDescription("创建宠物教程示意图");
        parent.addView(image, new LinearLayout.LayoutParams(-1, -2));
    }

    private void copyPrompt(Button button) {
        try {
            java.io.InputStream input = getParentActivity().getResources().openRawResource(R.raw.huanghun_pet_prompt);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            input.close();
            ClipboardManager clipboard = (ClipboardManager) getParentActivity().getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("黄昏桌宠生成口令", output.toString("UTF-8")));
            button.setText("已复制，可粘贴到豆包");
            showInfo("复制成功", "完整生成口令已复制到剪贴板，请打开豆包粘贴使用。");
        } catch (Exception e) {
            showInfo("复制失败", "无法读取生成口令，请稍后重试。");
        }
    }
    private void showPetActions(HuanghunPetHelper.PetInfo pet) {
        String active = HuanghunPetHelper.activeId(ApplicationLoader.applicationContext);
        String state = pet.id.equals(active) ? "（已启用）" : "";
        new AlertDialog.Builder(getParentActivity(), resourceProvider).setTitle(pet.name + " " + state)
                .setItems(new CharSequence[]{"启用", "停用", "预览", "设置", "删除"}, (dialog, which) -> {
                    if (which == 0) { HuanghunPetHelper.setActive(ApplicationLoader.applicationContext, pet.id); enablePetDialogAndChime(); reloadPets(); showInfo("已启用", "已将“" + pet.name + "”设为当前桌宠。\n对白气泡和整点报时已自动开启。"); }
                    else if (which == 1) { if (pet.id.equals(HuanghunPetHelper.activeId(ApplicationLoader.applicationContext))) { HuanghunPetHelper.setActive(ApplicationLoader.applicationContext, ""); HuanghunPetOverlay.reloadActive(); reloadPets(); } }
                    else if (which == 2) showPreview(pet);
                    else if (which == 3) showPetSettings();
                    else new AlertDialog.Builder(getParentActivity(), resourceProvider).setTitle("删除桌宠").setMessage("确定删除“" + pet.name + "”吗？此操作不可恢复。").setNegativeButton("取消", null).setPositiveButton("删除", (d, w) -> { HuanghunPetHelper.delete(ApplicationLoader.applicationContext, pet.id); HuanghunPetOverlay.reloadActive(); reloadPets(); }).show();
                }).setNegativeButton("取消", null).show();
    }
    private void showPetSettings() {
        android.content.SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("huanghun_pets", Context.MODE_PRIVATE);
        boolean dialogEnabled = preferences.getBoolean("show_dialog", true);
        boolean chimeEnabled = preferences.getBoolean("hourly_chime", true);
        String[] items = {
                "开启对白气泡" + (dialogEnabled ? "（已开启 ✓）" : ""),
                "关闭对白气泡" + (!dialogEnabled ? "（已关闭 ✕）" : ""),
                "开启整点报时" + (chimeEnabled ? "（已开启 ✓）" : ""),
                "关闭整点报时" + (!chimeEnabled ? "（已关闭 ✕）" : ""),
                "小尺寸", "标准尺寸", "大尺寸"
        };
        new AlertDialog.Builder(getParentActivity(), resourceProvider).setTitle("桌宠设置")
                .setItems(items, (dialog, which) -> {
                    android.content.SharedPreferences.Editor editor = preferences.edit();
                    if (which == 0) editor.putBoolean("show_dialog", true);
                    else if (which == 1) editor.putBoolean("show_dialog", false);
                    else if (which == 2) editor.putBoolean("hourly_chime", true);
                    else if (which == 3) editor.putBoolean("hourly_chime", false);
                    else if (which == 4) editor.putInt("pet_size", 88);
                    else if (which == 5) editor.putInt("pet_size", 116);
                    else if (which == 6) editor.putInt("pet_size", 160);
                    editor.apply();
                    HuanghunPetOverlay.reloadActive();
                }).setNegativeButton("关闭", null).show();
    }
    public static void showGoodbyeForAccount(Activity activity, int account, Theme.ResourcesProvider provider) {
        if (activity == null) return;
        AccountDeleteChallenge challenge = createAccountDeleteChallenge();
        LinearLayout challengeLayout = new LinearLayout(activity);
        challengeLayout.setOrientation(LinearLayout.VERTICAL);
        challengeLayout.setPadding(dp(24), dp(2), dp(24), dp(8));

        TextView questionView = new TextView(activity);
        questionView.setTypeface(AndroidUtilities.regular());
        questionView.setText(challenge.question + " = ?");
        questionView.setTextSize(18);
        questionView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        questionView.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        challengeLayout.addView(questionView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, dp(10)));

        EditText answerInput = new EditText(activity);
        answerInput.setTypeface(AndroidUtilities.regular());
        answerInput.setTextSize(17);
        answerInput.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        answerInput.setHint("请输入题目答案");
        answerInput.setSingleLine(true);
        answerInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        answerInput.setGravity(Gravity.CENTER_VERTICAL);
        answerInput.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable answerBorder = new GradientDrawable();
        answerBorder.setColor(0x00000000);
        answerBorder.setCornerRadius(dp(1));
        answerBorder.setStroke(dp(3), 0xffff7946);
        answerInput.setBackground(answerBorder);
        challengeLayout.addView(answerInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, dp(48)));

        AlertDialog dialog = new AlertDialog.Builder(activity, provider)
                .setTitle("离别")
                .setMessage("这是永久注销账户功能。注销后账号、云端数据、聊天记录和联系人关系可能无法恢复，请确认你已经备份需要保留的内容。")
                .setView(challengeLayout)
                .setNegativeButton("返回", null)
                .setPositiveButton("一键注销账户", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            View positiveButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (!(positiveButton instanceof TextView)) return;
            ((TextView) positiveButton).setOnClickListener(v -> {
                String answerText = answerInput.getText().toString().trim();
                boolean correct = false;
                if (answerText.matches("[0-9]+")) {
                    try {
                        correct = Integer.parseInt(answerText) == challenge.answer;
                    } catch (NumberFormatException ignoredAnswer) {
                        correct = false;
                    }
                }
                if (!correct) {
                    new AlertDialog.Builder(activity, provider)
                            .setMessage("答案参数不符合，请重新回答！！！！")
                            .setPositiveButton("确定", null)
                            .show();
                    answerInput.requestFocus();
                    return;
                }
                dialog.dismiss();
                showGoodbyeConfirmation(activity, account, provider);
            });
        });
        dialog.show();
    }

    private static final class AccountDeleteChallenge {
        final String question;
        final int answer;

        AccountDeleteChallenge(String question, int answer) {
            this.question = question;
            this.answer = answer;
        }
    }

    private static AccountDeleteChallenge createAccountDeleteChallenge() {
        synchronized (USED_ACCOUNT_DELETE_QUESTIONS) {
            ArrayList<AccountDeleteChallenge> available = new ArrayList<>();
            // Addition: operands and result are integers from 0 to 100.
            for (int left = 0; left <= 100; left++) {
                for (int right = 0; right <= 100 - left; right++) {
                    addAvailableChallenge(available, left, "+", right, left + right);
                }
            }
            // Subtraction: right never exceeds left, so the result cannot be negative.
            for (int left = 0; left <= 100; left++) {
                for (int right = 0; right <= left; right++) {
                    addAvailableChallenge(available, left, "−", right, left - right);
                }
            }
            // Multiplication: include only operand pairs whose product is at most 100.
            for (int left = 0; left <= 100; left++) {
                int maxRight = left == 0 ? 100 : 100 / left;
                for (int right = 0; right <= maxRight; right++) {
                    addAvailableChallenge(available, left, "×", right, left * right);
                }
            }
            // Division: divisor is nonzero and each dividend is exactly divisible.
            for (int right = 1; right <= 100; right++) {
                for (int answer = 0; answer <= 100 / right; answer++) {
                    int left = right * answer;
                    addAvailableChallenge(available, left, "÷", right, answer);
                }
            }
            if (available.isEmpty()) {
                // All valid questions have been used; start a fresh randomized cycle.
                USED_ACCOUNT_DELETE_QUESTIONS.clear();
                return createAccountDeleteChallenge();
            }
            AccountDeleteChallenge selected = available.get(ACCOUNT_DELETE_RANDOM.nextInt(available.size()));
            USED_ACCOUNT_DELETE_QUESTIONS.add(selected.question);
            return selected;
        }
    }

    private static void addAvailableChallenge(ArrayList<AccountDeleteChallenge> available, int left, String symbol, int right, int answer) {
        String question = left + " " + symbol + " " + right;
        if (!USED_ACCOUNT_DELETE_QUESTIONS.contains(question)) {
            available.add(new AccountDeleteChallenge(question, answer));
        }
    }
    private static void showGoodbyeConfirmation(Activity activity, int account, Theme.ResourcesProvider provider) {
        new AlertDialog.Builder(activity, provider)
                .setTitle("确认永久注销？")
                .setMessage("这是不可逆操作。确认后将立即调用 Telegram 官方注销接口删除当前账号，操作完成后无法撤销。确定要继续吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认注销", (dialog, which) -> deleteCurrentAccount(activity, account, provider))
                .show();
    }
    private static void deleteCurrentAccount(Activity activity, int account, Theme.ResourcesProvider provider) {
        if (activity == null) return;
        TLRPC.User deletedUser = UserConfig.getInstance(account).getCurrentUser();
        final String phone = deletedUser != null && deletedUser.phone != null && !deletedUser.phone.isEmpty()
                ? deletedUser.phone : UserConfig.getInstance(account).getClientPhone();
        final String username = deletedUser != null && deletedUser.username != null && !deletedUser.username.isEmpty()
                ? "@" + deletedUser.username : "未设置";
        final long userId = deletedUser != null ? deletedUser.id : UserConfig.getInstance(account).getClientUserId();
        final AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();
        TL_account.deleteAccount request = new TL_account.deleteAccount();
        request.reason = "通过注销";
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            try {
                progress.dismiss();
            } catch (Exception ignore) {
            }
            if (response instanceof TLRPC.TL_boolTrue) {
                String message = "账户号码: " + (phone == null || phone.isEmpty() ? "未设置" : "+" + phone)
                        + "\n账户用户名: " + username
                        + "\n账户id: " + userId
                        + "\n\n总要有些东西，要用失去来证明它的珍贵。"
                        + "\n\n放下，这是新的开始，恭喜你账号注销成功🥳🥳🥳";
                AtomicBoolean logoutStarted = new AtomicBoolean(false);
                Runnable continueAfterNotice = () -> {
                    if (!logoutStarted.compareAndSet(false, true)) return;
                    MessagesController.getInstance(account).performLogout(0);
                };
                AlertDialog success = new AlertDialog.Builder(activity, provider)
                        .setTitle("注销成功")
                        .setMessage(message + "\n\n即将自动切换账号……")
                        .setPositiveButton("开始新的旅程", (dialog, which) -> continueAfterNotice.run())
                        .create();
                success.setCancelable(false);
                success.show();
                AndroidUtilities.runOnUIThread(continueAfterNotice, 3500);
            } else {
                String message = "账户注销失败，请稍后重试。";
                if (error != null && error.text != null && !error.text.isEmpty()) {
                    message += "\n" + error.text;
                }
                new AlertDialog.Builder(activity, provider)
                        .setTitle("注销失败")
                        .setMessage(message)
                        .setPositiveButton("确定", null)
                        .show();
            }
        }));
    }
    private void showPreview(HuanghunPetHelper.PetInfo pet) {
        ImageView image = new ImageView(getParentActivity());
        Drawable animation = createIdleAnimation(pet);
        image.setImageDrawable(animation != null ? animation : Drawable.createFromPath(pet.preview().getAbsolutePath()));
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setPadding(dp(24), dp(12), dp(24), dp(12));
        image.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        if (animation instanceof AnimationDrawable) ((AnimationDrawable) animation).start();
        showDialog(new AlertDialog.Builder(getParentActivity(), resourceProvider).setTitle(pet.name + " · " + pet.version).setView(image, dp(320)).setPositiveButton("关闭", null).create());
    }
    private Drawable createIdleAnimation(HuanghunPetHelper.PetInfo pet) {
        File idle = new File(pet.directory, "images/idle");
        if (!idle.isDirectory()) idle = new File(pet.directory, "frames/idle");
        if (!idle.isDirectory()) idle = new File(pet.directory, "images/idle_breath");
        File[] frames = idle.listFiles((dir, name) -> name.toLowerCase().endsWith(".png") || name.toLowerCase().endsWith(".webp"));
        if (frames == null || frames.length == 0) return null;
        Arrays.sort(frames, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        AnimationDrawable result = new AnimationDrawable();
        for (File frame : frames) {
            Drawable drawable = Drawable.createFromPath(frame.getAbsolutePath());
            if (drawable != null) result.addFrame(drawable, 180);
        }
        result.setOneShot(false);
        return result.getNumberOfFrames() == 0 ? null : result;
    }
    private void showInfo(String title, String message) { if (getParentActivity() != null) showDialog(new AlertDialog.Builder(getParentActivity(), resourceProvider).setTitle(title).setMessage(message).setPositiveButton("确定", null).create()); }
    @Override protected BaseListAdapter createAdapter(Context context) { return new ListAdapter(context); }
    private class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) { super(context); }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (holder.itemView instanceof TextSettingsCell) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                if (position == ROW_TUTORIAL) cell.setTextAndIcon("创建宠物教程（含口令生成）", R.drawable.msg_info, true);
                else if (position == ROW_IMPORT) cell.setTextAndIcon("导入宠物压缩包（ZIP）", R.drawable.import_solar, true);
                else if (position == ROW_EMPTY && pets.isEmpty()) cell.setTextAndIcon("暂无已导入宠物", R.drawable.msg_emoji_cat_solar, false);
                else if (position >= rowCountStart && position - rowCountStart < pets.size()) {
                    HuanghunPetHelper.PetInfo p = pets.get(position - rowCountStart);
                    String value = p.version + (p.id.equals(HuanghunPetHelper.activeId(ApplicationLoader.applicationContext)) ? " · 已启用" : "");
                    cell.setTextAndValue(p.name, value, true);
                }
            }
        }
        @Override public int getItemViewType(int position) { return TYPE_SETTINGS; }
    }
}
