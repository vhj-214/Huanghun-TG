package tw.nekomimi.nekogram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.ContactsActivity;
import org.telegram.ui.SelectAnimatedEmojiDialog;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;
import java.text.ParseException;
import java.util.ArrayList;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.List;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.HuanghunActiveZoneHelper;
import tw.nekomimi.nekogram.helpers.HuanghunBlockHelper;
import tw.nekomimi.nekogram.helpers.HuanghunExtensionHelper;
import tw.nekomimi.nekogram.helpers.HuanghunSignInHelper;
import tw.nekomimi.nekogram.helpers.HuanghunPrivacyFolderHelper;
import xyz.nextalone.nagram.helper.LocalMessageReactionHelper;
import xyz.nextalone.nagram.helper.LocalProfileGiftHelper;
import xyz.nextalone.nagram.helper.LocalStarsHelper;
import xyz.nextalone.nagram.helper.LocalGramHelper;
import tw.nekomimi.nekogram.helpers.HuanghunVideoLibraryHelper;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** Settings page for Huanghun account cleanup and non-contact message blocking. */
public class NekoExtensionsActivity extends BaseNekoSettingsActivity implements NotificationCenter.NotificationCenterDelegate {

    public enum Section {
        COMEBACK, ATTENTION, SIGN_IN, ACTIVE, LOCAL, VIDEO, PRIVACY, BLOCK, CLEANUP
    }

    // Null keeps the complete extensions page used by settings links and search.
    private final Section section;

    public NekoExtensionsActivity() {
        this(null);
    }

    public NekoExtensionsActivity(Section section) {
        this.section = section;
    }

    private static final int REQUEST_HUANGHUN_BUILTIN_VIDEOS = 10937;
    private SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow activeEmojiDialog;

    private int specialAttentionHeaderRow = -1;
    private int specialAttentionEnabledRow = -1;
    private int specialAttentionNoticeRow = -1;
    private int specialAttentionEndRow = -1;
    private int signInHeaderRow = -1;
    private int signInEnabledRow = -1;
    private int signInFunctionRow = -1;
    private int signInNoticeRow = -1;
    private int signInEndRow = -1;
    private int activeHeaderRow = -1;
    private int activeEnabledRow = -1;
    private int activeDirectionRow = -1;
    private int activeTargetRow = -1;
    private int activeEmojiRow = -1;
    private int activeNoticeRow = -1;
    private int activeEndRow = -1;

    private int localHeaderRow = -1;
    private int localEditMessageRow = -1;
    private int localEditTimeRow = -1;
    private int localEditAvatarRow = -1;
    private int localEditBioRow = -1;
    private int localStarsRow = -1;
    private int localGramRow = -1;
    private int localClearGiftsRow = -1;
    private int localNoticeRow = -1;
    private int localEndRow = -1;

    private int videoHeaderRow = -1;
    private int builtinCameraRow = -1;
    private int selectBuiltinVideosRow = -1;
    // 位于启动内置相机和视频声音之间，直接打开独立的通话专区。
    private int callCameraFeatureRow = -1;
    private int builtinVideoSoundRow = -1;
    private int builtinRoundVideoRow = -1;
    private int builtinSquareVideoRow = -1;
    private int builtinRectangleVideoRow = -1;
    private int viewBuiltinVideosRow = -1;
    private int deleteBuiltinVideosRow = -1;
    private int videoToGifRow = -1;
    private int videoNoticeRow = -1;
    private int videoEndRow = -1;

    private int cleanupHeaderRow = -1;
    private int clearBotsRow = -1;
    private int leaveGroupsRow = -1;
    private int clearContactsRow = -1;
    private int clearChatsRow = -1;
    private int resetProfileRow = -1;
    private int clearDeletedAccountsRow = -1;
    private int clearMessagesByTimeRow = -1;
    private int clearAllRow = -1;
    private int cleanupNoticeRow = -1;
    private int cleanupEndRow = -1;

    private int privacyHeaderRow = -1;
    private int createPrivacyFolderRow = -1;
    private int managePrivacyChatsRow = -1;
    private int changePrivacyPasswordRow = -1;
    private int forgotPrivacyPasswordRow = -1;
    private int deletePrivacyFolderRow = -1;
    private int privacyNoticeRow = -1;
    private int privacyEndRow = -1;

    private int blockHeaderRow = -1;
    private int blockBasicHeaderRow = -1;
    private int blockKeywordHeaderRow = -1;
    private int blockListHeaderRow = -1;
    private int blockCategoryHeaderRow = -1;
    private int blockDataHeaderRow = -1;
    private int blockBoxHeaderRow = -1;
    private int blockMasterRow = -1;
    private int blockMutualGroupMessagesRow = -1;
    private int blockDispositionRow = -1;
    private int blockExcludeWordsRow = -1;
    private int blockWhitelistContactsRow = -1;
    private int blockWhitelistRow = -1;
    private int blockBlacklistRow = -1;
    private int blockBoxRow = -1;
    private int blockCategoryRow = -1;
    private int blockCategoryPresetRow = -1;
    private final int[] blockCategoryRows = new int[HuanghunBlockHelper.CATEGORIES.size()];
    // Display order by harm: fraud/gambling/porn first, then monetised spam.
    private static final int[] BLOCK_CATEGORY_ORDER = {2, 0, 1, 3, 5, 4, 6};
    private int blockHiddenDialogsRow = -1;
    private int blockImportExportRow = -1;
    private int blockNoticeRow = -1;
    private int blockEndRow = -1;
    private int comebackHeaderRow = -1;
    private int comebackFeatureRow = -1;
    private int comebackNoticeRow = -1;
    private int comebackEndRow = -1;

    // The key is the row's position on the full page, not its position in a
    // section. Long-press links are opened by SettingsHelper on the full page.
    private int addExtensionRow(Section rowSection, int fullPagePosition) {
        if (section != null && section != rowSection) {
            return -1;
        }
        return addRow(String.valueOf(fullPagePosition));
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        // The base implementation clears rowMap but not its reverse map.
        rowMapReverse.clear();

        comebackHeaderRow = addExtensionRow(Section.COMEBACK, 0);
        comebackFeatureRow = addExtensionRow(Section.COMEBACK, 1);
        comebackNoticeRow = addExtensionRow(Section.COMEBACK, 2);
        comebackEndRow = addExtensionRow(Section.COMEBACK, 3);

        specialAttentionHeaderRow = addExtensionRow(Section.ATTENTION, 4);
        specialAttentionEnabledRow = addExtensionRow(Section.ATTENTION, 5);
        specialAttentionNoticeRow = addExtensionRow(Section.ATTENTION, 6);
        specialAttentionEndRow = addExtensionRow(Section.ATTENTION, 7);

        signInHeaderRow = addExtensionRow(Section.SIGN_IN, 8);
        signInEnabledRow = addExtensionRow(Section.SIGN_IN, 9);
        signInFunctionRow = addExtensionRow(Section.SIGN_IN, 10);
        signInNoticeRow = addExtensionRow(Section.SIGN_IN, 11);
        signInEndRow = addExtensionRow(Section.SIGN_IN, 12);

        activeHeaderRow = addExtensionRow(Section.ACTIVE, 13);
        activeEnabledRow = addExtensionRow(Section.ACTIVE, 14);
        activeDirectionRow = addExtensionRow(Section.ACTIVE, 15);
        activeTargetRow = addExtensionRow(Section.ACTIVE, 16);
        activeEmojiRow = addExtensionRow(Section.ACTIVE, 17);
        activeNoticeRow = addExtensionRow(Section.ACTIVE, 18);
        activeEndRow = addExtensionRow(Section.ACTIVE, 19);

        localHeaderRow = addExtensionRow(Section.LOCAL, 20);
        localEditMessageRow = addExtensionRow(Section.LOCAL, 21);
        localEditTimeRow = addExtensionRow(Section.LOCAL, 22);
        localEditAvatarRow = addExtensionRow(Section.LOCAL, 23);
        localEditBioRow = addExtensionRow(Section.LOCAL, 24);
        localStarsRow = addExtensionRow(Section.LOCAL, 25);
        localGramRow = addExtensionRow(Section.LOCAL, 26);
        localClearGiftsRow = addExtensionRow(Section.LOCAL, 27);
        localNoticeRow = addExtensionRow(Section.LOCAL, 28);
        localEndRow = addExtensionRow(Section.LOCAL, 29);

        videoHeaderRow = addExtensionRow(Section.VIDEO, 30);
        builtinCameraRow = addExtensionRow(Section.VIDEO, 31);
        selectBuiltinVideosRow = addExtensionRow(Section.VIDEO, 32);
        callCameraFeatureRow = addExtensionRow(Section.VIDEO, 33);
        builtinVideoSoundRow = addExtensionRow(Section.VIDEO, 34);
        builtinRoundVideoRow = addExtensionRow(Section.VIDEO, 35);
        builtinSquareVideoRow = addExtensionRow(Section.VIDEO, 36);
        builtinRectangleVideoRow = addExtensionRow(Section.VIDEO, 83);
        viewBuiltinVideosRow = addExtensionRow(Section.VIDEO, 37);
        deleteBuiltinVideosRow = addExtensionRow(Section.VIDEO, 38);
        videoToGifRow = addExtensionRow(Section.VIDEO, 39);
        videoNoticeRow = addExtensionRow(Section.VIDEO, 40);
        videoEndRow = addExtensionRow(Section.VIDEO, 41);

        cleanupHeaderRow = addExtensionRow(Section.CLEANUP, 42);
        clearBotsRow = addExtensionRow(Section.CLEANUP, 43);
        leaveGroupsRow = addExtensionRow(Section.CLEANUP, 44);
        clearContactsRow = addExtensionRow(Section.CLEANUP, 45);
        clearChatsRow = addExtensionRow(Section.CLEANUP, 46);
        resetProfileRow = addExtensionRow(Section.CLEANUP, 47);
        clearDeletedAccountsRow = addExtensionRow(Section.CLEANUP, 48);
        clearMessagesByTimeRow = addExtensionRow(Section.CLEANUP, 49);
        clearAllRow = addExtensionRow(Section.CLEANUP, 50);
        cleanupNoticeRow = addExtensionRow(Section.CLEANUP, 51);
        cleanupEndRow = addExtensionRow(Section.CLEANUP, 52);

        privacyHeaderRow = addExtensionRow(Section.PRIVACY, 53);
        createPrivacyFolderRow = addExtensionRow(Section.PRIVACY, 54);
        managePrivacyChatsRow = addExtensionRow(Section.PRIVACY, 55);
        changePrivacyPasswordRow = addExtensionRow(Section.PRIVACY, 56);
        forgotPrivacyPasswordRow = addExtensionRow(Section.PRIVACY, 57);
        deletePrivacyFolderRow = addExtensionRow(Section.PRIVACY, 58);
        privacyNoticeRow = addExtensionRow(Section.PRIVACY, 59);
        privacyEndRow = addExtensionRow(Section.PRIVACY, 60);

        // Blocking zone reads as one pipeline, top to bottom:
        // 1 master/exemptions -> 2 category rules (the only word rules;
        // gambling+fraud on by default) -> 3 hit disposition ->
        // 4 white/black lists -> 5 box/hidden dialogs -> 6 data.
        // A single spammer only blocks the person; whole-group hiding
        // needs the group itself to score as a category group.
        blockHeaderRow = addExtensionRow(Section.BLOCK, 61);
        blockBasicHeaderRow = addExtensionRow(Section.BLOCK, 62);
        blockMasterRow = addExtensionRow(Section.BLOCK, 82);
        blockWhitelistContactsRow = addExtensionRow(Section.BLOCK, 65);
        blockMutualGroupMessagesRow = addExtensionRow(Section.BLOCK, 64);
        blockCategoryHeaderRow = addExtensionRow(Section.BLOCK, 75);
        blockCategoryPresetRow = addExtensionRow(Section.BLOCK, 85);
        for (int i = 0; i < BLOCK_CATEGORY_ORDER.length; i++) {
            blockCategoryRows[BLOCK_CATEGORY_ORDER[i]] = addExtensionRow(Section.BLOCK, 86 + i);
        }
        blockCategoryRow = addExtensionRow(Section.BLOCK, 76);
        blockKeywordHeaderRow = addExtensionRow(Section.BLOCK, 66);
        blockDispositionRow = addExtensionRow(Section.BLOCK, 70);
        blockExcludeWordsRow = addExtensionRow(Section.BLOCK, 69);
        blockListHeaderRow = addExtensionRow(Section.BLOCK, 71);
        blockWhitelistRow = addExtensionRow(Section.BLOCK, 73);
        blockBlacklistRow = addExtensionRow(Section.BLOCK, 72);
        blockBoxHeaderRow = addExtensionRow(Section.BLOCK, 84);
        blockBoxRow = addExtensionRow(Section.BLOCK, 74);
        blockHiddenDialogsRow = addExtensionRow(Section.BLOCK, 77);
        blockDataHeaderRow = addExtensionRow(Section.BLOCK, 78);
        blockImportExportRow = addExtensionRow(Section.BLOCK, 79);
        blockNoticeRow = addExtensionRow(Section.BLOCK, 80);
        blockEndRow = addExtensionRow(Section.BLOCK, 81);
    }

    @Override
    public boolean onFragmentCreate() {
        final boolean result = super.onFragmentCreate();
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.starBalanceUpdated);
        return result;
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.starBalanceUpdated);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starBalanceUpdated) {
            notifyLocalRows();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        notifyActiveRows();
        notifyLocalRows();
        notifyVideoRows();
        notifyPrivacyRows();
    }

    @Override
    protected String getActionBarTitle() {
        if (section == null) {
            return getString(R.string.HuanghunExtensions);
        }
        switch (section) {
            case COMEBACK: return getString(R.string.hh_ext_search_section_comeback);
            case ATTENTION: return getString(R.string.hh_ext_search_section_special_attention);
            case SIGN_IN: return getString(R.string.hh_ext_search_section_sign_in);
            case ACTIVE: return getString(R.string.hh_ext_search_section_active);
            case LOCAL: return getString(R.string.hh_ext_search_section_local);
            case VIDEO: return getString(R.string.hh_ext_search_section_video);
            case PRIVACY: return getString(R.string.hh_ext_search_section_privacy);
            case BLOCK: return getString(R.string.HuanghunBlockZone);
            case CLEANUP: return getString(R.string.HuanghunCleanupZone);
            default: return getString(R.string.HuanghunExtensions);
        }
    }

    @Override
    protected String getKey() {
        return "extensions";
    }

    @Override
    protected String getBackupValue(int position) {
        if (position < 0 || position >= rowCount) return null;
        if (position == activeEnabledRow) return Boolean.toString(NekoConfig.huanghunActiveZoneEnabled.Bool());
        if (position == localEditMessageRow) return Boolean.toString(NekoConfig.huanghunLocalEditMessage.Bool());
        if (position == localEditTimeRow) return Boolean.toString(NekoConfig.huanghunLocalEditTime.Bool());
        if (position == localEditAvatarRow) return Boolean.toString(NekoConfig.huanghunLocalEditAvatar.Bool());
        if (position == localEditBioRow) return Boolean.toString(NekoConfig.huanghunLocalEditBio.Bool());
        if (position == localStarsRow) return Long.toString(LocalStarsHelper.getBalance(currentAccount));
        if (position == localGramRow) return Long.toString(LocalGramHelper.getBalance(currentAccount));
        if (position == builtinCameraRow) return Boolean.toString(NekoConfig.huanghunBuiltinCameraEnabled.Bool());
        if (position == builtinVideoSoundRow) return Boolean.toString(NekoConfig.huanghunBuiltinVideoSound.Bool());
        if (position == builtinRoundVideoRow) return Boolean.toString(NekoConfig.huanghunBuiltinRoundVideo.Bool());
        if (position == builtinSquareVideoRow) return Boolean.toString(NekoConfig.huanghunBuiltinSquareVideo.Bool());
        if (position == builtinRectangleVideoRow) return Boolean.toString(NekoConfig.huanghunBuiltinRectangleVideo.Bool());
        if (position == videoToGifRow) return Boolean.toString(NekoConfig.huanghunVideoToGif.Bool());
        if (position == blockMasterRow) return Boolean.toString(HuanghunBlockHelper.isMasterEnabled(currentAccount));
        if (position == blockMutualGroupMessagesRow) return Boolean.toString(NekoConfig.huanghunBlockMutualGroupMessages.Bool());
        return null;
    }

    @Override
    protected boolean applyBackupValue(int position, String value) {
        if (position < 0 || position >= rowCount) return false;
        try {
            boolean enabled = Boolean.parseBoolean(value);
            if (position == activeEnabledRow) NekoConfig.huanghunActiveZoneEnabled.setConfigBool(enabled);
            else if (position == localEditMessageRow) NekoConfig.huanghunLocalEditMessage.setConfigBool(enabled);
            else if (position == localEditTimeRow) NekoConfig.huanghunLocalEditTime.setConfigBool(enabled);
            else if (position == localEditAvatarRow) NekoConfig.huanghunLocalEditAvatar.setConfigBool(enabled);
            else if (position == localEditBioRow) NekoConfig.huanghunLocalEditBio.setConfigBool(enabled);
            else if (position == builtinCameraRow) NekoConfig.huanghunBuiltinCameraEnabled.setConfigBool(enabled);
            else if (position == builtinVideoSoundRow) NekoConfig.huanghunBuiltinVideoSound.setConfigBool(enabled);
            else if (position == builtinRoundVideoRow) NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(enabled);
            else if (position == builtinSquareVideoRow) NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(enabled);
            else if (position == builtinRectangleVideoRow) NekoConfig.huanghunBuiltinRectangleVideo.setConfigBool(enabled);
            else if (position == videoToGifRow) NekoConfig.huanghunVideoToGif.setConfigBool(enabled);
            else if (position == blockMasterRow) HuanghunBlockHelper.setMasterEnabled(currentAccount, enabled);
            else if (position == blockMutualGroupMessagesRow) NekoConfig.huanghunBlockMutualGroupMessages.setConfigBool(enabled);
            else if (position == localStarsRow) LocalStarsHelper.setBalance(currentAccount, Math.max(0L, Long.parseLong(value)));
            else if (position == localGramRow) LocalGramHelper.setBalance(currentAccount, Math.max(0L, Long.parseLong(value)));
            else return false;
            notifyLocalRows();
            notifyVideoRows();
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position < 0 || position >= rowCount) return;
        if (position == comebackFeatureRow) {
            presentFragment(new HuanghunComebackActivity());
            return;
        }
        if (position == specialAttentionEnabledRow) {
            boolean enabled = NekoConfig.huanghunSpecialAttentionEnabled.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.huanghunSpecialAttentionChanged);
            return;
        }
        if (position == signInEnabledRow) {
            boolean enabled = HuanghunSignInHelper.isEnabled(currentAccount);
            HuanghunSignInHelper.setEnabled(currentAccount, !enabled);
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(!enabled);
            return;
        }
        if (position == signInFunctionRow) {
            presentFragment(new HuanghunSignInActivity());
            return;
        }
        if (position == activeEnabledRow) {
            boolean enabled = NekoConfig.huanghunActiveZoneEnabled.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            return;
        }
        if (position == activeDirectionRow) {
            showActiveDirectionDialog();
            return;
        }
        if (position == activeTargetRow) {
            showActiveTargetDialog();
            return;
        }
        if (position == activeEmojiRow) {
            showActiveEmojiDialog(view);
            return;
        }
        if (position == localEditMessageRow) {
            boolean enabled = NekoConfig.huanghunLocalEditMessage.toggleConfigBool();
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(enabled);
            return;
        }
        if (position == localEditTimeRow) {
            boolean enabled = NekoConfig.huanghunLocalEditTime.toggleConfigBool();
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(enabled);
            return;
        }
        if (position == localEditAvatarRow) {
            boolean enabled = NekoConfig.huanghunLocalEditAvatar.toggleConfigBool();
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(enabled);
            return;
        }
        if (position == localEditBioRow) {
            boolean enabled = NekoConfig.huanghunLocalEditBio.toggleConfigBool();
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(enabled);
            return;
        }
        if (position == localStarsRow) {
            showLocalStarsDialog();
            return;
        }
        if (position == localGramRow) {
            showLocalGramDialog();
            return;
        }
        if (position == localClearGiftsRow) {
            showClearLocalGiftsDialog();
            return;
        }
        if (position == builtinCameraRow) {
            boolean enabled = NekoConfig.huanghunBuiltinCameraEnabled.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            if (enabled && HuanghunVideoLibraryHelper.getVideoCount(ApplicationLoader.applicationContext, currentAccount) == 0) {
                showVideoInfo("请先选取视频", "已开启内置相机。请先点击“选取内置视频”导入至少一个视频，录制视频时才会使用预置视频。\n\n关闭此开关后，录制视频会完全恢复 Telegram 官方真实录制。\n");
            }
            return;
        }
        if (position == selectBuiltinVideosRow) {
            chooseBuiltinVideos();
            return;
        }
        if (position == callCameraFeatureRow) {
            presentFragment(new HuanghunCallSettingsActivity());
            return;
        }
        if (position == builtinVideoSoundRow) {
            boolean enabled = NekoConfig.huanghunBuiltinVideoSound.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            return;
        }
        if (position == builtinRoundVideoRow) {
            boolean enabled = !NekoConfig.huanghunBuiltinRoundVideo.Bool();
            NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(enabled);
            // 圆形与方形模式可以同时关闭，但一旦开启其中一个必须关闭另一个。
            if (enabled) {
                NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(false);
                NekoConfig.huanghunBuiltinRectangleVideo.setConfigBool(false);
            }
            notifyVideoRows();
            return;
        }
        if (position == builtinSquareVideoRow) {
            boolean enabled = !NekoConfig.huanghunBuiltinSquareVideo.Bool();
            NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(enabled);
            // 方形模式开启时自动关闭圆形模式；关闭方形时不强制开启圆形。
            if (enabled) {
                NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(false);
                NekoConfig.huanghunBuiltinRectangleVideo.setConfigBool(false);
            }
            notifyVideoRows();
            return;
        }
        if (position == builtinRectangleVideoRow) {
            boolean enabled = !NekoConfig.huanghunBuiltinRectangleVideo.Bool();
            NekoConfig.huanghunBuiltinRectangleVideo.setConfigBool(enabled);
            if (enabled) {
                NekoConfig.huanghunBuiltinRoundVideo.setConfigBool(false);
                NekoConfig.huanghunBuiltinSquareVideo.setConfigBool(false);
            }
            notifyVideoRows();
            return;
        }
        if (position == viewBuiltinVideosRow) {
            presentFragment(new HuanghunVideoLibraryActivity(false));
            return;
        }
        if (position == deleteBuiltinVideosRow) {
            presentFragment(new HuanghunVideoLibraryActivity(true));
            return;
        }
        if (position == videoToGifRow) {
            boolean enabled = NekoConfig.huanghunVideoToGif.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            return;
        }
        if (position == createPrivacyFolderRow) {
            showCreatePrivacyFolderDialog();
            return;
        }
        if (position == managePrivacyChatsRow) {
            openPrivacyChats();
            return;
        }
        if (position == changePrivacyPasswordRow) {
            showChangePrivacyPassword();
            return;
        }
        if (position == forgotPrivacyPasswordRow) {
            showForgotPrivacyPassword();
            return;
        }
        if (position == deletePrivacyFolderRow) {
            showDeletePrivacyFolder();
            return;
        }
        if (position == blockMasterRow) {
            boolean enabled = !HuanghunBlockHelper.isMasterEnabled(currentAccount);
            HuanghunBlockHelper.setMasterEnabled(currentAccount, enabled);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            return;
        }
        if (position == blockMutualGroupMessagesRow) {
            boolean enabled = NekoConfig.huanghunBlockMutualGroupMessages.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            HuanghunBlockHelper.notifyChanged(currentAccount);
            return;
        }
        if (position == blockDispositionRow) {
            showBlockDispositionDialog();
            return;
        }
        if (position == blockExcludeWordsRow) {
            showBlockExcludeWordsDialog();
            return;
        }
        if (position == blockWhitelistContactsRow) {
            boolean enabled = !HuanghunBlockHelper.isWhitelistContacts(currentAccount);
            HuanghunBlockHelper.setWhitelistContacts(currentAccount, enabled);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            return;
        }
        if (position == blockWhitelistRow) {
            showBlockWhitelistDialog();
            return;
        }
        if (position == blockBlacklistRow) {
            showBlockBlacklistDialog();
            return;
        }
        if (position == blockBoxRow) {
            showBlockBoxDialog();
            return;
        }
        if (position == blockCategoryPresetRow) {
            showBlockCategoryPresetDialog();
            return;
        }
        int categoryIndex = blockCategoryIndexForRow(position);
        if (categoryIndex >= 0) {
            HuanghunBlockHelper.Category category = HuanghunBlockHelper.CATEGORIES.get(categoryIndex);
            boolean enabled = !HuanghunBlockHelper.isCategoryEnabled(currentAccount, category.id);
            HuanghunBlockHelper.setCategoryEnabled(currentAccount, category.id, enabled);
            if (view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(enabled);
            notifyExistingRow(blockCategoryPresetRow);
            notifyExistingRow(blockCategoryRow);
        notifyExistingRow(blockCategoryPresetRow);
        for (int row : blockCategoryRows) notifyExistingRow(row);
            return;
        }
        if (position == blockCategoryRow) {
            showBlockCategoryDialog();
            return;
        }
        if (position == blockHiddenDialogsRow) {
            showBlockHiddenDialogsDialog();
            return;
        }
        if (position == blockImportExportRow) {
            showBlockImportExportDialog();
            return;
        }

        HuanghunExtensionHelper.CleanupAction action = null;
        if (position == clearBotsRow) {
            action = HuanghunExtensionHelper.CleanupAction.BOT_INTERACTIONS;
        } else if (position == leaveGroupsRow) {
            action = HuanghunExtensionHelper.CleanupAction.GROUPS;
        } else if (position == clearContactsRow) {
            action = HuanghunExtensionHelper.CleanupAction.CONTACTS;
        } else if (position == clearChatsRow) {
            action = HuanghunExtensionHelper.CleanupAction.CHATS;
        } else if (position == resetProfileRow) {
            action = HuanghunExtensionHelper.CleanupAction.PROFILE;
        } else if (position == clearDeletedAccountsRow) {
            action = HuanghunExtensionHelper.CleanupAction.DELETED_ACCOUNTS;
        } else if (position == clearMessagesByTimeRow) {
            showTimeRangeCleanupDialog();
            return;
        } else if (position == clearAllRow) {
            action = HuanghunExtensionHelper.CleanupAction.ALL;
        }
        if (action != null) {
            showCleanupConfirmation(action);
            return;
        }

    }

    private void chooseBuiltinVideos() {
        if (getParentActivity() == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_HUANGHUN_BUILTIN_VIDEOS);
        } catch (Throwable e) {
            FileLog.e(e);
            showVideoInfo("无法选择视频", "无法打开系统视频选择器，请稍后重试。\n");
        }
    }

    private void importBuiltinVideos(ArrayList<Uri> sources) {
        if (sources == null || sources.isEmpty() || getParentActivity() == null) {
            showVideoInfo("导入失败", "未读取到所选视频，请重新选择。\n");
            return;
        }
        AlertDialog progress = new AlertDialog(getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
        progress.setMessage("正在保存并验证所选视频，请稍候。\n");
        progress.setCancelable(false);
        showDialog(progress);
        final int account = currentAccount;
        Utilities.globalQueue.postRunnable(() -> {
            HuanghunVideoLibraryHelper.ImportResult result;
            try {
                result = HuanghunVideoLibraryHelper.importVideos(ApplicationLoader.applicationContext, account, sources);
            } catch (Throwable e) {
                FileLog.e(e);
                ArrayList<String> errors = new ArrayList<>();
                String message = e.getMessage();
                errors.add(message == null || message.length() == 0 ? "视频导入失败，请稍后重试。" : message);
                result = new HuanghunVideoLibraryHelper.ImportResult(0, errors);
            }
            final HuanghunVideoLibraryHelper.ImportResult importResult = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (progress.isShowing()) {
                    progress.dismiss();
                }
                notifyVideoRows();
                if (importResult.importedCount > 0) {
                    String message = "已导入 " + importResult.importedCount + " 个内置视频。";
                    if (importResult.hasErrors()) {
                        message += "部分文件未能导入。";
                    }
                    BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, message).show();
                } else {
                    String message = importResult.errors.isEmpty() ? "所选视频无法导入，请更换视频后重试。" : importResult.errors.get(0);
                    showVideoInfo("导入失败", message);
                }
            });
        });
    }

    private void showVideoInfo(String title, String message) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_HUANGHUN_BUILTIN_VIDEOS && resultCode == Activity.RESULT_OK) {
            ArrayList<Uri> sources = new ArrayList<>();
            if (data != null) {
                ClipData clipData = data.getClipData();
                if (clipData != null) {
                    for (int i = 0; i < clipData.getItemCount(); i++) {
                        Uri uri = clipData.getItemAt(i).getUri();
                        if (uri != null && !sources.contains(uri)) {
                            sources.add(uri);
                        }
                    }
                }
                Uri singleUri = data.getData();
                if (singleUri != null && !sources.contains(singleUri)) {
                    sources.add(singleUri);
                }
            }
            importBuiltinVideos(sources);
            return;
        }
        super.onActivityResultFragment(requestCode, resultCode, data);
    }

    private void notifyExistingRow(int position) {
        if (listAdapter != null && position >= 0 && position < rowCount) {
            listAdapter.notifyItemChanged(position);
        }
    }

    private void notifyVideoRows() {
        notifyExistingRow(builtinCameraRow);
        notifyExistingRow(selectBuiltinVideosRow);
        notifyExistingRow(callCameraFeatureRow);
        notifyExistingRow(builtinVideoSoundRow);
        notifyExistingRow(builtinRoundVideoRow);
        notifyExistingRow(builtinSquareVideoRow);
        notifyExistingRow(builtinRectangleVideoRow);
        notifyExistingRow(viewBuiltinVideosRow);
        notifyExistingRow(deleteBuiltinVideosRow);
    }

    private void showCleanupConfirmation(HuanghunExtensionHelper.CleanupAction action) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle("确认清理")
                .setMessage(getCleanupConfirmationMessage(action))
                .setNegativeButton("取消", null)
                .setPositiveButton("确认清理", (d, which) -> executeCleanupDirectly(action))
                .create();
        showDialog(dialog);
    }

    private String getCleanupConfirmationMessage(HuanghunExtensionHelper.CleanupAction action) {
        String target;
        switch (action) {
            case BOT_INTERACTIONS:
                target = "清除当前账号与机器人的全部交互数据";
                break;
            case GROUPS:
                target = "删除群聊和频道的聊天记录，并尝试退出相关群组或频道";
                break;
            case CONTACTS:
                target = "删除当前账号的所有联系人";
                break;
            case CHATS:
                target = "删除当前账号的所有聊天记录";
                break;
            case PROFILE:
                target = "清空当前账号的用户名、个人资料和动态信息";
                break;
            case DELETED_ACCOUNTS:
                target = "删除已注销账号的聊天记录与会话";
                break;
            case ALL:
            default:
                target = "执行清理专区列出的全部清理操作";
                break;
        }
        return "确认要" + target + "吗？\n\n点击“确认清理”后将立即开始执行；点击“取消”则不会进行任何清理。";
    }

    private void showActiveDirectionDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        String[] items = {"对方消息", "自己消息", "对方和自己"};
        int checked = Math.max(0, Math.min(2, NekoConfig.huanghunActiveZoneDirection.Int()));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("点赞消息方向")
                .setItems(items, (dialog, which) -> {
                    NekoConfig.huanghunActiveZoneDirection.setConfigInt(which);
                    dialog.dismiss();
                    notifyActiveRows();
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void showActiveTargetDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        String[] items = {"全部对象", "群或频道", "用户（联系人、非联系人、机器人）", "指定用户"};
        int checked = NekoConfig.huanghunActiveZoneTargetMode.Int() == HuanghunActiveZoneHelper.TARGET_SELECTED
                ? 3
                : Math.max(0, Math.min(2, NekoConfig.huanghunActiveZonePeerScope.Int()));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("点赞对象")
                .setMessage("请选择需要自动点赞的对象范围。选择“指定用户”后，可批量输入用户 ID 或用户名。")
                .setItems(items, (dialog, which) -> {
                    if (which < 3) {
                        NekoConfig.huanghunActiveZoneTargetMode.setConfigInt(HuanghunActiveZoneHelper.TARGET_ALL);
                        NekoConfig.huanghunActiveZonePeerScope.setConfigInt(which);
                        dialog.dismiss();
                        notifyActiveRows();
                    } else {
                        dialog.dismiss();
                        showActiveUserInputDialog();
                    }
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void selectActiveUser() {
        Bundle args = new Bundle();
        args.putBoolean("onlyUsers", true);
        args.putBoolean("destroyAfterSelect", true);
        args.putBoolean("returnAsResult", true);
        args.putBoolean("allowBots", true);
        args.putBoolean("allowSelf", true);
        ContactsActivity contactsActivity = new ContactsActivity(args);
        contactsActivity.setDelegate((user, param, activity) -> {
            String current = NekoConfig.huanghunActiveZoneTargetUsers.String();
            String id = String.valueOf(user.id);
            ArrayList<String> users = new ArrayList<>();
            if (current != null && !current.trim().isEmpty()) {
                for (String value : current.split(",")) {
                    value = value.trim();
                    if (!value.isEmpty() && !users.contains(value)) users.add(value);
                }
            }
            if (!users.contains(id)) users.add(id);
            NekoConfig.huanghunActiveZoneTargetUsers.setConfigString(android.text.TextUtils.join(",", users));
            NekoConfig.huanghunActiveZoneTargetMode.setConfigInt(HuanghunActiveZoneHelper.TARGET_SELECTED);
            activity.removeSelfFromStack();
            notifyActiveRows();
        });
        presentFragment(contactsActivity);
    }

    private void showActiveUserInputDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setSingleLine(false);
        input.setMinLines(5);
        input.setMaxLines(10);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        input.setHint("每行一个用户 ID 或用户名\n例如：\n123456789\n@username");
        input.setText(NekoConfig.huanghunActiveZoneTargetUsers.String());
        input.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("指定用户")
                .setMessage("支持批量输入：默认一行一个用户 ID 或用户名，也兼容逗号和分号分隔。")
                .setView(input)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.OK), (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    NekoConfig.huanghunActiveZoneTargetUsers.setConfigString(value);
                    NekoConfig.huanghunActiveZoneTargetMode.setConfigInt(value.isEmpty() ? HuanghunActiveZoneHelper.TARGET_ALL : HuanghunActiveZoneHelper.TARGET_SELECTED);
                    notifyActiveRows();
                })
                .create());
    }

    private void showLocalStarsDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHint("例如：1000");
        input.setText(String.valueOf(LocalStarsHelper.getBalance(currentAccount)));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("定义星星数量")
                .setMessage("这里只修改当前账号的本地虚拟星星余额，仅用于本地购买测试，无法真实购买、充值或扣款。")
                .setView(input)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.OK), (dialog, which) -> {
                    try {
                        long value = Math.max(0L, Math.min(9_999_999_999L, Long.parseLong(input.getText().toString().trim())));
                        LocalStarsHelper.setBalance(currentAccount, value);
                        notifyLocalRows();
                    } catch (Throwable ignore) {
                        showVideoInfo("输入无效", "星星数量必须是非负整数。\n");
                    }
                })
                .create());
    }

    private void showLocalGramDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHint("例如：100");
        input.setText(String.valueOf(LocalGramHelper.getBalance(currentAccount)));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("定义我的 Gram")
                .setMessage("设置当前账号的本地 Gram 余额。购买需要 Gram 的礼物时只从此余额扣除，不会发起真实支付。")
                .setView(input)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.OK), (dialog, which) -> {
                    try {
                        long value = Math.max(0L, Math.min(9_999_999_999L, Long.parseLong(input.getText().toString().trim())));
                        LocalGramHelper.setBalance(currentAccount, value);
                        notifyLocalRows();
                    } catch (Throwable ignore) {
                        showVideoInfo("输入无效", "Gram 数量必须是非负整数。\\n");
                    }
                })
                .create());
    }

    private void showClearLocalGiftsDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        String summary = LocalProfileGiftHelper.getCurrentMountedGiftSummary();
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("清空本地虚拟礼物")
                .setMessage("当前账号" + summary + "\n\n是否清除全部这些购买的虚拟礼物？此操作只清除本机记录，不会影响 Telegram 真实礼物或账户数据。")
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton("清除全部", (dialog, which) -> {
                    final long userId = getUserConfig().getClientUserId();
                    LocalProfileGiftHelper.clear(userId);
                    LocalProfileGiftHelper.notifyProfileGiftChanged(currentAccount, userId);
                    notifyLocalRows();
                    BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, "已清空本地虚拟礼物记录。").show();
                })
                .create());
    }

    private void notifyLocalRows() {
        notifyExistingRow(localEditMessageRow);
        notifyExistingRow(localEditTimeRow);
        notifyExistingRow(localEditAvatarRow);
        notifyExistingRow(localEditBioRow);
        notifyExistingRow(localStarsRow);
        notifyExistingRow(localGramRow);
        notifyExistingRow(localClearGiftsRow);
    }

    private void showActiveEmojiDialog(View anchor) {
        Context context = getParentActivity();
        if (context == null || activeEmojiDialog != null) return;

        final SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow[] popup = new SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow[1];
        SelectAnimatedEmojiDialog popupLayout = new SelectAnimatedEmojiDialog(this, context, false, 0,
                SelectAnimatedEmojiDialog.TYPE_SET_DEFAULT_REACTION, resourceProvider) {
            @Override
            protected void onReactionClick(SelectAnimatedEmojiDialog.ImageViewEmoji emojiView, ReactionsLayoutInBubble.VisibleReaction reaction) {
                if (reaction == null || TextUtils.isEmpty(reaction.emojicon)) return;
                NekoConfig.huanghunActiveZoneEmoji.setConfigString(LocalMessageReactionHelper.encodeEmoji(reaction.emojicon));
                notifyActiveRows();
                if (popup[0] != null) popup[0].dismiss();
            }

            @Override
            protected void onEmojiSelected(View emojiView, Long documentId, TLRPC.Document document, TL_stars.TL_starGiftUnique gift, Integer until) {
                if (documentId == null || documentId <= 0) return;
                NekoConfig.huanghunActiveZoneEmoji.setConfigString(LocalMessageReactionHelper.encodeCustomEmoji(documentId));
                notifyActiveRows();
                if (popup[0] != null) popup[0].dismiss();
            }
        };
        String current = NekoConfig.huanghunActiveZoneEmoji.String();
        if (!TextUtils.isEmpty(current) && current.startsWith("custom:")) {
            try {
                popupLayout.setSelected(Long.parseLong(current.substring("custom:".length())));
            } catch (NumberFormatException ignore) {
            }
        }
        List<TLRPC.TL_availableReaction> availableReactions = MediaDataController.getInstance(currentAccount).getEnabledReactionsList();
        ArrayList<ReactionsLayoutInBubble.VisibleReaction> reactions = new ArrayList<>();
        for (TLRPC.TL_availableReaction available : availableReactions) {
            ReactionsLayoutInBubble.VisibleReaction reaction = new ReactionsLayoutInBubble.VisibleReaction();
            reaction.emojicon = available.reaction;
            reactions.add(reaction);
        }
        popupLayout.setRecentReactions(reactions);
        popupLayout.setSaveState(3);
        popup[0] = activeEmojiDialog = new SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow(popupLayout,
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT) {
            @Override
            public void dismiss() {
                super.dismiss();
                activeEmojiDialog = null;
            }
        };
        popup[0].showAsDropDown(anchor, 0, -Math.min(AndroidUtilities.dp(420), AndroidUtilities.displaySize.y * 3 / 4),
                Gravity.TOP | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT));
        popup[0].dimBehind();
    }

    private String getActiveEmojiSummary() {
        String reaction = NekoConfig.huanghunActiveZoneEmoji.String();
        return !TextUtils.isEmpty(reaction) && reaction.startsWith("custom:")
                ? "自定义表情（仅本机展示）"
                : (TextUtils.isEmpty(reaction) ? "👍" : reaction);
    }

    private String getActiveDirectionSummary() {
        switch (NekoConfig.huanghunActiveZoneDirection.Int()) {
            case HuanghunActiveZoneHelper.DIRECTION_SELF:
                return "自己消息";
            case HuanghunActiveZoneHelper.DIRECTION_BOTH:
                return "对方和自己";
            case HuanghunActiveZoneHelper.DIRECTION_OTHER:
            default:
                return "对方消息";
        }
    }

    private void notifyActiveRows() {
        notifyExistingRow(activeEnabledRow);
        notifyExistingRow(activeDirectionRow);
        notifyExistingRow(activeTargetRow);
        notifyExistingRow(activeEmojiRow);
    }

    // ------------------------------------------------ Huanghun blocking zone UI

    private void notifyBlockRows() {
        notifyExistingRow(blockDispositionRow);
        notifyExistingRow(blockExcludeWordsRow);
        notifyExistingRow(blockWhitelistContactsRow);
        notifyExistingRow(blockWhitelistRow);
        notifyExistingRow(blockBlacklistRow);
        notifyExistingRow(blockBoxRow);
        notifyExistingRow(blockCategoryRow);
        notifyExistingRow(blockHiddenDialogsRow);
        notifyExistingRow(blockImportExportRow);
    }

    private void showBlockInfo(String title, String message) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    private void showBlockItems(String title, String[] items, java.util.function.IntConsumer onClick) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle(title)
                .setItems(items, (dialog, which) -> onClick.accept(which))
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void copyToClipboard(String label, String text) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, "已复制到剪贴板，可粘贴保存或导入。").show();
        }
    }

    private String clipboardText() {
        Context context = getParentActivity();
        if (context == null) {
            return "";
        }
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.hasPrimaryClip()
                && clipboard.getPrimaryClip() != null
                && clipboard.getPrimaryClip().getItemCount() > 0) {
            CharSequence text = clipboard.getPrimaryClip().getItemAt(0).coerceToText(context);
            return text == null ? "" : text.toString();
        }
        return "";
    }

    private void showBlockTextEdit(String title, String hint, String initial,
                                   java.util.function.Consumer<String> onSave) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(4), AndroidUtilities.dp(24), 0);
        TextView description = new TextView(context);
        description.setTypeface(AndroidUtilities.regular());
        description.setText(hint);
        description.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        description.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        container.addView(description, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
        EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setSingleLine(false);
        input.setMinLines(6);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setText(initial == null ? "" : initial);
        input.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputField));
        input.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
        container.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, AndroidUtilities.dp(220)));
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle(title)
                .setView(container)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setNeutralButton("复制全部", (dialog, which) -> copyToClipboard(title, input.getText().toString()))
                .setPositiveButton("保存", (dialog, which) -> onSave.accept(input.getText().toString()))
                .create());
    }

    private void showBlockDispositionDialog() {
        String[] items = {
                "仅隐藏（只藏本条，不进黑名单）",
                "隐藏进屏蔽箱（默认，藏人并记录，可恢复）",
                "删除消息（藏并删除命中消息，仅自己）",
                "拉黑（藏人并调用官方拉黑）"
        };
        showBlockItems("命中处置（当前：" + HuanghunBlockHelper.dispositionName(
                HuanghunBlockHelper.getDisposition(currentAccount)) + "）", items, which -> {
            HuanghunBlockHelper.setDisposition(currentAccount, which);
            notifyBlockRows();
        });
    }

    private void showBlockExcludeWordsDialog() {
        showBlockTextEdit("排除词", "每行一个排除词。消息只要包含任一排除词，就不会被分类规则命中。点“复制全部”可导出，粘贴文本后保存即导入。",
                HuanghunBlockHelper.getExcludeWords(currentAccount), text -> {
                    HuanghunBlockHelper.setExcludeWords(currentAccount, text);
                    notifyBlockRows();
                });
    }

    private String blockUserLabel(long userId) {
        String presetUsername = HuanghunBlockHelper.presetSearchBotUsername(currentAccount, userId);
        try {
            TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(userId);
            if (user != null) {
                String name = UserObject.getUserName(user);
                if (TextUtils.isEmpty(name) || name.equals(getString(R.string.HiddenName))) {
                    String presetName = HuanghunBlockHelper.presetSearchBotName(presetUsername);
                    if (!TextUtils.isEmpty(presetName)) {
                        name = presetName;
                    }
                }
                String username = UserObject.getPublicUsername(user);
                if (TextUtils.isEmpty(username)) {
                    username = presetUsername;
                }
                String usernamePart = TextUtils.isEmpty(username)
                        || name.contains("@" + username) ? "" : " @" + username;
                return name + usernamePart + "（ID " + userId + "）";
            }
        } catch (Throwable ignored) {
        }
        // User object not in the in-memory cache (common after a restart
        // for bots never chatted with): preset bots still show their
        // name and username from the persisted seeding record instead
        // of degrading to a bare numeric ID.
        if (!TextUtils.isEmpty(presetUsername)) {
            String presetName = HuanghunBlockHelper.presetSearchBotName(presetUsername);
            return (TextUtils.isEmpty(presetName) ? "搜索机器人" : presetName)
                    + " @" + presetUsername + "（ID " + userId + "）";
        }
        return "用户 ID " + userId;
    }

    private String blockDialogLabel(long dialogId) {
        if (dialogId > 0) {
            return blockUserLabel(dialogId);
        }
        try {
            TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-dialogId);
            if (chat != null && !TextUtils.isEmpty(chat.title)) {
                return chat.title + "（ID " + dialogId + "）";
            }
        } catch (Throwable ignored) {
        }
        return "群/频道 ID " + dialogId;
    }

    /**
     * Add peers by username or ID. Accepts @name, name, t.me/name links and
     * numeric IDs, one per line (spaces/commas also separate). Usernames are
     * resolved to IDs before storing, so lists keep working even when the
     * user object is not loaded. Resolved groups/channels route to the
     * dialog lists automatically. Non-numeric tokens never have digits
     * extracted from them (the old parser turned @user123 into ID 123).
     */
    private void showBlockAddPeerDialog(String title, boolean whitelist) {
        showBlockTextEdit(title,
                "输入用户名或 ID 均可，每行一个。例如 @soso、soso、t.me/soso 或数字 ID。"
                        + "没有公开用户名的用户/群只能输 ID。解析到群/频道会自动加入对应的群名单。",
                "", text -> {
                    ArrayList<Long> ids = new ArrayList<>();
                    ArrayList<String> usernames = new ArrayList<>();
                    ArrayList<String> invalid = new ArrayList<>();
                    for (String rawToken : text.split("[\\s,，;；]+")) {
                        String token = rawToken.trim();
                        if (token.isEmpty()) {
                            continue;
                        }
                        String lower = token.toLowerCase(Locale.ROOT);
                        if (lower.contains("t.me/+") || lower.contains("joinchat")
                                || lower.contains("t.me/c/")) {
                            invalid.add(token + "（邀请链接不支持）");
                            continue;
                        }
                        token = token.replaceFirst("(?i)^(https?://)?(www\\.)?(t\\.me|telegram\\.me)/", "");
                        token = token.replaceFirst("(?i)^tg://resolve\\?domain=", "");
                        int query = token.indexOf('?');
                        if (query >= 0) {
                            token = token.substring(0, query);
                        }
                        int slash = token.indexOf('/');
                        if (slash >= 0) {
                            token = token.substring(0, slash);
                        }
                        if (token.startsWith("@")) {
                            token = token.substring(1);
                        }
                        if (token.matches("-?\\d+")) {
                            try {
                                long id = Long.parseLong(token);
                                if (id != 0) {
                                    ids.add(id);
                                } else {
                                    invalid.add(rawToken);
                                }
                            } catch (NumberFormatException e) {
                                invalid.add(rawToken);
                            }
                        } else if (token.matches("[A-Za-z][A-Za-z0-9_]{3,31}")) {
                            String username = token.toLowerCase(Locale.ROOT);
                            if (!usernames.contains(username)) {
                                usernames.add(username);
                            }
                        } else {
                            invalid.add(rawToken);
                        }
                    }
                    if (usernames.isEmpty()) {
                        finishBlockAddPeers(whitelist, ids, new ArrayList<>(), invalid);
                        return;
                    }
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                            "正在解析 " + usernames.size() + " 个用户名…").show();
                    ArrayList<String> failed = new ArrayList<>();
                    int[] pending = {usernames.size()};
                    for (String username : usernames) {
                        MessagesController.getInstance(currentAccount)
                                .getUserNameResolver().resolve(username, peerId -> {
                                    if (peerId != null && peerId != 0
                                            && peerId != Long.MAX_VALUE) {
                                        ids.add(peerId);
                                    } else {
                                        failed.add("@" + username);
                                    }
                                    if (--pending[0] == 0) {
                                        finishBlockAddPeers(whitelist, ids, failed, invalid);
                                    }
                                });
                    }
                });
    }

    private void finishBlockAddPeers(boolean whitelist, ArrayList<Long> ids,
                                     ArrayList<String> failed, ArrayList<String> invalid) {
        // Dedupe, drop self, and normalize sign by list kind: user lists
        // keep positive user ids; groups keep negative dialog ids. A bare
        // positive number typed into the hidden-group entry is a dialog id
        // without its minus sign only when it cannot be a user the caller
        // meant, which we cannot know, so sign routing stays literal:
        // positive = user, negative = group/channel.
        java.util.LinkedHashSet<Long> unique = new java.util.LinkedHashSet<>();
        long selfId = 0;
        try {
            selfId = org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId();
        } catch (Throwable ignored) {
        }
        for (Long id : ids) {
            if (id != null && id != 0 && id != selfId) {
                unique.add(id);
            }
        }
        if (whitelist) {
            HuanghunBlockHelper.addAllToWhitelist(currentAccount, unique);
        } else {
            HuanghunBlockHelper.addAllToBlacklist(currentAccount, unique);
        }
        notifyBlockRows();
        StringBuilder message = new StringBuilder();
        if (!unique.isEmpty()) {
            message.append("已添加 ").append(unique.size()).append(" 个：");
            int shown = 0;
            for (Long id : unique) {
                if (shown++ > 0) {
                    message.append("、");
                }
                if (shown > 5) {
                    message.append("等");
                    break;
                }
                message.append(blockDialogLabel(id));
            }
        } else {
            message.append("没有添加成功");
        }
        if (!failed.isEmpty()) {
            message.append("\n解析失败（不存在/网络/限流）：")
                    .append(TextUtils.join("、", failed));
        }
        if (!invalid.isEmpty()) {
            message.append("\n格式不对：").append(TextUtils.join("、", invalid));
        }
        showBlockInfo(whitelist ? "添加白名单结果" : "添加屏蔽结果", message.toString());
    }

    private void showBlockWhitelistDialog() {
        HuanghunBlockHelper.ensurePresetSearchBots(currentAccount);
        ArrayList<Long> ids = new ArrayList<>(HuanghunBlockHelper.getWhitelist(currentAccount));
        String[] items = new String[ids.size() + 2];
        items[0] = "＋ 添加白名单（用户名或 ID）";
        for (int i = 0; i < ids.size(); i++) {
            items[i + 1] = blockUserLabel(ids.get(i))
                    + (HuanghunBlockHelper.isPresetSearchBot(currentAccount, ids.get(i))
                            ? "（预置搜索机器人）" : "");
        }
        items[ids.size() + 1] = "恢复预置搜索机器人白名单（SOSO/快搜/神马等）";
        showBlockItems("白名单用户（完全豁免）", items, which -> {
            if (which == 0) {
                showBlockAddPeerDialog("添加白名单", true);
                return;
            }
            if (which == ids.size() + 1) {
                HuanghunBlockHelper.restorePresetSearchBots(currentAccount);
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                        "正在恢复预置搜索机器人，稍后重新打开查看").show();
                return;
            }
            long userId = ids.get(which - 1);
            showBlockWhitelistDetail(userId);
        });
    }

    /**
     * Full detail for one whitelist entry: name, username, ID, t.me link,
     * kind, source and exemption state, plus the remove / move-to-blacklist
     * actions. Shown immediately from what is known locally (preset bots
     * resolve name+username from the persisted seeding record), then
     * refreshed in place once the user object / full profile loads, so
     * about/bot description and common-group count fill in when available.
     */
    private void showBlockWhitelistDetail(long userId) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle(blockUserLabel(userId))
                .setMessage(blockWhitelistDetailText(userId))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setNeutralButton("改为加入本地黑名单", (d, which) -> {
                    HuanghunBlockHelper.addToBlacklist(currentAccount, userId);
                    notifyBlockRows();
                })
                .setPositiveButton("移出白名单", (d, which) -> {
                    HuanghunBlockHelper.removeFromWhitelist(currentAccount, userId);
                    notifyBlockRows();
                })
                .create();
        showDialog(dialog);
        refreshBlockWhitelistDetail(userId, dialog);
    }

    private void refreshBlockWhitelistDetail(long userId, AlertDialog dialog) {
        try {
            MessagesController controller = MessagesController.getInstance(currentAccount);
            TLRPC.User user = controller.getUser(userId);
            if (user != null) {
                controller.loadFullUser(user, getClassGuid(), false, full ->
                        AndroidUtilities.runOnUIThread(() -> {
                            if (dialog.isShowing()) {
                                dialog.setMessage(blockWhitelistDetailText(userId, full));
                            }
                        }));
                return;
            }
            String presetUsername = HuanghunBlockHelper.presetSearchBotUsername(currentAccount, userId);
            if (!TextUtils.isEmpty(presetUsername)) {
                // Resolving puts the user object back into the cache and
                // storage; then the full profile can load for the bio.
                controller.getUserNameResolver().resolve(presetUsername, peerId -> {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    dialog.setMessage(blockWhitelistDetailText(userId));
                    TLRPC.User resolved = controller.getUser(userId);
                    if (resolved != null) {
                        controller.loadFullUser(resolved, getClassGuid(), false, full ->
                                AndroidUtilities.runOnUIThread(() -> {
                                    if (dialog.isShowing()) {
                                        dialog.setMessage(blockWhitelistDetailText(userId, full));
                                    }
                                }));
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    private String blockWhitelistDetailText(long userId) {
        return blockWhitelistDetailText(userId, null);
    }

    private String blockWhitelistDetailText(long userId, TLRPC.UserFull loadedFull) {
        String presetUsername = HuanghunBlockHelper.presetSearchBotUsername(currentAccount, userId);
        boolean preset = presetUsername != null
                || HuanghunBlockHelper.isPresetSearchBot(currentAccount, userId);
        TLRPC.User user = null;
        TLRPC.UserFull full = null;
        try {
            MessagesController controller = MessagesController.getInstance(currentAccount);
            user = controller.getUser(userId);
            full = loadedFull != null ? loadedFull : controller.getUserFull(userId);
        } catch (Throwable ignored) {
        }
        String name = user != null ? UserObject.getUserName(user) : null;
        if (TextUtils.isEmpty(name) || name.equals(getString(R.string.HiddenName))) {
            name = HuanghunBlockHelper.presetSearchBotName(presetUsername);
        }
        String username = user != null ? UserObject.getPublicUsername(user) : null;
        if (TextUtils.isEmpty(username)) {
            username = presetUsername;
        }
        StringBuilder text = new StringBuilder();
        text.append("名称：").append(TextUtils.isEmpty(name) ? "未知（本机未加载到资料）" : name);
        text.append("\n用户名：").append(TextUtils.isEmpty(username)
                ? "无公开用户名" : "@" + username);
        text.append("\nID：").append(userId);
        if (!TextUtils.isEmpty(username)) {
            text.append("\n链接：https://t.me/").append(username);
        }
        text.append("\n类型：").append(preset ? "预置搜索机器人"
                : user == null ? "未知（本机未加载到资料）"
                : user.bot ? "机器人" : "普通用户");
        if (user != null && (user.verified || user.premium || user.contact)) {
            text.append("\n标记：");
            boolean first = true;
            if (user.verified) {
                text.append("官方认证");
                first = false;
            }
            if (user.premium) {
                text.append(first ? "" : "、").append("Premium");
                first = false;
            }
            if (user.contact) {
                text.append(first ? "" : "、").append("联系人");
            }
        }
        text.append("\n来源：").append(preset ? "预置搜索机器人白名单" : "手动添加");
        text.append("\n状态：白名单（完全豁免，分类规则不会隐藏其消息）");
        if (full != null) {
            String about = !TextUtils.isEmpty(full.about) ? full.about
                    : full.bot_info != null ? full.bot_info.description : null;
            if (!TextUtils.isEmpty(about)) {
                text.append("\n简介：").append(about.trim());
            }
            if (full.common_chats_count > 0) {
                text.append("\n共同群组：").append(full.common_chats_count).append(" 个");
            }
            text.append("\n官方拉黑：").append(full.blocked ? "是" : "否");
        } else if (user == null && TextUtils.isEmpty(presetUsername)) {
            text.append("\n资料：本机未加载到该用户资料，打开与对方的聊天后可显示完整信息");
        }
        return text.toString();
    }

    private void showBlockBlacklistDialog() {
        ArrayList<Long> ids = new ArrayList<>(HuanghunBlockHelper.getBlacklist(currentAccount));
        String[] items = new String[ids.size() + 1];
        items[0] = "＋ 手动屏蔽（用户名或 ID）";
        for (int i = 0; i < ids.size(); i++) {
            items[i + 1] = blockUserLabel(ids.get(i));
        }
        showBlockItems("本地黑名单（当前账号全部会话不可见）", items, which -> {
            if (which == 0) {
                showBlockAddPeerDialog("手动屏蔽", false);
                return;
            }
            long userId = ids.get(which - 1);
            showBlockItems(blockUserLabel(userId),
                    new String[]{"恢复（移出黑名单）", "恢复并加白名单", "官方拉黑"}, action -> {
                        if (action == 0) {
                            HuanghunBlockHelper.removeFromBlacklist(currentAccount, userId);
                        } else if (action == 1) {
                            HuanghunBlockHelper.addToWhitelist(currentAccount, userId);
                        } else {
                            MessagesController.getInstance(currentAccount).blockPeer(userId);
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, "已调用官方拉黑").show();
                        }
                        notifyBlockRows();
                    });
        });
    }

    private String formatBlockTime(long millis) {
        if (millis <= 0) {
            return "未知";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }

    private String blockRecordSummary(HuanghunBlockHelper.Record record) {
        String name = TextUtils.isEmpty(record.senderName) ? blockUserLabel(record.senderId) : record.senderName;
        return name + " · " + record.categoryName + "「" + record.keyword + "」· "
                + formatBlockTime(record.lastHitAt) + " · 命中" + record.hitCount + "次";
    }

    private void showBlockBoxDialog() {
        List<HuanghunBlockHelper.Record> records = HuanghunBlockHelper.getRecords(currentAccount);
        String[] items = new String[records.size() + 5];
        items[0] = "统计：" + HuanghunBlockHelper.statisticsText(currentAccount).replace('\n', '；');
        items[1] = "全部恢复（清空本地黑名单与隐藏群/频道）";
        items[2] = "全部官方拉黑（记录中的用户）";
        items[3] = "清空命中记录（不解除屏蔽）";
        items[4] = "恢复全部聊天的屏蔽提醒（取消不再提醒）";
        for (int i = 0; i < records.size(); i++) {
            items[i + 5] = blockRecordSummary(records.get(i));
        }
        showBlockItems("屏蔽箱", items, which -> {
            if (which == 0) {
                showBlockInfo("屏蔽统计", HuanghunBlockHelper.statisticsText(currentAccount));
            } else if (which == 1) {
                HuanghunBlockHelper.restoreAll(currentAccount);
                notifyBlockRows();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, "已全部恢复").show();
            } else if (which == 2) {
                int count = HuanghunBlockHelper.blockAllRecorded(currentAccount);
                notifyBlockRows();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, "已官方拉黑 " + count + " 人").show();
            } else if (which == 3) {
                HuanghunBlockHelper.clearRecords(currentAccount);
                notifyBlockRows();
            } else if (which == 4) {
                HuanghunBlockHelper.clearBlockHintMutes(currentAccount);
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                        "已恢复全部聊天的屏蔽提醒").show();
            } else {
                showBlockRecordDetail(records.get(which - 5));
            }
        });
    }

    private void showBlockRecordDetail(HuanghunBlockHelper.Record record) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        String object = record.senderId > 0 ? blockUserLabel(record.senderId)
                : blockDialogLabel(record.senderId);
        String message = "对象：" + object + "\n"
                + "所在会话：" + (TextUtils.isEmpty(record.dialogName)
                        ? blockDialogLabel(record.dialogId) : record.dialogName)
                + "（" + record.dialogKind + "，ID " + record.dialogId + "）\n"
                + "进群时间：" + (record.joinedAt > 0
                        ? formatBlockTime(record.joinedAt * 1000L) : "未知（本机未加载到成员资料）") + "\n"
                + "首次命中：" + formatBlockTime(record.firstHitAt) + "\n"
                + "屏蔽时间：" + (record.blockedAt > 0 ? formatBlockTime(record.blockedAt) : "未加入黑名单（仅隐藏/删除）") + "\n"
                + "最近命中：" + formatBlockTime(record.lastHitAt) + "，累计 " + record.hitCount + " 次\n"
                + "命中分类：" + record.categoryName + "\n"
                + "命中关键词：" + record.keyword + "\n"
                + "处置方式：" + HuanghunBlockHelper.dispositionName(record.disposition) + "\n"
                + "判定依据：" + blockRecordBasis(record) + "\n"
                + "原消息：" + (TextUtils.isEmpty(record.text) ? "（无文本）" : record.text);
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle("屏蔽详情")
                .setMessage(message)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setNeutralButton("更多操作", (dialog, which) -> showBlockRecordActions(record))
                .setPositiveButton("恢复并加白", (dialog, which) -> {
                    if (record.senderId > 0) {
                        HuanghunBlockHelper.addToWhitelist(currentAccount, record.senderId);
                    }
                    if (record.dialogId < 0) {
                        HuanghunBlockHelper.whitelistDialog(currentAccount, record.dialogId);
                    }
                    notifyBlockRows();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.done, "已恢复并加入白名单").show();
                })
                .create());
    }

    private String blockRecordBasis(HuanghunBlockHelper.Record record) {
        if (record.dialogId >= 0) {
            return "私聊命中" + record.categoryName + "词「" + record.keyword + "」，只屏蔽该用户";
        }
        HuanghunBlockHelper.DialogScore score =
                HuanghunBlockHelper.dialogCategoryScore(currentAccount, record.dialogId);
        String groupPart = score.score > 0
                ? "整群评分 " + score.score + "/" + HuanghunBlockHelper.CATEGORY_DIALOG_SCORE_THRESHOLD
                        + "（" + score.categoryName + "：" + score.detail + "）"
                : "整群评分 0，未达整群隐藏阈值";
        if (record.senderId > 0) {
            return "成员命中" + record.categoryName + "词「" + record.keyword
                    + "」，只屏蔽该成员；" + groupPart;
        }
        return "群主/频道导向命中" + record.categoryName + "词「" + record.keyword + "」；" + groupPart;
    }

    private void showBlockRecordActions(HuanghunBlockHelper.Record record) {
        showBlockItems("屏蔽箱操作", new String[]{
                "恢复（移出黑名单/解除整群隐藏）",
                "恢复并加白名单",
                "官方拉黑该用户",
                "删除这条记录"
        }, which -> {
            if (which == 0) {
                if (record.senderId > 0) {
                    HuanghunBlockHelper.removeFromBlacklist(currentAccount, record.senderId);
                }
                if (record.dialogId < 0) {
                    HuanghunBlockHelper.restoreDialog(currentAccount, record.dialogId);
                }
            } else if (which == 1) {
                if (record.senderId > 0) {
                    HuanghunBlockHelper.addToWhitelist(currentAccount, record.senderId);
                }
                if (record.dialogId < 0) {
                    HuanghunBlockHelper.whitelistDialog(currentAccount, record.dialogId);
                }
            } else if (which == 2) {
                if (record.senderId > 0) {
                    HuanghunBlockHelper.addToBlacklist(currentAccount, record.senderId);
                    MessagesController.getInstance(currentAccount).blockPeer(record.senderId);
                }
            } else {
                HuanghunBlockHelper.removeRecord(currentAccount, record.key);
            }
            notifyBlockRows();
        });
    }

    private int blockCategoryIndexForRow(int position) {
        if (position < 0) return -1;
        for (int i = 0; i < blockCategoryRows.length; i++) {
            if (blockCategoryRows[i] == position) return i;
        }
        return -1;
    }

    private String blockCategoryPresetSummary() {
        int enabled = 0;
        for (HuanghunBlockHelper.Category category : HuanghunBlockHelper.CATEGORIES) {
            if (HuanghunBlockHelper.isCategoryEnabled(currentAccount, category.id)) enabled++;
        }
        if (enabled == 0) return "全部关闭";
        if (enabled == HuanghunBlockHelper.CATEGORIES.size()) return "严格 · 全部开启";
        boolean recommended = enabled == 2
                && HuanghunBlockHelper.isCategoryEnabled(currentAccount, "gambling")
                && HuanghunBlockHelper.isCategoryEnabled(currentAccount, "fraud");
        return recommended ? "推荐 · 赌博+诈骗" : "自定义 · 已开 " + enabled + "/" + HuanghunBlockHelper.CATEGORIES.size();
    }

    private void showBlockCategoryPresetDialog() {
        showBlockItems("分类预设（当前：" + blockCategoryPresetSummary() + "）", new String[]{
                "推荐：只开赌博、诈骗（误伤最少）",
                "严格：全部 7 类开启",
                "全部关闭（只保留黑名单）"
        }, which -> {
            HuanghunBlockHelper.applyCategoryPreset(currentAccount, which);
            notifyBlockRows();
        });
    }

    private void showBlockCategoryDialog() {
        String[] items = new String[HuanghunBlockHelper.CATEGORIES.size()];
        for (int i = 0; i < items.length; i++) {
            HuanghunBlockHelper.Category category = HuanghunBlockHelper.CATEGORIES.get(BLOCK_CATEGORY_ORDER[i]);
            int words = HuanghunBlockHelper.parseWordLines(
                    HuanghunBlockHelper.getCategoryWords(currentAccount, category.id)).size();
            int disposition = HuanghunBlockHelper.getCategoryDisposition(currentAccount, category.id);
            items[i] = (HuanghunBlockHelper.isCategoryEnabled(currentAccount, category.id) ? "● " : "○ ") + category.name
                    + " · " + words + " 词 · 处置 " + (disposition < 0 ? "跟随全局"
                    : HuanghunBlockHelper.dispositionName(disposition));
        }
        showBlockItems("词表与单类处置（开关在上一页直接点）", items, which -> {
            HuanghunBlockHelper.Category category = HuanghunBlockHelper.CATEGORIES.get(BLOCK_CATEGORY_ORDER[which]);
            boolean enabled = HuanghunBlockHelper.isCategoryEnabled(currentAccount, category.id);
            showBlockItems(category.name + "分类", new String[]{
                    enabled ? "关闭该分类" : "开启该分类",
                    "设置该分类处置",
                    "编辑词表（可粘贴导入）",
                    "复制导出该类词表",
                    "恢复内置词表"
            }, action -> {
                if (action == 0) {
                    HuanghunBlockHelper.setCategoryEnabled(currentAccount, category.id, !enabled);
                    notifyBlockRows();
                } else if (action == 1) {
                    showBlockItems(category.name + "处置", new String[]{
                            "跟随全局", "仅隐藏", "隐藏进屏蔽箱", "删除消息", "拉黑"
                    }, choice -> {
                        HuanghunBlockHelper.setCategoryDisposition(currentAccount, category.id,
                                choice == 0 ? -1 : choice - 1);
                        notifyBlockRows();
                    });
                } else if (action == 2) {
                    showBlockTextEdit(category.name + "词表",
                            "每行一个词，包含即命中。粘贴文本保存即导入；点“复制全部”导出。普通群个别成员命中只屏蔽其本人，不会整群隐藏。",
                            HuanghunBlockHelper.getCategoryWords(currentAccount, category.id), text -> {
                                HuanghunBlockHelper.setCategoryWords(currentAccount, category.id, text);
                                notifyBlockRows();
                            });
                } else if (action == 3) {
                    copyToClipboard(category.name + "词表",
                            HuanghunBlockHelper.getCategoryWords(currentAccount, category.id));
                } else {
                    HuanghunBlockHelper.resetCategoryWords(currentAccount, category.id);
                    notifyBlockRows();
                }
            });
        });
    }

    private void showBlockHiddenDialogsDialog() {
        ArrayList<Long> hidden = new ArrayList<>(HuanghunBlockHelper.getHiddenDialogs(currentAccount));
        ArrayList<Long> whitelist = new ArrayList<>(HuanghunBlockHelper.getDialogWhitelist(currentAccount));
        String[] items = new String[hidden.size() + whitelist.size() + 2];
        items[0] = "＋ 手动隐藏群/频道（用户名或 ID）";
        items[1] = "＋ 添加群白名单（用户名或 ID）";
        for (int i = 0; i < hidden.size(); i++) {
            HuanghunBlockHelper.DialogScore score = HuanghunBlockHelper.dialogCategoryScore(currentAccount, hidden.get(i));
            items[i + 2] = "已隐藏：" + blockDialogLabel(hidden.get(i))
                    + (score.score > 0 ? "（" + score.categoryName + "评分 " + score.score + "）" : "（手动隐藏）");
        }
        for (int i = 0; i < whitelist.size(); i++) {
            items[hidden.size() + 2 + i] = "群白名单：" + blockDialogLabel(whitelist.get(i));
        }
        showBlockItems("已隐藏群/频道与群白名单", items, which -> {
            if (which == 0) {
                showBlockAddPeerDialog("手动隐藏群/频道", false);
                return;
            }
            if (which == 1) {
                showBlockAddPeerDialog("添加群白名单", true);
                return;
            }
            if (which <= hidden.size() + 1) {
                long dialogId = hidden.get(which - 2);
                showBlockItems(blockDialogLabel(dialogId),
                        new String[]{"恢复显示", "恢复并加入群白名单（不再自动隐藏）"}, action -> {
                            if (action == 0) {
                                HuanghunBlockHelper.restoreDialog(currentAccount, dialogId);
                            } else {
                                HuanghunBlockHelper.whitelistDialog(currentAccount, dialogId);
                            }
                            notifyBlockRows();
                        });
            } else {
                long dialogId = whitelist.get(which - hidden.size() - 2);
                showBlockItems(blockDialogLabel(dialogId),
                        new String[]{"移出群白名单", "改为隐藏该群/频道"}, action -> {
                            if (action == 0) {
                                HuanghunBlockHelper.removeDialogWhitelist(currentAccount, dialogId);
                            } else {
                                HuanghunBlockHelper.hideDialog(currentAccount, dialogId);
                            }
                            notifyBlockRows();
                        });
            }
        });
    }

    private void showBlockImportExportDialog() {
        showBlockItems("屏蔽配置导入导出", new String[]{
                "复制导出文本到剪贴板",
                "从剪贴板导入",
                "粘贴文本导入",
                "查看导出文本"
        }, which -> {
            if (which == 0) {
                copyToClipboard("黄昏屏蔽配置", HuanghunBlockHelper.exportText(currentAccount));
            } else if (which == 1) {
                String text = clipboardText();
                if (TextUtils.isEmpty(text)) {
                    showBlockInfo("导入失败", "剪贴板为空，请先复制导出的屏蔽配置文本。");
                } else {
                    showBlockInfo("导入结果", HuanghunBlockHelper.importText(currentAccount, text));
                    notifyBlockRows();
                }
            } else if (which == 2) {
                showBlockTextEdit("粘贴文本导入", "粘贴此前导出的黄昏屏蔽配置全文，保存即导入（黑白名单、分类词表、处置与匹配方式）。",
                        "", text -> {
                            showBlockInfo("导入结果", HuanghunBlockHelper.importText(currentAccount, text));
                            notifyBlockRows();
                        });
            } else {
                showBlockTextEdit("导出文本", "可全选复制保存；点“复制全部”直接复制。保存不会修改配置。",
                        HuanghunBlockHelper.exportText(currentAccount), text -> {
                        });
            }
        });
    }

    private void showCreatePrivacyFolderDialog() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (HuanghunPrivacyFolderHelper.isCreated(context, currentAccount)) {
            showPrivacyInfo("隐私文件夹已创建", "当前账号已经创建隐私文件夹。你可以进入“管理隐私聊天”添加需要保护的群组、频道、机器人或私聊。");
            return;
        }
        showPrivacyPasswordSetup(false);
    }

    private void showChangePrivacyPassword() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!HuanghunPrivacyFolderHelper.isCreated(context, currentAccount)) {
            showPrivacyInfo("无法设置", "需要先创建隐私文件夹，才能设置访问密码。");
            return;
        }
        showPrivacyPasswordVerification("验证当前密码", "请输入原密码后，才能设置新的隐私文件夹访问密码。", () -> showPrivacyPasswordSetup(true));
    }

    private void openPrivacyChats() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!HuanghunPrivacyFolderHelper.isCreated(context, currentAccount)) {
            showPrivacyInfo("无法管理", "需要先创建隐私文件夹，才能添加受保护聊天。");
            return;
        }
        showPrivacyPasswordVerification("解锁隐私文件夹", "请输入访问密码后管理受保护聊天。", () -> presentFragment(new HuanghunPrivacyChatsActivity(currentAccount)));
    }

    private void showForgotPrivacyPassword() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!HuanghunPrivacyFolderHelper.isCreated(context, currentAccount)) {
            showPrivacyInfo("无法重置", "当前账号尚未创建隐私文件夹，无需执行密码重置。\n");
            return;
        }
        long remaining = HuanghunPrivacyFolderHelper.getPasswordResetRemaining(context, currentAccount);
        if (remaining > 0L) {
            final AlertDialog[] dialogHolder = new AlertDialog[1];
            final Runnable[] countdownUpdater = new Runnable[1];
            countdownUpdater[0] = () -> {
                AlertDialog activeDialog = dialogHolder[0];
                if (activeDialog == null || !activeDialog.isShowing()) {
                    return;
                }
                long latestRemaining = HuanghunPrivacyFolderHelper.getPasswordResetRemaining(context, currentAccount);
                if (latestRemaining <= 0L) {
                    activeDialog.dismiss();
                    notifyPrivacyRows();
                    return;
                }
                activeDialog.setMessage(buildPrivacyResetCountdownMessage(latestRemaining));
                notifyPrivacyRows();
                AndroidUtilities.runOnUIThread(countdownUpdater[0], 1000L);
            };
            AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                    .setTitle("密码重置倒计时")
                    .setMessage(buildPrivacyResetCountdownMessage(remaining))
                    .setNegativeButton("保留重置", null)
                    .setPositiveButton("取消密码重置", (d, which) -> {
                        HuanghunPrivacyFolderHelper.cancelPasswordReset(context, currentAccount);
                        notifyPrivacyRows();
                        BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, "已取消密码重置，隐私文件夹继续保留。\n").show();
                    })
                    .create();
            dialogHolder[0] = dialog;
            dialog.setOnDismissListener(d -> AndroidUtilities.cancelRunOnUIThread(countdownUpdater[0]));
            showDialog(dialog);
            countdownUpdater[0].run();
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle("忘记隐私文件夹密码")
                .setMessage("为保护你的本机隐私聊天，密码不会立即清除。点击开始后将进入 24 小时安全等待期；到期后系统自动清除访问密码、受保护聊天列表和本机隐私文件夹。\n\n在倒计时结束前，你可以随时返回这里取消重置。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始 24 小时倒计时", (d, which) -> {
                    if (HuanghunPrivacyFolderHelper.startPasswordReset(context, currentAccount)) {
                        notifyPrivacyRows();
                        BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, "密码重置倒计时已开始。24 小时内可随时取消。\n").show();
                    }
                })
                .create();
        showDialog(dialog);
    }

    private String buildPrivacyResetCountdownMessage(long remaining) {
        return "已开始安全等待期。剩余 " + formatPrivacyResetRemaining(remaining) + " 后，系统会自动清除访问密码、受保护聊天列表和本机隐私文件夹。\n\n如果这不是你的操作，请立即取消重置。";
    }

    private String formatPrivacyResetRemaining(long remaining) {
        long totalSeconds = Math.max(0L, (remaining + 999L) / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(Locale.CHINA, "%02d 小时 %02d 分 %02d 秒", hours, minutes, seconds);
    }

    private void showDeletePrivacyFolder() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!HuanghunPrivacyFolderHelper.isCreated(context, currentAccount)) {
            showPrivacyInfo("无法删除", "当前账号尚未创建隐私文件夹。");
            return;
        }
        showPrivacyPasswordVerification("验证访问密码", "请输入隐私文件夹访问密码，验证成功后立即删除当前本机隐私文件夹。", () -> {
            HuanghunPrivacyFolderHelper.delete(context, currentAccount);
            notifyPrivacyRows();
            BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, "当前账号的本机隐私文件夹已删除。").show();
        });
    }

    private void showPrivacyPasswordSetup(boolean changing) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        LinearLayout container = createPrivacyCard(context);
        container.addView(createPrivacyHero(context, changing ? "更新本机访问密码" : "创建本机隐私文件夹",
                changing ? "新密码只保存在这台设备上，不会同步到其他客户端。" : "设置完成后，加入文件夹的聊天会在任意入口要求验证。"));

        TextView section = privacyLabel(context, "选择密码规则");
        container.addView(section, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 18, 0, 5));
        RadioGroup policyGroup = new RadioGroup(context);
        policyGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton digits = privacyPolicyRadio(context, "纯数字密码  ·  4–12 位", HuanghunPrivacyFolderHelper.POLICY_DIGITS);
        RadioButton letters = privacyPolicyRadio(context, "纯英文密码  ·  4–12 位", HuanghunPrivacyFolderHelper.POLICY_LETTERS);
        RadioButton mixed = privacyPolicyRadio(context, "英文 + 数字  ·  4–12 位", HuanghunPrivacyFolderHelper.POLICY_MIXED);
        policyGroup.addView(digits);
        policyGroup.addView(letters);
        policyGroup.addView(mixed);
        policyGroup.check(changing ? policyButtonId(HuanghunPrivacyFolderHelper.getPolicy(context, currentAccount), digits, letters, mixed) : digits.getId());
        container.addView(policyGroup, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView hint = privacyHint(context);
        container.addView(hint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 9));
        EditTextBoldCursor first = privacyPasswordInput(context, "设置访问密码");
        EditTextBoldCursor confirm = privacyPasswordInput(context, "再次输入，确认密码");
        container.addView(first, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, AndroidUtilities.dp(52), 0, 0, 0, 9));
        container.addView(confirm, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, AndroidUtilities.dp(52)));

        TextView matchingState = privacyHint(context);
        container.addView(matchingState, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 9, 0, 0));
        int initialPolicy = changing ? HuanghunPrivacyFolderHelper.getPolicy(context, currentAccount) : HuanghunPrivacyFolderHelper.POLICY_DIGITS;
        applyPrivacyPasswordPolicy(first, confirm, hint, initialPolicy);
        updatePasswordMatchingState(matchingState, first, confirm);
        TextWatcher confirmationWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { updatePasswordMatchingState(matchingState, first, confirm); }
        };
        first.addTextChangedListener(confirmationWatcher);
        confirm.addTextChangedListener(confirmationWatcher);
        policyGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int policy = checkedId == letters.getId() ? HuanghunPrivacyFolderHelper.POLICY_LETTERS : (checkedId == mixed.getId() ? HuanghunPrivacyFolderHelper.POLICY_MIXED : HuanghunPrivacyFolderHelper.POLICY_DIGITS);
            first.setText("");
            confirm.setText("");
            applyPrivacyPasswordPolicy(first, confirm, hint, policy);
            updatePasswordMatchingState(matchingState, first, confirm);
        });

        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle(changing ? "安全设置" : "隐私文件夹")
                .setView(container)
                .setNegativeButton("暂不设置", null)
                .setPositiveButton(changing ? "保存新密码" : "完成创建", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int checkedId = policyGroup.getCheckedRadioButtonId();
            int policy = checkedId == letters.getId() ? HuanghunPrivacyFolderHelper.POLICY_LETTERS : (checkedId == mixed.getId() ? HuanghunPrivacyFolderHelper.POLICY_MIXED : HuanghunPrivacyFolderHelper.POLICY_DIGITS);
            String password = first.getText().toString();
            String repeated = confirm.getText().toString();
            if (!HuanghunPrivacyFolderHelper.isPasswordValid(policy, password)) {
                first.setError(HuanghunPrivacyFolderHelper.policyHint(policy));
                first.requestFocus();
                return;
            }
            if (!password.equals(repeated)) {
                matchingState.setText("两次输入不一致，请重新确认。");
                matchingState.setTextColor(getThemedColor(Theme.key_text_RedRegular));
                confirm.setError("请确认两次密码一致");
                confirm.requestFocus();
                return;
            }
            boolean success = changing
                    ? HuanghunPrivacyFolderHelper.changePassword(context, currentAccount, policy, password)
                    : HuanghunPrivacyFolderHelper.create(context, currentAccount, policy, password);
            if (!success) {
                first.setError("保存失败，请稍后重试。");
                return;
            }
            dialog.dismiss();
            notifyPrivacyRows();
            BulletinFactory.of(NekoExtensionsActivity.this).createSimpleBulletin(R.raw.done, changing ? "隐私文件夹访问密码已更新。" : "隐私文件夹已创建，请添加需要保护的聊天。").show();
        }));
        showDialog(dialog);
    }

    private LinearLayout createPrivacyCard(Context context) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(12), AndroidUtilities.dp(18), AndroidUtilities.dp(4));
        container.setBackground(privacyRoundedDrawable(getThemedColor(Theme.key_windowBackgroundWhite),
                privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), Color.WHITE, .42f), 22, 1));
        return container;
    }

    private LinearLayout createPrivacyHero(Context context, String title, String subtitle) {
        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(14), AndroidUtilities.dp(16), AndroidUtilities.dp(14));
        hero.setBackground(privacyRoundedDrawable(privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), getThemedColor(Theme.key_windowBackgroundWhite), .16f),
                privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), Color.WHITE, .70f), 17, 1));
        TextView eyebrow = new TextView(context);
        eyebrow.setText("本机安全保护");
        eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        eyebrow.setTypeface(AndroidUtilities.bold());
        eyebrow.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4));
        hero.addView(eyebrow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        hero.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 4));
        TextView subtitleView = new TextView(context);
        subtitleView.setTypeface(AndroidUtilities.regular());
        subtitleView.setText(subtitle);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitleView.setLineSpacing(AndroidUtilities.dp(2), 1f);
        subtitleView.setTextColor(getThemedColor(Theme.key_dialogTextGray2));
        hero.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return hero;
    }

    private TextView privacyLabel(Context context, String text) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        label.setTypeface(AndroidUtilities.bold());
        label.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        return label;
    }

    private TextView privacyHint(Context context) {
        TextView hint = new TextView(context);
        hint.setTypeface(AndroidUtilities.regular());
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        hint.setLineSpacing(AndroidUtilities.dp(2), 1f);
        hint.setTextColor(getThemedColor(Theme.key_dialogTextGray2));
        return hint;
    }

    private GradientDrawable privacyRoundedDrawable(int color, int strokeColor, int radiusDp, int strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(AndroidUtilities.dp(radiusDp));
        drawable.setStroke(Math.max(1, AndroidUtilities.dp(strokeDp)), strokeColor);
        return drawable;
    }

    private int privacyBlend(int color1, int color2, float amount) {
        float a = Math.max(0f, Math.min(1f, amount));
        return Color.rgb(
                (int) (Color.red(color1) * a + Color.red(color2) * (1f - a)),
                (int) (Color.green(color1) * a + Color.green(color2) * (1f - a)),
                (int) (Color.blue(color1) * a + Color.blue(color2) * (1f - a))
        );
    }

    private void updatePasswordMatchingState(TextView state, EditTextBoldCursor first, EditTextBoldCursor confirm) {
        String password = first.getText().toString();
        String repeated = confirm.getText().toString();
        if (password.isEmpty() && repeated.isEmpty()) {
            state.setText("输入两次相同的密码后即可完成设置。");
            state.setTextColor(getThemedColor(Theme.key_dialogTextGray2));
        } else if (repeated.isEmpty()) {
            state.setText("请再次输入密码以完成确认。");
            state.setTextColor(getThemedColor(Theme.key_dialogTextGray2));
        } else if (password.equals(repeated)) {
            state.setText("两次密码一致，可以安全保存。");
            state.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4));
        } else {
            state.setText("两次密码暂不一致，请检查后重新输入。");
            state.setTextColor(getThemedColor(Theme.key_text_RedRegular));
        }
    }

    private RadioButton privacyPolicyRadio(Context context, String text, int policy) {
        RadioButton button = new RadioButton(context);
        button.setId(View.generateViewId());
        button.setText(text);
        button.setTag(policy);
        button.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        button.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(2), AndroidUtilities.dp(8), AndroidUtilities.dp(2));
        button.setBackground(privacyRoundedDrawable(privacyBlend(getThemedColor(Theme.key_windowBackgroundWhite), getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), .05f),
                privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), Color.WHITE, .62f), 12, 1));
        return button;
    }

    private int policyButtonId(int policy, RadioButton digits, RadioButton letters, RadioButton mixed) {
        if (policy == HuanghunPrivacyFolderHelper.POLICY_LETTERS) {
            return letters.getId();
        }
        if (policy == HuanghunPrivacyFolderHelper.POLICY_MIXED) {
            return mixed.getId();
        }
        return digits.getId();
    }

    private EditTextBoldCursor privacyPasswordInput(Context context, String hint) {
        EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        input.setHint(hint);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        input.setBackground(privacyRoundedDrawable(privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteInputField), Color.WHITE, .18f),
                privacyBlend(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), Color.WHITE, .56f), 14, 1));
        input.setPadding(AndroidUtilities.dp(15), 0, AndroidUtilities.dp(15), 0);
        return input;
    }

    private void applyPrivacyPasswordPolicy(EditTextBoldCursor first, EditTextBoldCursor confirm, TextView hint, int policy) {
        int type = policy == HuanghunPrivacyFolderHelper.POLICY_DIGITS
                ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        first.setInputType(type);
        confirm.setInputType(type);
        hint.setText(HuanghunPrivacyFolderHelper.policyHint(policy));
    }

    private void showPrivacyPasswordVerification(String title, String descriptionText, Runnable verified) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        LinearLayout container = createPrivacyCard(context);
        container.addView(createPrivacyHero(context, title, descriptionText));
        TextView rule = privacyHint(context);
        int policy = HuanghunPrivacyFolderHelper.getPolicy(context, currentAccount);
        rule.setText("验证规则：" + HuanghunPrivacyFolderHelper.policyHint(policy) + " 连续输错 3 次将锁定 30 分钟。");
        container.addView(rule, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 9));
        EditTextBoldCursor password = privacyPasswordInput(context, "输入访问密码后继续");
        applyPrivacyPasswordPolicy(password, password, rule, policy);
        rule.setText("验证规则：" + HuanghunPrivacyFolderHelper.policyHint(policy) + " 连续输错 3 次将锁定 30 分钟。");
        container.addView(password, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, AndroidUtilities.dp(52)));
        TextView status = privacyHint(context);
        status.setText("密码仅在当前设备验证，不会上传或同步。");
        container.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 9, 0, 0));

        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle("安全验证")
                .setView(container)
                .setNegativeButton("取消", null)
                .setPositiveButton("验证并继续", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int result = HuanghunPrivacyFolderHelper.verifyPassword(context, currentAccount, password.getText().toString());
            if (result == HuanghunPrivacyFolderHelper.VERIFY_OK) {
                status.setText("验证成功，正在继续…");
                status.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText4));
                dialog.dismiss();
                verified.run();
                return;
            }
            if (result == HuanghunPrivacyFolderHelper.VERIFY_LOCKED) {
                status.setText(HuanghunPrivacyFolderHelper.getLockMessage(context, currentAccount));
            } else if (result == HuanghunPrivacyFolderHelper.VERIFY_NOT_CREATED) {
                status.setText("需要先创建隐私文件夹。\n");
            } else {
                status.setText("密码错误。连续输错 3 次将锁定 30 分钟。");
            }
            status.setTextColor(getThemedColor(Theme.key_text_RedRegular));
            password.setText("");
            password.requestFocus();
        }));
        showDialog(dialog);
    }

    private void showPrivacyInfo(String title, String message) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(context, resourceProvider)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    private void notifyPrivacyRows() {
        notifyExistingRow(createPrivacyFolderRow);
        notifyExistingRow(managePrivacyChatsRow);
        notifyExistingRow(changePrivacyPasswordRow);
        notifyExistingRow(deletePrivacyFolderRow);
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = holder.getItemViewType();
            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                String headerText = position == blockBoxHeaderRow
                        ? "⑤ 屏蔽箱与已隐藏"
                        : (position == blockBasicHeaderRow
                        ? "① 总开关与豁免"
                        : (position == blockKeywordHeaderRow
                        ? "③ 命中处置"
                        : (position == blockListHeaderRow
                        ? "④ 名单（白名单优先）"
                        : (position == blockCategoryHeaderRow
                        ? "② 分类规则（点开关即生效）"
                        : (position == blockDataHeaderRow
                        ? "⑥ 数据导入导出"
                        : (position == comebackHeaderRow
                        ? "回怼系统专区"
                        : (position == specialAttentionHeaderRow
                        ? "特别关心通知专区"
                        : (position == signInHeaderRow
                        ? "自动签到功能专区"
                        : (position == activeHeaderRow
                        ? "活跃专区"
                        : (position == localHeaderRow
                        ? "本地功能专区"
                        : (position == videoHeaderRow
                        ? "视频专区"
                        : (position == privacyHeaderRow
                        ? "隐私专区"
                        : (position == blockHeaderRow ? getString(R.string.HuanghunBlockZone) : getString(R.string.HuanghunCleanupZone))))))))))))));
                cell.setText(headerText);
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                cell.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                if (position == activeDirectionRow) {
                    cell.setTextAndValue("点赞消息方向", getActiveDirectionSummary(), true);
                } else if (position == comebackFeatureRow) {
                    cell.setTextAndValue("回怼系统", "触发词与词库", true);
                } else if (position == activeTargetRow) {
                    cell.setTextAndValue("点赞对象", HuanghunActiveZoneHelper.getTargetSummary(), true);
                } else if (position == activeEmojiRow) {
                    cell.setTextAndValue("点赞表情", getActiveEmojiSummary(), false);
                } else if (position == signInFunctionRow) {
                    int taskCount = HuanghunSignInHelper.getTasks(currentAccount).size();
                    cell.setTextAndValue("自动签到函数", taskCount == 0 ? "未设定" : "已设定 " + taskCount + " 个目标", true);
                } else if (position == localStarsRow) {
                    cell.setTextAndValue("定义星星数量", "当前账号 " + LocalStarsHelper.getBalance(currentAccount) + " 颗（仅本地测试）", true);
                } else if (position == localGramRow) {
                    cell.setTextAndValue("定义我的 Gram", "当前账号 " + LocalGramHelper.getBalance(currentAccount) + " Gram（仅本地测试）", true);
                } else if (position == localClearGiftsRow) {
                    cell.setTextAndValue("清空本地虚拟礼物", LocalProfileGiftHelper.getCurrentMountedGiftSummary(), true);
                } else if (position == selectBuiltinVideosRow) {
                    int count = HuanghunVideoLibraryHelper.getVideoCount(mContext, currentAccount);
                    cell.setTextAndValue("选取内置视频", "已选 " + count + " 个", true);
                } else if (position == callCameraFeatureRow) {
                    cell.setTextAndValue("摄像头功能", "通话专区", true);
                } else if (position == viewBuiltinVideosRow) {
                    cell.setTextAndValue("查看内置视频", "浏览已选视频", true);
                } else if (position == deleteBuiltinVideosRow) {
                    cell.setTextColor(getThemedColor(Theme.key_text_RedRegular));
                    cell.setText("删除视频", false);
                } else if (position == clearBotsRow) {
                    cell.setText(getString(R.string.HuanghunClearBotData), true);
                } else if (position == leaveGroupsRow) {
                    cell.setText(getString(R.string.HuanghunLeaveAllGroups), true);
                } else if (position == clearContactsRow) {
                    cell.setText(getString(R.string.HuanghunClearContacts), true);
                } else if (position == clearChatsRow) {
                    cell.setText(getString(R.string.HuanghunClearChats), true);
                } else if (position == resetProfileRow) {
                    cell.setText(getString(R.string.HuanghunResetProfile), true);
                } else if (position == clearDeletedAccountsRow) {
                    cell.setText(getString(R.string.HuanghunClearDeletedAccounts), true);
                } else if (position == clearMessagesByTimeRow) {
                    cell.setText(getString(R.string.HuanghunClearMessagesByTime), true);
                } else if (position == clearAllRow) {
                    cell.setTextColor(getThemedColor(Theme.key_text_RedRegular));
                    cell.setText(getString(R.string.HuanghunClearAll), false);
                } else if (position == createPrivacyFolderRow) {
                    boolean created = HuanghunPrivacyFolderHelper.isCreated(mContext, currentAccount);
                    cell.setTextAndValue("创建隐私文件夹", created ? "已创建" : "未创建", true);
                } else if (position == managePrivacyChatsRow) {
                    int count = HuanghunPrivacyFolderHelper.getProtectedDialogs(mContext, currentAccount).size();
                    cell.setTextAndValue("管理隐私聊天", HuanghunPrivacyFolderHelper.isCreated(mContext, currentAccount) ? "已保护 " + count + " 个聊天" : "请先创建", true);
                } else if (position == changePrivacyPasswordRow) {
                    cell.setText("设置隐私文件夹访问密码", true);
                } else if (position == forgotPrivacyPasswordRow) {
                    long remaining = HuanghunPrivacyFolderHelper.getPasswordResetRemaining(mContext, currentAccount);
                    cell.setTextAndValue("忘记隐私文件夹密码", remaining > 0L ? "重置倒计时 " + formatPrivacyResetRemaining(remaining) : "24 小时安全重置", true);
                } else if (position == deletePrivacyFolderRow) {
                    cell.setTextColor(getThemedColor(Theme.key_text_RedRegular));
                    cell.setText("删除当前隐私文件夹", false);
                } else if (position == blockDispositionRow) {
                    cell.setTextAndValue("命中处置", HuanghunBlockHelper.dispositionName(HuanghunBlockHelper.getDisposition(currentAccount)) + "（默认不直接拉黑）", true);
                } else if (position == blockExcludeWordsRow) {
                    int count = HuanghunBlockHelper.parseWordLines(HuanghunBlockHelper.getExcludeWords(currentAccount)).size();
                    cell.setTextAndValue("排除词", count == 0 ? "未设定" : "已设定 " + count + " 个", true);
                } else if (position == blockWhitelistRow) {
                    cell.setTextAndValue("白名单用户", HuanghunBlockHelper.getWhitelist(currentAccount).size() + " 人", true);
                } else if (position == blockBlacklistRow) {
                    cell.setTextAndValue("本地黑名单", HuanghunBlockHelper.getBlacklist(currentAccount).size() + " 人（按账号隔离）", true);
                } else if (position == blockBoxRow) {
                    cell.setTextAndValue("屏蔽箱", HuanghunBlockHelper.getRecords(currentAccount).size() + " 条命中记录", true);
                } else if (position == blockCategoryPresetRow) {
                    cell.setTextAndValue("分类预设", blockCategoryPresetSummary(), true);
                } else if (position == blockCategoryRow) {
                    cell.setTextAndValue("词表与单类处置", "编辑词、单独设处置", true);
                } else if (position == blockHiddenDialogsRow) {
                    cell.setTextAndValue("已隐藏群/频道", HuanghunBlockHelper.getHiddenDialogs(currentAccount).size() + " 个，可恢复/加白", true);
                } else if (position == blockImportExportRow) {
                    cell.setTextAndValue("导入导出", "剪贴板 / 文本", false);
                }
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == specialAttentionEnabledRow) {
                    cell.setTextAndCheck("开启特别关心底部专区", NekoConfig.huanghunSpecialAttentionEnabled.Bool(), true);
                } else if (position == signInEnabledRow) {
                    cell.setTextAndCheck("开启自动签到", HuanghunSignInHelper.isEnabled(currentAccount), true);
                } else if (position == activeEnabledRow) {
                    cell.setTextAndCheck("自动表情点赞", NekoConfig.huanghunActiveZoneEnabled.Bool(), true);
                } else if (position == localEditMessageRow) {
                    cell.setTextAndCheck("本地修改消息", NekoConfig.huanghunLocalEditMessage.Bool(), true);
                } else if (position == localEditTimeRow) {
                    cell.setTextAndCheck("本地修改时间", NekoConfig.huanghunLocalEditTime.Bool(), true);
                } else if (position == localEditAvatarRow) {
                    cell.setTextAndCheck("本地修改头像", NekoConfig.huanghunLocalEditAvatar.Bool(), true);
                } else if (position == localEditBioRow) {
                    cell.setTextAndCheck("本地修改用户简介", NekoConfig.huanghunLocalEditBio.Bool(), true);
                } else if (position == builtinCameraRow) {
                    cell.setTextAndCheck("启动内置相机", NekoConfig.huanghunBuiltinCameraEnabled.Bool(), true);
                } else if (position == builtinVideoSoundRow) {
                    cell.setTextAndCheck("视频声音", NekoConfig.huanghunBuiltinVideoSound.Bool(), true);
                } else if (position == builtinRoundVideoRow) {
                    cell.setTextAndCheck("圆形视频", NekoConfig.huanghunBuiltinRoundVideo.Bool(), true);
                } else if (position == builtinSquareVideoRow) {
                    cell.setTextAndCheck("方形视频", NekoConfig.huanghunBuiltinSquareVideo.Bool(), true);
                } else if (position == builtinRectangleVideoRow) {
                    cell.setTextAndCheck("长方形视频", NekoConfig.huanghunBuiltinRectangleVideo.Bool(), true);
                } else if (position == videoToGifRow) {
                    cell.setTextAndCheck("视频转 GIF（无声）", NekoConfig.huanghunVideoToGif.Bool(), true);
                } else if (blockCategoryIndexForRow(position) >= 0) {
                    HuanghunBlockHelper.Category category = HuanghunBlockHelper.CATEGORIES.get(blockCategoryIndexForRow(position));
                    int words = HuanghunBlockHelper.parseWordLines(
                            HuanghunBlockHelper.getCategoryWords(currentAccount, category.id)).size();
                    int disposition = HuanghunBlockHelper.getCategoryDisposition(currentAccount, category.id);
                    cell.setTextAndCheck(category.name + "（" + words + " 词"
                            + (disposition < 0 ? "" : " · " + HuanghunBlockHelper.dispositionName(disposition)) + "）",
                            HuanghunBlockHelper.isCategoryEnabled(currentAccount, category.id), true);
                } else if (position == blockMasterRow) {
                    cell.setTextAndCheck("消息屏蔽（总开关）", HuanghunBlockHelper.isMasterEnabled(currentAccount), true);
                } else if (position == blockWhitelistContactsRow) {
                    cell.setTextAndCheck("联系人豁免（不屏蔽联系人）", HuanghunBlockHelper.isWhitelistContacts(currentAccount), true);
                } else {
                    cell.setTextAndCheck("官方黑名单联动（共同群也藏）", NekoConfig.huanghunBlockMutualGroupMessages.Bool(), true);
                }
            } else if (type == TYPE_INFO_PRIVACY) {
                TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                if (position == comebackNoticeRow) {
                    cell.setText("开启后，仅当当前账号本人在私聊中发送完整触发词时自动发送词库内容；不会识别他人消息、群组或频道。进入“回怼系统”可管理触发词、自定义词库和发送间隔。 ");
                } else if (position == specialAttentionNoticeRow) {
                    cell.setText("开启后，底部联系人位置默认显示“特别关心”；长按该位置可切换为联系人或特别关心，切换不会关闭本功能。特别关心会话名单仅保存在本机当前账号。 ");
                } else if (position == signInNoticeRow) {
                    cell.setText("自动签到默认关闭。进入“自动签到函数”后可添加群、频道、用户或机器人，并按北京时间每天发送设定内容。需要网络连接，请提前配置好内置代理。");
                } else {
                    cell.setText(position == activeNoticeRow ? "新消息到达后自动发送真实点赞。可选择对方消息、自己消息或双方消息；点赞对象可限定为全部对象、群或频道、所有用户或指定用户。普通表情会发送给 Telegram；高级自定义表情在本机显示，其他人看到可用的普通点赞。" : (position == localNoticeRow ? "本专区只修改本机显示和本地测试数据，不会修改 Telegram 服务器内容。虚拟星星不能真实购买；本地礼物也不会产生真实订单或扣款。" : (position == videoNoticeRow ? "内置视频仅保存在当前设备和当前账号中。圆形视频默认开启，方形视频默认关闭；两者可同时关闭，但不能同时开启。开启内置相机后，录制会循环预览所选视频，并按当前模式发送。关闭两种模式或关闭内置相机开关即可恢复 Telegram 官方真实摄像头录制。" : (position == cleanupNoticeRow ? getString(R.string.HuanghunCleanupNotice) : (position == privacyNoticeRow ? "隐私文件夹仅保存在本机。已加入的群组、频道、机器人或私聊会在本客户端的任意入口先要求密码验证；连续输错 3 次将锁定 30 分钟。忘记密码后可启动 24 小时安全重置，期间可随时取消。" : getString(R.string.HuanghunBlockNotice))))));
                }
                cell.setBackgroundColor(Color.TRANSPARENT);
            } else if (type == TYPE_SHADOW) {
                holder.itemView.setBackgroundColor(Color.TRANSPARENT);
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == comebackHeaderRow || position == specialAttentionHeaderRow || position == signInHeaderRow || position == activeHeaderRow || position == localHeaderRow || position == videoHeaderRow || position == cleanupHeaderRow || position == privacyHeaderRow || position == blockHeaderRow || position == blockBasicHeaderRow || position == blockKeywordHeaderRow || position == blockListHeaderRow || position == blockCategoryHeaderRow || position == blockDataHeaderRow || position == blockBoxHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == specialAttentionEnabledRow || position == signInEnabledRow || position == activeEnabledRow || position == localEditMessageRow || position == localEditTimeRow || position == localEditAvatarRow || position == localEditBioRow || position == builtinCameraRow || position == builtinVideoSoundRow || position == builtinRoundVideoRow || position == builtinSquareVideoRow || position == builtinRectangleVideoRow || position == videoToGifRow || position == blockMasterRow || position == blockMutualGroupMessagesRow || position == blockWhitelistContactsRow || blockCategoryIndexForRow(position) >= 0) {
                return TYPE_CHECK;
            }
            if (position == comebackNoticeRow || position == specialAttentionNoticeRow || position == signInNoticeRow || position == activeNoticeRow || position == localNoticeRow || position == videoNoticeRow || position == cleanupNoticeRow || position == privacyNoticeRow || position == blockNoticeRow) {
                return TYPE_INFO_PRIVACY;
            }
            if (position == comebackEndRow || position == specialAttentionEndRow || position == signInEndRow || position == activeEndRow || position == localEndRow || position == videoEndRow || position == cleanupEndRow || position == privacyEndRow || position == blockEndRow) {
                return TYPE_SHADOW;
            }
            return TYPE_SETTINGS;
        }
    }

    private void executeCleanupDirectly(HuanghunExtensionHelper.CleanupAction action) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog progress = new AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();
        HuanghunExtensionHelper.runCleanup(currentAccount, action, scheduled -> AndroidUtilities.runOnUIThread(() -> {
            try {
                if (progress.isShowing()) {
                    progress.dismiss();
                }
                if (getParentActivity() != null) {
                    BulletinFactory.of(NekoExtensionsActivity.this)
                            .createSimpleBulletin(R.raw.done, LocaleController.formatString(R.string.HuanghunCleanupScheduled, scheduled))
                            .show();
                }
            } catch (Throwable error) {
                FileLog.e(error);
            }
        }));
    }

    private void showTimeRangeCleanupDialog() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourceProvider);
        builder.setTitle(getString(R.string.HuanghunClearMessagesByTime));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(10), AndroidUtilities.dp(24), 0);

        TextView modeTitle = new TextView(context);
        modeTitle.setTypeface(AndroidUtilities.regular());
        modeTitle.setText("请选择删除模式：");
        modeTitle.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        container.addView(modeTitle);

        final android.widget.RadioGroup modeGroup = new android.widget.RadioGroup(context);
        modeGroup.setOrientation(android.widget.RadioGroup.VERTICAL);
        android.widget.RadioButton rb1 = new android.widget.RadioButton(context);
        rb1.setId(View.generateViewId());
        rb1.setText("删除指定时间之前");
        modeGroup.addView(rb1);
        android.widget.RadioButton rb2 = new android.widget.RadioButton(context);
        rb2.setId(View.generateViewId());
        rb2.setText("指定时间段（例如：2025-08-16 至 2026-03-17）");
        modeGroup.addView(rb2);
        modeGroup.check(rb1.getId());
        container.addView(modeGroup);

        TextView dateTitle = new TextView(context);
        dateTitle.setTypeface(AndroidUtilities.regular());
        dateTitle.setText("\n请输入日期（格式 YYYY-MM-DD）：");
        dateTitle.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        container.addView(dateTitle);

        LinearLayout dateLayout = new LinearLayout(context);
        dateLayout.setOrientation(LinearLayout.HORIZONTAL);

        EditTextBoldCursor inputStart = new EditTextBoldCursor(context);
        inputStart.setHint("开始日期");
        inputStart.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        inputStart.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        inputStart.setInputType(InputType.TYPE_CLASS_DATETIME);
        inputStart.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputField));
        dateLayout.addView(inputStart, LayoutHelper.createLinear(0, 48, 1.0f, 0, 0, 4, 0));

        EditTextBoldCursor inputEnd = new EditTextBoldCursor(context);
        inputEnd.setHint("结束日期");
        inputEnd.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        inputEnd.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        inputEnd.setInputType(InputType.TYPE_CLASS_DATETIME);
        inputEnd.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputField));
        dateLayout.addView(inputEnd, LayoutHelper.createLinear(0, 48, 1.0f, 4, 0, 0, 0));

        inputStart.setOnClickListener(v -> showDatePicker(inputStart));
        inputEnd.setOnClickListener(v -> showDatePicker(inputEnd));
        HuanghunExtensionHelper.loadAccountMessageTimeBounds(currentAccount, (earliestMillis, latestMillis) -> {
            inputStart.setText(formatDate(earliestMillis));
            inputEnd.setText(formatDate(latestMillis));
        });
        container.addView(dateLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 12));

        TextView scopeTitle = new TextView(context);
        scopeTitle.setTypeface(AndroidUtilities.regular());
        scopeTitle.setText("\n请选择清理范围：");
        scopeTitle.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        container.addView(scopeTitle);

        final android.widget.RadioGroup scopeGroup = new android.widget.RadioGroup(context);
        scopeGroup.setOrientation(android.widget.RadioGroup.VERTICAL);
        android.widget.RadioButton sb1 = new android.widget.RadioButton(context);
        sb1.setId(View.generateViewId());
        sb1.setText("群或频道");
        scopeGroup.addView(sb1);
        android.widget.RadioButton sb2 = new android.widget.RadioButton(context);
        sb2.setId(View.generateViewId());
        sb2.setText("用户发送的消息（包含机器人）");
        scopeGroup.addView(sb2);
        android.widget.RadioButton sb3 = new android.widget.RadioButton(context);
        sb3.setId(View.generateViewId());
        sb3.setText("两者都选");
        scopeGroup.addView(sb3);
        scopeGroup.check(sb1.getId());
        container.addView(scopeGroup);

        builder.setView(container);
        builder.setPositiveButton(getString(R.string.OK), null);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            boolean rangeMode = rb2.isChecked();
            long endTime = parseDateAtDayBoundary(inputEnd.getText().toString(), true);
            long startTime = rangeMode ? parseDateAtDayBoundary(inputStart.getText().toString(), false) : 0L;
            if (endTime <= 0L) {
                inputEnd.setError("请选择有效的结束日期");
                return;
            }
            if (rangeMode && startTime <= 0L) {
                inputStart.setError("请选择有效的开始日期");
                return;
            }
            if (rangeMode && startTime > endTime) {
                inputStart.setError("开始日期不能晚于结束日期");
                return;
            }
            int mode = rangeMode ? 1 : 0;
            int scope = sb3.isChecked() ? 0 : (sb2.isChecked() ? 2 : 1);
            dialog.dismiss();
            showTimeCleanupConfirmation(mode, startTime, endTime, scope);
        }));
        showDialog(dialog);
    }

    private void showDatePicker(EditTextBoldCursor target) {
        Calendar calendar = Calendar.getInstance();
        long selected = parseDateAtDayBoundary(target.getText().toString(), false);
        if (selected > 0L) {
            calendar.setTimeInMillis(selected);
        }
        DatePickerDialog picker = new DatePickerDialog(getParentActivity(), (view, year, month, dayOfMonth) -> {
            target.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth));
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH));
        picker.show();
    }

    private String formatDate(long value) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(value));
    }

    private long parseDateAtDayBoundary(String text, boolean endOfDay) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setLenient(false);
            Date date = format.parse(text.trim());
            if (date == null) {
                return 0L;
            }
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(date);
            calendar.set(Calendar.HOUR_OF_DAY, endOfDay ? 23 : 0);
            calendar.set(Calendar.MINUTE, endOfDay ? 59 : 0);
            calendar.set(Calendar.SECOND, endOfDay ? 59 : 0);
            calendar.set(Calendar.MILLISECOND, endOfDay ? 999 : 0);
            return calendar.getTimeInMillis();
        } catch (ParseException | NullPointerException ignored) {
            return 0L;
        }
    }

    private void showTimeCleanupConfirmation(int mode, long startTime, long endTime, int scope) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        String timeRange = mode == 0 ? "结束日期之前的记录" : formatDate(startTime) + " 至 " + formatDate(endTime) + "（包含当天）";
        String scopeText = scope == 0 ? "群或频道和用户消息" : (scope == 1 ? "群或频道" : "用户消息（包含机器人）");
        AlertDialog dialog = new AlertDialog.Builder(context, resourceProvider)
                .setTitle("确认清理指定时间记录")
                .setMessage("确认要清理 " + timeRange + " 的 " + scopeText + " 吗？\n\n点击“确认清理”后将立即开始执行；点击“取消”则不会进行任何清理。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认清理", (d, which) -> executeTimeCleanup(mode, startTime, endTime, scope))
                .create();
        showDialog(dialog);
    }

    private void executeTimeCleanup(int mode, long startTime, long endTime, int scope) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog progress = new AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(false);
        progress.show();
        HuanghunExtensionHelper.clearMessagesByTime(currentAccount, mode, startTime, endTime, scope, scheduled -> AndroidUtilities.runOnUIThread(() -> {
            try {
                if (progress.isShowing()) {
                    progress.dismiss();
                }
                if (getParentActivity() != null) {
                    BulletinFactory.of(NekoExtensionsActivity.this)
                            .createSimpleBulletin(R.raw.done, LocaleController.formatString(R.string.HuanghunCleanupScheduled, scheduled))
                            .show();
                }
            } catch (Throwable error) {
                FileLog.e(error);
            }
        }));
    }
}
