package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CheckBoxSquare;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.TextViewSwitcher;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.ui.Wallet.WalletLocalLedger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.utils.GsonUtil;
import xyz.nextalone.nagram.helper.LocalGramHelper;
import xyz.nextalone.nagram.helper.LocalProfileGiftData;
import xyz.nextalone.nagram.helper.LocalProfileGiftHelper;
import xyz.nextalone.nagram.helper.LocalStarsHelper;

/**
 * Huanghun cloud backup: settings, membership and feature data.
 *
 * <p>The backup payload is unchanged from the old Bot Cloud era
 * ({@code neko_settings*} keys, gzip+Base64, 3000-char shards); only the
 * transport moved to the user's own server (see
 * {@link CloudStorageHelper}). The server keeps the latest and the
 * previous generation per Telegram account, and restoring asks which
 * one to use, labelled with its backup time.
 *
 * <p>Auto sync is on by default: any Huanghun plugin setting change
 * (every preference file that feeds the backup is listened to) schedules
 * a debounced upload, so a burst of changes becomes one backup. The
 * same trigger republishes the account's public display state
 * (Premium / gifts / Stars / Gram / wallet) that other Huanghun users
 * see read-only on the profile.
 *
 * <p>Opening the app or switching account pulls the newest backup for
 * that account when another device uploaded something newer, applying
 * membership data live (no restart). Private backups are isolated per
 * Telegram uid on the server and restored per uid locally, so accounts
 * never mix; a backup section for an account that is not logged in is
 * stashed and applied when that exact account logs in.
 */
public class CloudSettingsHelper {
    public static final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (preferences, key) -> CloudSettingsHelper.getInstance().onPreferenceChanged(key);

    private static final SharedPreferences preferences =
            ApplicationLoader.applicationContext.getSharedPreferences("nekocloud", Context.MODE_PRIVATE);

    private static final String SETTINGS_CHUNKS_COUNT_KEY = "neko_settings";
    private static final String SETTINGS_CHUNK_KEY_PREFIX = "neko_settings_";
    private static final String SETTINGS_UPDATED_AT_KEY = "neko_settings_updated_at";
    private static final String SETTINGS_ENCODING_KEY = "neko_settings_encoding";
    private static final String SETTINGS_ENCODING_GZIP_BASE64_V1 = "gzip_base64_v1";
    private static final int MAX_CHUNK_CHARS = 3000;
    private static final int RESTORE_BATCH_SIZE = 50;
    private static final long AUTO_SYNC_DEBOUNCE_MS = 10 * 60_000L;
    private static final long PULL_THROTTLE_MS = 30_000L;

    // Every preference file whose contents feed the backup. A change in
    // any of them is a Huanghun plugin setting change and schedules an
    // auto backup. Pet / video / camera files are absent on purpose:
    // their data never enters the backup, so changing them must not
    // trigger one either.
    private static final String[] LISTENED_PREFS = {
            "nkmrcfg", "mainconfig", "userconfing", "nekox_config",
            "nekopasscode", "bing_translator_config", "microsoft_translator_config",
            "nekoemojis", "nekorecentdialogs", "huanghun_glass_tuning",
            "huanghun_local_gifts", "huanghun_local_gifted_premium",
            "huanghun_wallet_local", "gram_wallet", "huanghun_sign_in"
    };
    private static final HashSet<String> listenedNames = new HashSet<>();
    private static final ArrayList<SharedPreferences> listenedPrefs = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    // Auto sync defaults to on; only an explicit opt-out turns it off.
    private boolean autoSync = preferences.getBoolean("auto_sync", true);
    private boolean syncInProgress;
    private boolean syncQueued;
    private final ArrayList<Utilities.Callback2<Boolean, String>> queuedSyncCallbacks = new ArrayList<>();
    private int suppressAutoSyncCount;
    private long lastLocalChangeAt;
    private long lastPullCheckAt;
    private long cloudUpdatedAt;
    private int autoSyncFailures;
    private long lastFailureNoticeAt;
    private long lastPendingCheckAt;
    private long syncStartedChangeAt;
    // Preference writes before the first pull check finishes are mostly
    // startup/system writes; counting them as local edits made every
    // cold start look newer than the cloud copy, so a second device
    // never pulled the uploaded backup and republished its empty state.
    private boolean initialPullDone;

    private final Runnable cloudSyncRunnable = () -> {
        // Handler-thread entry on the startup path: never crash open.
        try {
            cloudSyncRunnableInternal();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    };

    private void cloudSyncRunnableInternal() {
        syncQueued = false;
        syncToCloud(UserConfig.selectedAccount, (success, error) -> {
            if (success) {
                autoSyncFailures = 0;
                if (preferences.getLong("pending_auto_sync_at", 0L) <= syncStartedChangeAt) {
                    preferences.edit().remove("pending_auto_sync_at").apply();
                }
                return;
            }
            // Never fail silently forever (v15 did, against a stale
            // server address): retry with backoff and tell the user.
            FileLog.e("Huanghun cloud auto sync failed: " + error);
            autoSyncFailures++;
            long delay = error != null && error.contains("rate_limited")
                    ? 10 * 60_000L
                    : Math.min(300_000L, 30_000L << Math.min(autoSyncFailures - 1, 3));
            if (autoSync) {
                scheduleCloudSyncRetry(delay);
            }
            long now = System.currentTimeMillis();
            if (now - lastFailureNoticeAt > 10 * 60_000L) {
                lastFailureNoticeAt = now;
                showAutoSyncFailureNotice(error);
            }
        });
    }

    private void scheduleCloudSyncRetry(long delay) {
        handler.removeCallbacks(cloudSyncRunnable);
        handler.postDelayed(cloudSyncRunnable, delay);
    }

    private void showAutoSyncFailureNotice(String error) {
        AndroidUtilities.runOnUIThread(() -> {
            try {
                LaunchActivity activity = LaunchActivity.instance;
                if (activity != null && !activity.isFinishing()) {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(activity), null)
                            .createSimpleBulletin(R.raw.error, "黄昏云自动同步失败，将自动重试",
                                    error == null ? "" : error)
                            .show();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static CloudSettingsHelper getInstance() {
        return InstanceHolder.instance;
    }

    // ------------------------------------------------------------------
    // Auto-sync triggers
    // ------------------------------------------------------------------

    /**
     * Registers the change listener on every backed-up preference file,
     * including the per-account ones for currently logged-in accounts.
     * Idempotent; call again after login / account switch so new
     * accounts' files are covered too.
     */
    public static synchronized void registerAutoSyncListeners() {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        for (String name : LISTENED_PREFS) {
            listenTo(name);
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (!config.isClientActivated() || config.getClientUserId() <= 0) {
                continue;
            }
            long uid = config.getClientUserId();
            listenTo("huanghun_special_attention_" + uid);
            listenTo("huanghun_block_" + uid);
            listenTo("huanghun_privacy_folder_" + account);
            listenTo("gram_wallet_topups" + account);
        }
    }

    private static void listenTo(String name) {
        if (!listenedNames.add(name)) {
            return;
        }
        SharedPreferences prefs = ApplicationLoader.applicationContext
                .getSharedPreferences(name, Context.MODE_PRIVATE);
        // SharedPreferences keeps listeners weakly; keep a strong
        // reference to the preferences objects themselves.
        listenedPrefs.add(prefs);
        prefs.registerOnSharedPreferenceChangeListener(listener);
    }

    private void onPreferenceChanged(String key) {
        try {
            onPreferenceChangedInternal(key);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private void onPreferenceChangedInternal(String key) {
        if (suppressAutoSyncCount > 0 || !initialPullDone) {
            return;
        }
        if (key != null && SettingsBackupHelper.isExcludedCloudKey(key)) {
            return;
        }
        lastLocalChangeAt = System.currentTimeMillis();
        preferences.edit().putLong("pending_auto_sync_at", lastLocalChangeAt).apply();
        doAutoSync();
    }

    public void doAutoSync() {
        scheduleAutoSync(AUTO_SYNC_DEBOUNCE_MS);
    }

    private void scheduleAutoSync(long delayMs) {
        if (!autoSync) {
            return;
        }
        // Ten quiet minutes: every new change resets the timer, so a
        // complete round of edits merges into a single backup.
        handler.removeCallbacks(cloudSyncRunnable);
        handler.postDelayed(cloudSyncRunnable, Math.max(0L, delayMs));
    }

    /** Re-arm a pending backup after restart / foreground. */
    private void resumePendingAutoSync() {
        if (!autoSync) {
            return;
        }
        long pendingAt = preferences.getLong("pending_auto_sync_at", 0L);
        if (pendingAt <= 0L) {
            return;
        }
        lastLocalChangeAt = Math.max(lastLocalChangeAt, pendingAt);
        long remaining = pendingAt + AUTO_SYNC_DEBOUNCE_MS - System.currentTimeMillis();
        scheduleAutoSync(remaining);
    }

    /** Runs {@code action} without its preference writes re-triggering auto sync. */
    private void withAutoSyncSuppressed(Runnable action) {
        suppressAutoSyncCount++;
        try {
            action.run();
        } finally {
            // Preference listeners fire asynchronously on some Android
            // versions; release the suppression a little later.
            handler.postDelayed(() -> suppressAutoSyncCount--, 1500L);
        }
    }

    // ------------------------------------------------------------------
    // App open / account switch: pull newest, then publish own state
    // ------------------------------------------------------------------

    public void onAppForeground() {
        // Each step isolated: cloud work runs on the startup path and
        // must never crash the app on open, whatever the server returns.
        try { registerAutoSyncListeners(); } catch (Throwable e) { FileLog.e(e); }
        try { resumePendingAutoSync(); } catch (Throwable e) { FileLog.e(e); }
        try { pullLatestIfNewer(UserConfig.selectedAccount); } catch (Throwable e) { FileLog.e(e); }
        try { checkPendingDeviceApprovals(UserConfig.selectedAccount); } catch (Throwable e) { FileLog.e(e); }
        try { HuanghunPublicStateHelper.refreshAllLocalAccounts(); } catch (Throwable e) { FileLog.e(e); }
    }

    public void onAccountSwitched(int account) {
        try { registerAutoSyncListeners(); } catch (Throwable e) { FileLog.e(e); }
        lastPullCheckAt = 0L;
        try { pullLatestIfNewer(account); } catch (Throwable e) { FileLog.e(e); }
        try { checkPendingDeviceApprovals(account); } catch (Throwable e) { FileLog.e(e); }
    }

    /**
     * New-device join requests for this account: an already-registered
     * device approves in-app (no enrollment codes anywhere).
     */
    private void checkPendingDeviceApprovals(int account) {
        long now = System.currentTimeMillis();
        if (now - lastPendingCheckAt < PULL_THROTTLE_MS) {
            return;
        }
        lastPendingCheckAt = now;
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        if (storage.getUid() <= 0) {
            return;
        }
        storage.getPendingDevices((pending, error) -> {
            if (error != null || pending == null || pending.length() == 0) {
                return;
            }
            JSONObject first = pending.optJSONObject(0);
            if (first == null) {
                return;
            }
            String deviceId = first.optString("device_id");
            String label = first.optString("label", "新设备");
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    LaunchActivity activity = LaunchActivity.instance;
                    if (activity == null || activity.isFinishing()) {
                        return;
                    }
                    new AlertDialog.Builder(activity, null)
                            .setTitle("新设备加入黄昏云备份")
                            .setMessage("设备「" + label + "」请求加入本账号的云备份。批准后它可以同步和恢复本账号备份。不是你的设备请拒绝。")
                            .setPositiveButton("批准", (dialog, which) ->
                                    storage.decidePendingDevice(deviceId, true, (res, e) -> {
                                    }))
                            .setNegativeButton("拒绝", (dialog, which) ->
                                    storage.decidePendingDevice(deviceId, false, (res, e) -> {
                                    }))
                            .show();
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            });
        });
    }

    /**
     * Multi-device convergence for one account: if another device
     * uploaded a newer backup, download and apply it live. Unsynced
     * local changes win instead (they are uploaded, not overwritten).
     */
    public void pullLatestIfNewer(int account) {
        long now = System.currentTimeMillis();
        if (now - lastPullCheckAt < PULL_THROTTLE_MS) {
            return;
        }
        lastPullCheckAt = now;
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        long uid = storage.getUid();
        if (uid <= 0) {
            return;
        }
        storage.getItem(SETTINGS_UPDATED_AT_KEY, (res, error) -> {
            initialPullDone = true;
            if (error != null) {
                // Unreachable / not yet approved device: never seed an
                // upload or publish this device's possibly-empty state
                // over the real backup. Retry on the next foreground.
                FileLog.e("Huanghun cloud pull check failed: " + error);
                lastPullCheckAt = System.currentTimeMillis() - PULL_THROTTLE_MS + 5_000L;
                return;
            }
            if (!AndroidUtilities.isNumeric(res)) {
                // Confirmed: no cloud backup yet for this account.
                publishPublicState(account);
                if (autoSync) {
                    scheduleAutoSync(0L);
                }
                return;
            }
            long cloudAt = Long.parseLong(res);
            cloudUpdatedAt = cloudAt;
            long knownAt = preferences.getLong("cloud_updated_at_" + uid, 0L);
            long uploadedAt = preferences.getLong("synced_at_" + uid, 0L);
            // Last write wins: unsynced local changes newer than the
            // cloud copy are uploaded, never overwritten by a pull.
            boolean localDirty = lastLocalChangeAt > uploadedAt
                    && lastLocalChangeAt > cloudAt;
            if (cloudAt > knownAt && cloudAt > uploadedAt && !localDirty) {
                restoreFromCloud(account, (success, restoreError) -> {
                    if (success) {
                        preferences.edit()
                                .putLong("cloud_updated_at_" + uid, cloudAt)
                                .putLong("synced_at_" + uid, cloudAt)
                                .apply();
                        publishPublicState(account);
                    } else {
                        FileLog.e("Huanghun cloud pull failed: " + restoreError);
                    }
                });
            } else {
                if (autoSync && uploadedAt <= 0) {
                    scheduleAutoSync(0L);
                } else if (autoSync && localDirty) {
                    long remaining = lastLocalChangeAt + AUTO_SYNC_DEBOUNCE_MS
                            - System.currentTimeMillis();
                    scheduleAutoSync(remaining);
                }
                publishPublicState(account);
            }
        });
    }

    // ------------------------------------------------------------------
    // Upload
    // ------------------------------------------------------------------

    private void syncToCloud(int account, Utilities.Callback2<Boolean, String> callback) {
        if (syncInProgress) {
            // Queue behind the running upload and report the real
            // result; a manual tap must never claim success early.
            syncQueued = true;
            if (callback != null) {
                queuedSyncCallbacks.add(callback);
            }
            return;
        }
        syncInProgress = true;
        initialPullDone = true;
        syncStartedChangeAt = lastLocalChangeAt;
        try {
            String settingsJson = SettingsBackupHelper.backupSettingsJson(true, 0);
            String payload = gzipBase64Encode(settingsJson);
            int numChunks = (int) Math.ceil((double) payload.length() / MAX_CHUNK_CHARS);
            syncChunk(account, payload, 0, numChunks, (success, error) -> {
                if (success) {
                    if (preferences.getLong("pending_auto_sync_at", 0L) <= syncStartedChangeAt) {
                        preferences.edit().remove("pending_auto_sync_at").apply();
                        handler.removeCallbacks(cloudSyncRunnable);
                    }
                    // Backup uploaded is not enough: the membership /
                    // gifts / balances other devices see come from the
                    // public state, so publish it (for every logged-in
                    // account in the backup) and only then report the
                    // real result instead of silent success.
                    publishAllPublicStates(account, publishError -> {
                        syncInProgress = false;
                        if (callback != null) {
                            callback.run(publishError == null,
                                    publishError == null ? null
                                            : "备份已上传，效果发布失败: " + publishError);
                        }
                        drainQueuedSync(account);
                    });
                    return;
                }
                syncInProgress = false;
                if (callback != null) {
                    callback.run(false, error);
                }
                drainQueuedSync(account);
            });
        } catch (Throwable error) {
            syncInProgress = false;
            FileLog.e(error);
            if (callback != null) {
                callback.run(false, error.toString());
            }
        }
    }

    private void syncChunk(int account, String setting, int index, int numChunks,
                           Utilities.Callback2<Boolean, String> callback) {
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        if (index >= numChunks) {
            storage.setItem(SETTINGS_CHUNKS_COUNT_KEY, String.valueOf(numChunks), (res, error) -> {
                if (error != null) {
                    callback.run(false, error);
                    return;
                }
                long updatedAt = System.currentTimeMillis();
                // updated_at then encoding, in this order: the server
                // snapshots the completed set into latest/previous when
                // the encoding key lands.
                storage.setItem(SETTINGS_UPDATED_AT_KEY, String.valueOf(updatedAt), (res2, error2) -> {
                    if (error2 != null) {
                        callback.run(false, error2);
                        return;
                    }
                    storage.setItem(SETTINGS_ENCODING_KEY, SETTINGS_ENCODING_GZIP_BASE64_V1, (res3, error3) -> {
                        if (error3 != null) {
                            callback.run(false, error3);
                            return;
                        }
                        long uid = storage.getUid();
                        cloudUpdatedAt = updatedAt;
                        preferences.edit()
                                .putLong("updated_at", updatedAt)
                                .putLong("synced_at_" + uid, updatedAt)
                                .putLong("cloud_updated_at_" + uid, updatedAt)
                                .apply();
                        callback.run(true, null);
                    });
                });
            });
            return;
        }

        int startIndex = index * MAX_CHUNK_CHARS;
        int endIndex = Math.min(startIndex + MAX_CHUNK_CHARS, setting.length());
        String chunk = setting.substring(startIndex, endIndex);
        storage.setItem(SETTINGS_CHUNK_KEY_PREFIX + index, chunk, (res, error) -> {
            if (error != null) {
                callback.run(false, error);
            } else {
                syncChunk(account, setting, index + 1, numChunks, callback);
            }
        });
    }

    // ------------------------------------------------------------------
    // Public display state (own account)
    // ------------------------------------------------------------------

    /**
     * Publishes this account's local Premium / gifts / Stars / Gram /
     * wallet display data. Other Huanghun clients read it read-only;
     * it grants nothing on Telegram's side.
     */
    private void drainQueuedSync(int account) {
        if (!syncQueued) {
            return;
        }
        syncQueued = false;
        ArrayList<Utilities.Callback2<Boolean, String>> queued =
                new ArrayList<>(queuedSyncCallbacks);
        queuedSyncCallbacks.clear();
        syncToCloud(account, (queuedSuccess, queuedError) -> {
            for (Utilities.Callback2<Boolean, String> queuedCallback : queued) {
                queuedCallback.run(queuedSuccess, queuedError);
            }
        });
    }

    /** Publishes every logged-in account; selected account's error wins. */
    private void publishAllPublicStates(int selectedAccount,
                                        Utilities.Callback<String> done) {
        ArrayList<Integer> accounts = new ArrayList<>();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (config.isClientActivated() && config.getClientUserId() > 0) {
                accounts.add(account);
            }
        }
        if (!accounts.contains(selectedAccount)) {
            accounts.add(0, selectedAccount);
        }
        publishNextPublicState(accounts, 0, selectedAccount, null, done);
    }

    private void publishNextPublicState(ArrayList<Integer> accounts, int index,
                                        int selectedAccount, String selectedError,
                                        Utilities.Callback<String> done) {
        if (index >= accounts.size()) {
            done.run(selectedError);
            return;
        }
        int account = accounts.get(index);
        if (account != selectedAccount) {
            // A logged-in account with no local display data on this
            // device must not wipe its published state with an empty
            // whole-state replace.
            JSONObject local = buildPublicState(account);
            if (local == null || isEmptyPublicState(local)) {
                publishNextPublicState(accounts, index + 1, selectedAccount,
                        selectedError, done);
                return;
            }
        }
        publishPublicState(account, error -> publishNextPublicState(
                accounts, index + 1, selectedAccount,
                account == selectedAccount ? error : selectedError, done));
    }

    static boolean isEmptyPublicState(JSONObject state) {
        JSONObject premium = state.optJSONObject("premium");
        if (premium != null && premium.optBoolean("active", false)) {
            return false;
        }
        return (state.optJSONArray("mountedGiftIds") == null
                || state.optJSONArray("mountedGiftIds").length() == 0)
                && (state.optJSONArray("gifts") == null
                || state.optJSONArray("gifts").length() == 0)
                && state.optLong("stars") == 0
                && state.optLong("gram") == 0
                && state.optDouble("walletBalance", 0) == 0
                && (state.optJSONObject("emojiStatus") == null
                || state.optJSONObject("emojiStatus").optLong("documentId") == 0)
                && HuanghunBusinessHelper.isEmpty(state.optJSONObject("business"));
    }

    public void publishPublicState(int account) {
        publishPublicState(account, error -> {
            if (error != null) {
                FileLog.e("Huanghun public state publish failed: " + error);
            }
        });
    }

    public void publishPublicState(int account, Utilities.Callback<String> done) {
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        long uid = storage.getUid();
        if (uid <= 0) {
            done.run("NO_ACCOUNT");
            return;
        }
        JSONObject state = buildPublicState(account);
        if (state == null) {
            done.run("USER_NOT_LOADED");
            return;
        }
        if (isEmptyPublicState(state)) {
            // Whole-state replace with an empty state would wipe the
            // published membership / gifts / balances (including effects
            // merged in by other senders) whenever this device has no
            // local display data yet: fresh install, clone, or a
            // not-yet-restored selected account. The non-selected path
            // in publishNextPublicState already skips empty states;
            // the selected account needs the same guard, since most
            // publish entry points call this method directly. A
            // genuinely empty account has nothing to publish, so skip
            // as success instead of failing the surrounding sync;
            // any non-empty state publishes exactly as before.
            done.run(null);
            return;
        }
        storage.putPublicState(state, (res, error) -> done.run(error));
        HuanghunPublicStateHelper.refreshLocalAccount(account);
    }

    /** Gift sent: publish into recipient state right away, no debounce. */
    public static void publishGiftImmediately(int account, long recipientId,
                                              LocalProfileGiftData gift) {
        if (recipientId <= 0 || gift == null) return;
        try {
            JSONObject body = new JSONObject();
            body.put("gift", publicGiftJson(gift));
            CloudStorageHelper.getInstance(account).mergePublicState(recipientId, body,
                    (res, error) -> {
                        if (error != null) FileLog.e("gift merge publish failed: " + error);
                        else HuanghunPublicStateHelper.fetchNow(account, recipientId);
                    });
        } catch (Throwable e) { FileLog.e(e); }
    }

    /** Local TON sent: merge credit into recipient + republish own balance now. */
    public static void publishLocalTransferImmediately(int account, long recipientId,
                                                       long amountNanos, String transferId) {
        // Sender balance changed in the local ledger: publish immediately
        // instead of waiting for the private-backup debounce.
        try { getInstance().publishPublicState(account); } catch (Throwable e) { FileLog.e(e); }
        if (recipientId <= 0 || amountNanos <= 0) return;
        try {
            JSONObject transfer = new JSONObject();
            transfer.put("id", transferId == null ? "" : transferId);
            transfer.put("amountNanos", amountNanos);
            transfer.put("senderId", CloudStorageHelper.getInstance(account).getUid());
            JSONObject body = new JSONObject();
            body.put("walletTransfer", transfer);
            CloudStorageHelper.getInstance(account).mergePublicState(recipientId, body,
                    (res, error) -> {
                        if (error != null) FileLog.e("wallet merge publish failed: " + error);
                        else HuanghunPublicStateHelper.fetchNow(account, recipientId);
                    });
        } catch (Throwable e) { FileLog.e(e); }
    }

    // Durable outbox for gift/custom-emoji records: the merge used to
    // be fire-and-forget, so one server timeout permanently lost the
    // record and the recipient kept the plain fallback emoji.
    private static final String OUTBOX_PREFS = "huanghun_gift_record_outbox";
    private static final Handler OUTBOX_HANDLER = new Handler(Looper.getMainLooper());
    private static boolean outboxRetryScheduled;

    private static SharedPreferences outboxPrefs() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(OUTBOX_PREFS, Context.MODE_PRIVATE);
    }

    private static synchronized void outboxPut(int account, long recipientId,
                                               JSONObject record) {
        try {
            String key = account + ":" + recipientId + ":"
                    + record.optString("id", "");
            JSONObject entry = new JSONObject();
            entry.put("account", account);
            entry.put("recipientId", recipientId);
            entry.put("record", record);
            outboxPrefs().edit().putString(key, entry.toString()).commit();
        } catch (Throwable e) { FileLog.e(e); }
    }

    private static synchronized void outboxRemove(int account, long recipientId,
                                                  JSONObject record) {
        String key = account + ":" + recipientId + ":"
                + record.optString("id", "");
        outboxPrefs().edit().remove(key).commit();
    }

    /** Retries every pending record; safe to call on chat-list open. */
    public static void retryGiftRecordOutbox() {
        try {
            for (String value : outboxPrefs().getAll().values()
                    .toArray(new String[0])) {
                JSONObject entry = new JSONObject(value);
                publishGiftRecordImmediately(entry.optInt("account"),
                        entry.optLong("recipientId"),
                        entry.optJSONObject("record"));
            }
        } catch (Throwable e) { FileLog.e(e); }
    }

    private static synchronized void scheduleOutboxRetry() {
        if (outboxRetryScheduled) return;
        outboxRetryScheduled = true;
        OUTBOX_HANDLER.postDelayed(() -> {
            synchronized (CloudSettingsHelper.class) {
                outboxRetryScheduled = false;
            }
            retryGiftRecordOutbox();
        }, 15_000L);
    }

    /** Gift record (TON/gift/premium chat card): merge into recipient
     *  state right away so their chat shows the same record. */
    public static void publishGiftRecordImmediately(int account, long recipientId,
                                                    JSONObject record) {
        if (recipientId <= 0 || record == null) return;
        outboxPut(account, recipientId, record);
        try {
            JSONObject body = new JSONObject();
            body.put("giftRecord", record);
            CloudStorageHelper.getInstance(account).mergePublicState(recipientId, body,
                    (res, error) -> {
                        if (error != null) {
                            FileLog.e("gift record merge failed: " + error);
                            scheduleOutboxRetry();
                        } else {
                            outboxRemove(account, recipientId, record);
                        }
                    });
        } catch (Throwable e) {
            FileLog.e(e);
            scheduleOutboxRetry();
        }
    }

    /** Premium gifted: publish into recipient state right away. */
    public static void publishPremiumGiftImmediately(int account, long recipientId,
                                                     long untilMs) {
        if (recipientId <= 0 || untilMs <= 0) return;
        try {
            JSONObject body = new JSONObject();
            body.put("premiumUntilMs", untilMs);
            CloudStorageHelper.getInstance(account).mergePublicState(recipientId, body,
                    (res, error) -> {
                        if (error != null) FileLog.e("premium merge publish failed: " + error);
                        else HuanghunPublicStateHelper.fetchNow(account, recipientId);
                    });
        } catch (Throwable e) { FileLog.e(e); }
    }

    /** Builds one account's display-only public state, or null if not ready. */
    public static JSONObject buildPublicState(int account) {
        long uid = CloudStorageHelper.getInstance(account).getUid();
        if (uid <= 0) {
            return null;
        }
        try {
            JSONObject state = new JSONObject();
            JSONObject premium = new JSONObject();
            boolean localPremium = NekoConfig.localPremium.Bool()
                    || HuanghunPublicStateHelper.isPremiumActive(uid);
            premium.put("active", localPremium);
            Long emojiUntil = null;
            TLRPC.User self = UserConfig.getInstance(account).getCurrentUser();
            if (self == null) {
                // Non-selected accounts often have no loaded user object;
                // returning null here silently skipped publishing and
                // mirroring their membership/gifts entirely. Local gift
                // data is keyed by uid, so a bare user with the uid is
                // enough to build the real state.
                self = new TLRPC.TL_user();
                self.id = uid;
            }
            {

                ArrayList<LocalProfileGiftData> gifts =
                        LocalProfileGiftHelper.getMountedGiftData(self);
                // Worn-around-avatar set is local truth. The union above
                // can carry a stale cached copy of a just-unworn gift;
                // publishing its old flag kept it on other clients'
                // avatars, so override every flag from the local set
                // and publish the set itself for viewers to filter by.
                ArrayList<Long> mountedIds = LocalProfileGiftHelper.getMountedIds(uid);
                JSONArray giftArray = new JSONArray();
                for (LocalProfileGiftData gift : gifts) {
                    if (giftArray.length() >= 100) {
                        break;
                    }
                    JSONObject item = publicGiftJson(gift);
                    item.put("localStyle", mountedIds.contains(gift.getCollectibleId()));
                    giftArray.put(item);
                }
                state.put("gifts", giftArray);
                JSONArray mountedArray = new JSONArray();
                for (Long id : mountedIds) {
                    mountedArray.put(id.longValue());
                }
                state.put("mountedGiftIds", mountedArray);
                state.put("mountedUpdatedAt",
                        LocalProfileGiftHelper.getMountedChangedAt(uid));
            }
            // Emoji-status expiry doubles as the displayed Premium expiry
            // when the user set one; otherwise Premium has no end date.
            String emojiJson = ApplicationLoader.applicationContext
                    .getSharedPreferences("nkmrcfg", Context.MODE_PRIVATE)
                    .getString("useLocalEmojiStatusData_" + uid, null);
            long emojiDocumentId = 0L;
            long emojiUntilSec = 0L;
            if (!TextUtils.isEmpty(emojiJson)) {
                try {
                    JSONObject emojiData = new JSONObject(emojiJson);
                    emojiDocumentId = Math.max(0L, emojiData.optLong("documentId", 0L));
                    emojiUntilSec = Math.max(0L, emojiData.optLong("until", 0L));
                    if (emojiUntilSec > 0) {
                        emojiUntil = emojiUntilSec * 1000L;
                    }
                } catch (Exception ignored) {
                }
            }
            // Locally chosen premium emoji status is shared display state:
            // publish it so other Huanghun clients/accounts show the same
            // status instead of the server-side original. documentId 0
            // explicitly clears a previously published status.
            JSONObject emojiStatus = new JSONObject();
            emojiStatus.put("documentId", emojiDocumentId);
            emojiStatus.put("until", emojiUntilSec);
            state.put("emojiStatus", emojiStatus);
            long giftedUntil = HuanghunPublicStateHelper.premiumUntilMs(uid);
            long untilMs = Math.max(emojiUntil == null ? 0L : emojiUntil, giftedUntil);
            premium.put("until", untilMs <= 0 ? JSONObject.NULL : untilMs);
            state.put("premium", premium);
            state.put("stars", Math.max(0L, LocalStarsHelper.getBalance(account)));
            state.put("gram", Math.max(0L, LocalGramHelper.getBalance(account)));
            // Local wallet ledger part, in TON units. The on-chain part
            // is the official wallet balance and is not republished.
            double wallet = WalletLocalLedger.getSignedBalance(account)
                    / (double) WalletLocalLedger.NANOS_PER_TON;
            state.put("walletBalance", Math.max(0.0, wallet));
            // Local business hours/location: shared display state, and
            // the same JSON rides the private backup via nkmrcfg.
            JSONObject business = HuanghunBusinessHelper.getLocalJson(uid);
            if (business == null) {
                HuanghunPublicStateHelper.State cached =
                        HuanghunPublicStateHelper.getCached(uid);
                if (cached != null && (cached.businessHours != null
                        || cached.businessLocation != null)) {
                    // Adopt published copy (set on another device) so a
                    // whole-state republish does not wipe it.
                    business = new JSONObject();
                    if (cached.businessHours != null) {
                        business.put("timezone", cached.businessHours.timezone_id);
                        JSONArray weekly = new JSONArray();
                        for (org.telegram.tgnet.tl.TL_account.TL_businessWeeklyOpen period
                                : cached.businessHours.weekly_open) {
                            JSONArray pair = new JSONArray();
                            pair.put(period.start_minute);
                            pair.put(period.end_minute);
                            weekly.put(pair);
                        }
                        business.put("weekly", weekly);
                    }
                    if (cached.businessLocation != null) {
                        business.put("location", cached.businessLocation.address);
                        if (cached.businessLocation.geo_point != null) {
                            business.put("lat", cached.businessLocation.geo_point.lat);
                            business.put("lon", cached.businessLocation.geo_point._long);
                        }
                    }
                }
            }
            if (business != null) {
                state.put("business", business);
            }
            return state;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static JSONObject publicGiftJson(LocalProfileGiftData gift) throws Exception {
        JSONObject item = new JSONObject();
        item.put("collectibleId", gift.getCollectibleId());
        item.put("documentId", gift.getDocumentId());
        item.put("title", truncate(gift.getTitle()));
        item.put("slug", truncate(gift.getSlug()));
        item.put("patternDocumentId", gift.getPatternDocumentId());
        // Unsigned: the server rejects negative gift numbers.
        item.put("centerColor", gift.getCenterColor() & 0xFFFFFFFFL);
        item.put("edgeColor", gift.getEdgeColor() & 0xFFFFFFFFL);
        item.put("patternColor", gift.getPatternColor() & 0xFFFFFFFFL);
        item.put("textColor", gift.getTextColor() & 0xFFFFFFFFL);
        item.put("localStyle", gift.getLocalStyle());
        item.put("senderName", truncate(gift.getSenderName()));
        item.put("catalogGiftId", gift.getCatalogGiftId());
        item.put("giftNum", gift.getGiftNum());
        item.put("modelName", truncate(gift.getModelName()));
        item.put("patternName", truncate(gift.getPatternName()));
        item.put("backdropName", truncate(gift.getBackdropName()));
        item.put("valueAmount", Math.max(0L, gift.getValueAmount()));
        item.put("valueCurrency", truncate(gift.getValueCurrency()));
        item.put("valueUsdAmount", Math.max(0L, gift.getValueUsdAmount()));
        item.put("availabilityIssued", Math.max(0, gift.getAvailabilityIssued()));
        item.put("availabilityTotal", Math.max(0, gift.getAvailabilityTotal()));
        item.put("originalSenderId", gift.getOriginalSenderId());
        item.put("originalRecipientId", gift.getOriginalRecipientId());
        item.put("originalDate", gift.getOriginalDate());
        item.put("originalMessage", truncate(gift.getOriginalMessage()));
        // Full appearance: compact metadata rebuilt an ordinary-looking
        // card on the recipient profile (pattern/rarity/model lost).
        // Server field limits are cancelled; send the exact gift.
        item.put("patternDocumentData", gift.getPatternDocumentData() == null
                ? "" : gift.getPatternDocumentData());
        item.put("giftData", gift.getGiftData() == null ? "" : gift.getGiftData());
        return item;
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 256 ? value.substring(0, 256) : value;
    }

    // ------------------------------------------------------------------
    // Restore
    // ------------------------------------------------------------------

    private void restoreFromCloud(int account, Utilities.Callback2<Boolean, String> callback) {
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        storage.getItems(new String[]{SETTINGS_CHUNKS_COUNT_KEY, SETTINGS_ENCODING_KEY}, (meta, metaError) -> {
            if (metaError != null || meta == null) {
                callback.run(false, metaError);
                return;
            }
            String countStr = meta.get(SETTINGS_CHUNKS_COUNT_KEY);
            if (!AndroidUtilities.isNumeric(countStr)) {
                callback.run(false, null);
                return;
            }
            int numChunks;
            try {
                numChunks = Integer.parseInt(countStr);
            } catch (Exception e) {
                FileLog.e(e);
                callback.run(false, e.getLocalizedMessage());
                return;
            }
            String encoding = meta.get(SETTINGS_ENCODING_KEY);
            fetchChunksFromCloud(account, numChunks, 0, new StringBuilder(), (payload, chunksError) -> {
                if (chunksError != null) {
                    callback.run(false, chunksError);
                    return;
                }
                try {
                    String json = SETTINGS_ENCODING_GZIP_BASE64_V1.equals(encoding)
                            ? gzipBase64Decode(payload) : payload;
                    String[] report = new String[1];
                    Exception[] importError = new Exception[1];
                    withAutoSyncSuppressed(() -> {
                        try {
                            report[0] = SettingsBackupHelper.importSettings(GsonUtil.toJsonObject(json));
                        } catch (Exception e) {
                            importError[0] = e;
                        }
                    });
                    if (importError[0] != null) {
                        throw importError[0];
                    }
                    preferences.edit().putLong("updated_at", System.currentTimeMillis()).apply();
                    callback.run(true, report[0]);
                } catch (Exception e) {
                    FileLog.e(e);
                    callback.run(false, e.getLocalizedMessage());
                }
            });
        });
    }

    private void fetchChunksFromCloud(int account, int numChunks, int offset, StringBuilder sb,
                                      Utilities.Callback2<String, String> callback) {
        if (offset >= numChunks) {
            callback.run(sb.toString(), null);
            return;
        }
        int end = Math.min(offset + RESTORE_BATCH_SIZE, numChunks);
        String[] keys = new String[end - offset];
        for (int i = offset; i < end; i++) {
            keys[i - offset] = SETTINGS_CHUNK_KEY_PREFIX + i;
        }
        CloudStorageHelper.getInstance(account).getItems(keys, (res, error) -> {
            if (error != null || res == null) {
                callback.run(null, error);
                return;
            }
            for (int i = offset; i < end; i++) {
                String chunk = res.get(SETTINGS_CHUNK_KEY_PREFIX + i);
                if (chunk == null) {
                    callback.run(null, "Chunk " + i + " is missing");
                    return;
                }
                sb.append(chunk);
            }
            fetchChunksFromCloud(account, numChunks, end, sb, callback);
        });
    }

    private void deleteCloudBackup(int account, Utilities.Callback2<Boolean, String> callback) {
        CloudStorageHelper storage = CloudStorageHelper.getInstance(account);
        storage.getKeys((keys, error) -> {
            if (error != null) {
                callback.run(false, error);
                return;
            }
            if (keys == null || keys.length == 0) {
                callback.run(false, null);
                return;
            }
            ArrayList<String> nekoKeys = new ArrayList<>();
            for (String key : keys) {
                if (key.startsWith("neko_settings")) {
                    nekoKeys.add(key);
                }
            }
            if (nekoKeys.isEmpty()) {
                callback.run(false, null);
                return;
            }
            storage.removeItems(nekoKeys.toArray(new String[0]), (res, removeError) -> {
                if (removeError == null) {
                    // Deleting every neko_settings* key also clears both
                    // snapshot generations on the server.
                    cloudUpdatedAt = 0L;
                    long uid = storage.getUid();
                    preferences.edit()
                            .remove("cloud_updated_at_" + uid)
                            .remove("synced_at_" + uid)
                            .apply();
                    callback.run(true, null);
                } else {
                    callback.run(false, removeError);
                }
            });
        });
    }

    private static String gzipBase64Encode(String input) throws Exception {
        byte[] inputBytes = input.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(inputBytes);
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
    }

    @SuppressWarnings("StringOperationCanBeSimplified") // API 33
    private static String gzipBase64Decode(String input) throws Exception {
        byte[] compressed = Base64.decode(input, Base64.DEFAULT);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = gzip.read(buffer)) != -1) {
                baos.write(buffer, 0, read);
            }
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------
    // Dialog
    // ------------------------------------------------------------------

    private static String formatDateUntil(long date) {
        try {
            Calendar rightNow = Calendar.getInstance();
            int year = rightNow.get(Calendar.YEAR);
            rightNow.setTimeInMillis(date);
            int dateYear = rightNow.get(Calendar.YEAR);
            if (year == dateYear) {
                return LocaleController.getInstance().getFormatterBannedUntilThisYear().format(new Date(date));
            } else {
                return LocaleController.getInstance().getFormatterBannedUntil().format(new Date(date));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return "LOC_ERR";
    }

    private static String formatBackupTime(long dateMs) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(dateMs));
    }

    public void showDialog(BaseFragment parentFragment) {
        if (parentFragment == null) {
            return;
        }
        Context context = parentFragment.getParentActivity();
        Theme.ResourcesProvider resourcesProvider = parentFragment.getResourceProvider();
        int selectedAccount = UserConfig.selectedAccount;
        CloudStorageHelper storage = CloudStorageHelper.getInstance(selectedAccount);

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(getString(R.string.CloudConfig));
        builder.setMessage(AndroidUtilities.replaceTags(getString(R.string.CloudConfigDesc)));
        builder.setTopImage(R.drawable.cloud, Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));

        TextViewSwitcher syncedDate = new TextViewSwitcher(context);
        syncedDate.setFactory(() -> {
            TextView tv = new TextView(context);
            tv.setTypeface(AndroidUtilities.regular());
            tv.setGravity(Gravity.START);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            tv.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
            return tv;
        });
        syncedDate.setInAnimation(context, R.anim.alpha_in);
        syncedDate.setOutAnimation(context, R.anim.alpha_out);
        syncedDate.setText(formatSyncedDate(selectedAccount), false);

        ButtonWithCounterView restoreButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        restoreButton.setText(getString(R.string.CloudConfigRestore), false);
        restoreButton.setEnabled(false);
        restoreButton.setClickable(false);

        storage.getItem(SETTINGS_UPDATED_AT_KEY, (res, error) -> {
            boolean hasCloudData = error == null && AndroidUtilities.isNumeric(res);
            if (hasCloudData) {
                cloudUpdatedAt = Long.parseLong(res);
            }
            restoreButton.setEnabled(hasCloudData);
            restoreButton.setClickable(hasCloudData);
            syncedDate.setText(formatSyncedDate(selectedAccount));
        });

        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(LinearLayout.VERTICAL);

        ButtonWithCounterView buttonTextView = new ButtonWithCounterView(context, true, resourcesProvider).setRound();
        buttonTextView.setText(getString(R.string.CloudConfigSync), false);
        linearLayout.addView(buttonTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 0, 16, 0));
        buttonTextView.setOnClickListener(view -> {
            // Manual sync is immediate: it never waits for the ten
            // quiet minutes that govern auto sync.
            buttonTextView.setEnabled(false);
            buttonTextView.setClickable(false);
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            syncToCloud(selectedAccount, (success, error) -> {
                buttonTextView.setEnabled(true);
                buttonTextView.setClickable(true);
                syncedDate.setText(formatSyncedDate(selectedAccount));
                if (success) {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.done, "已同步到云端").show();
                } else {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigSyncFailed), error).show();
                    }
                }
                boolean hasCloudData = cloudUpdatedAt > 0;
                restoreButton.setEnabled(hasCloudData);
                restoreButton.setClickable(hasCloudData);
            });
        });

        linearLayout.addView(restoreButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        restoreButton.setOnClickListener(view -> {
            if (!restoreButton.isEnabled()) return;
            showRestoreChoice(parentFragment, selectedAccount, syncedDate, restoreButton);
        });

        ButtonWithCounterView deleteButton = new ButtonWithCounterView(context, false, resourcesProvider).setRound();
        deleteButton.setText(getString(R.string.DeleteCloudBackup), false);
        deleteButton.setTextColor(Theme.getColor(Theme.key_dialogTextRed));
        linearLayout.addView(deleteButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        deleteButton.setOnClickListener(view -> {
            syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
            deleteCloudBackup(selectedAccount, (success, error) -> {
                syncedDate.setText(formatSyncedDate(selectedAccount));
                if (!success) {
                    if (error == null) {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.info, getString(R.string.CloudConfigNoBackupToDelete)).show();
                    } else {
                        BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.DeleteCloudBackupFailed), error).show();
                    }
                } else {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.done, getString(R.string.DeleteCloudBackupSuccess)).show();
                    restoreButton.setEnabled(false);
                    restoreButton.setClickable(false);
                }
            });
        });

        MiniCheckBoxCell autoSyncCheck = new MiniCheckBoxCell(context, 8, resourcesProvider);
        autoSyncCheck.setTextAndValueAndCheck(getString(R.string.CloudConfigAutoSync), getString(R.string.CloudConfigAutoSyncDesc), autoSync);
        autoSyncCheck.setOnClickListener(view13 -> {
            autoSync = !autoSync;
            preferences.edit().putBoolean("auto_sync", autoSync).apply();
            autoSyncCheck.setChecked(autoSync);
            if (autoSync) {
                doAutoSync();
            }
        });
        linearLayout.addView(autoSyncCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 8, 8, 0));


        linearLayout.addView(syncedDate, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 8, 16, 0));

        builder.setView(linearLayout);
        parentFragment.showDialog(builder.create());
    }

    /** Latest vs previous generation, each labelled with its backup time. */
    private void showRestoreChoice(BaseFragment parentFragment, int account,
                                   TextViewSwitcher syncedDate, ButtonWithCounterView restoreButton) {
        Context context = parentFragment.getParentActivity();
        Theme.ResourcesProvider resourcesProvider = parentFragment.getResourceProvider();
        syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
        CloudStorageHelper.getInstance(account).getStorageBackups((backups, error) -> {
            if (error != null || backups == null || backups.length() == 0) {
                // No snapshot list (e.g. backup predates snapshots):
                // restore the live key area directly.
                doRestore(parentFragment, account, null, syncedDate);
                return;
            }
            syncedDate.setText(formatSyncedDate(account));
            CharSequence[] items = new CharSequence[Math.min(2, backups.length())];
            String[] backupIds = new String[items.length];
            for (int i = 0; i < items.length; i++) {
                JSONObject backup = backups.optJSONObject(i);
                backupIds[i] = backup == null ? null : backup.optString("backup_id");
                long updatedAtMs = backup == null ? 0L : backup.optLong("updated_at_ms", 0L);
                String label = i == 0 ? "最新备份" : "上一次备份";
                items[i] = updatedAtMs > 0
                        ? label + " · " + formatBackupTime(updatedAtMs)
                        : label;
            }
            AlertDialog.Builder choice = new AlertDialog.Builder(context, resourcesProvider);
            choice.setTitle(getString(R.string.CloudConfigRestore));
            choice.setItems(items, (dialog, which) -> {
                dialog.dismiss();
                doRestore(parentFragment, account, backupIds[which], syncedDate);
            });
            choice.setNegativeButton(getString(R.string.Cancel), null);
            parentFragment.showDialog(choice.create());
        });
    }

    private void doRestore(BaseFragment parentFragment, int account, String backupId,
                           TextViewSwitcher syncedDate) {
        Context context = parentFragment.getParentActivity();
        Theme.ResourcesProvider resourcesProvider = parentFragment.getResourceProvider();
        syncedDate.setText(AndroidUtilities.replaceTags(LocaleController.formatString(R.string.CloudConfigSyncing)));
        Utilities.Callback2<Boolean, String> onRestored = (success, error) -> {
            syncedDate.setText(formatSyncedDate(account));
            if (!success) {
                if (error == null) {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigRestoreFailed)).show();
                } else {
                    BulletinFactory.of(Bulletin.BulletinWindow.make(context), resourcesProvider).createSimpleBulletin(R.raw.error, getString(R.string.CloudConfigRestoreFailed), error).show();
                }
            } else {
                AlertDialog restart = new AlertDialog(context, 0);
                restart.setTitle("黄昏插件-设置");
                restart.setMessage((error == null ? "" : error + "\n\n") + getString(R.string.RestartAppToTakeEffect));
                restart.setPositiveButton(getString(R.string.OK), (__, ___) -> AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class)));
                restart.show();
            }
        };
        if (backupId == null) {
            restoreFromCloud(account, onRestored);
        } else {
            // Write the chosen generation back to the live key area on
            // the server first, then read it through the normal path.
            CloudStorageHelper.getInstance(account).restoreStorageBackup(backupId, (res, error) -> {
                if (error != null) {
                    onRestored.run(false, error);
                } else {
                    restoreFromCloud(account, onRestored);
                }
            });
        }
    }

    private String formatSyncedDate(int account) {
        long uid = CloudStorageHelper.getInstance(account).getUid();
        long localAt = uid > 0 ? preferences.getLong("synced_at_" + uid, 0L) : 0L;
        if (localAt <= 0) {
            localAt = preferences.getLong("updated_at", -1L);
        }
        return LocaleController.formatString(R.string.CloudConfigSyncDate,
                localAt > 0 ? formatDateUntil(localAt) : getString(R.string.CloudConfigSyncDateNever),
                cloudUpdatedAt > 0 ? formatDateUntil(cloudUpdatedAt) : getString(R.string.CloudConfigSyncDateNever));
    }

    private static final class InstanceHolder {
        private static final CloudSettingsHelper instance = new CloudSettingsHelper();
    }

    @SuppressLint("ViewConstructor")
    private static class MiniCheckBoxCell extends FrameLayout {

        private final TextView textView;
        private final TextView valueTextView;
        private final CheckBoxSquare checkBox;

        public MiniCheckBoxCell(Context context, int padding, Theme.ResourcesProvider resourcesProvider) {
            super(context);

            ScaleStateListAnimator.apply(this, .02f, 1.2f);

            setForeground(Theme.createRadSelectorDrawable(Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), .10f), 16, 16));

            LinearLayout linearLayout = new LinearLayout(context);
            linearLayout.setOrientation(LinearLayout.VERTICAL);

            textView = new TextView(context);
            textView.setTypeface(AndroidUtilities.regular());
            textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            textView.setLines(1);
            textView.setMaxLines(1);
            textView.setSingleLine(true);
            textView.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            textView.setEllipsize(TextUtils.TruncateAt.END);
            linearLayout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            valueTextView = new TextView(context);
            valueTextView.setTypeface(AndroidUtilities.regular());
            valueTextView.setTextColor(Theme.getColor(Theme.key_dialogIcon, resourcesProvider));
            valueTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            valueTextView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            valueTextView.setEllipsize(TextUtils.TruncateAt.END);
            linearLayout.addView(valueTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0));

            addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, LocaleController.isRTL ? 22 + padding : padding, 4, LocaleController.isRTL ? padding : 22 + padding, 4));

            checkBox = new CheckBoxSquare(context, true, resourcesProvider);
            addView(checkBox, LayoutHelper.createFrame(18, 18, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL, LocaleController.isRTL ? padding : 4, 0, LocaleController.isRTL ? 4 : padding, 0));
        }

        public void setTextAndValueAndCheck(String text, String value, boolean checked) {
            textView.setText(text);
            valueTextView.setText(value);
            checkBox.setChecked(checked, false);
        }

        public boolean isChecked() {
            return checkBox.isChecked();
        }

        public void setChecked(boolean checked) {
            checkBox.setChecked(checked, true);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.CheckBox");
            info.setCheckable(true);
            info.setChecked(checkBox.isChecked());
            StringBuilder sb = new StringBuilder();
            sb.append(textView.getText());
            if (!TextUtils.isEmpty(valueTextView.getText())) {
                sb.append('\n');
                sb.append(valueTextView.getText());
            }
            info.setContentDescription(sb);
        }
    }
}
