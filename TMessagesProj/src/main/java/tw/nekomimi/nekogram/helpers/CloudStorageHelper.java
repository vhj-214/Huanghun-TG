package tw.nekomimi.nekogram.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Huanghun cloud backup transport.
 *
 * <p>This used to tunnel the four Bot Cloud storage methods
 * ({@code saveStorageValue} / {@code getStorageValues} /
 * {@code deleteStorageValues} / {@code getStorageKeys}) through the
 * third-party {@code @NextAloneBot} WebView bot. It now talks to the
 * user's own backup server with exactly the same method names, key
 * names, payload encoding and shard layout, so the backup format above
 * this layer did not change at all:
 *
 * <pre>
 * POST /v1/storage/saveStorageValue    {"key","value"}   -&gt; {"ok":true}
 * POST /v1/storage/getStorageValues    {"keys":[...]}    -&gt; {"key":"value",...}
 * POST /v1/storage/deleteStorageValues {"keys":[...]}    -&gt; {"ok":true,...}
 * POST /v1/storage/getStorageKeys      {}                -&gt; ["key",...]
 * GET  /v1/storage/backups             latest + previous snapshot list
 * POST /v1/storage/restore             {"backup_id"}     pick a snapshot
 * PUT  /v1/public-state                own display state (premium/gifts/...)
 * GET  /v1/public-state/{uid}          another Huanghun user's display state
 * </pre>
 *
 * <p>Authentication is the server's device-key signature scheme: each
 * Telegram account gets its own ECDSA P-256 key pair whose private key
 * never leaves the Android Keystore; the server only stores the public
 * key. Every request is signed over method, path, uid, device id,
 * timestamp, a fresh nonce and the body hash (see the server README,
 * canonical strings {@code HH-BACKUP-REQ-v1} /
 * {@code HH-BACKUP-REGISTER-v1}). The Telegram uid alone is only an
 * identifier, never a credential, and all data is isolated per uid on
 * the server, so one account can never read or restore another
 * account's private backup.
 *
 * <p>The server address is built in and never shown in the UI. New
 * devices join by approval from an already-registered device of the
 * same account; there are no enrollment codes.
 */
public class CloudStorageHelper extends AccountInstance {

    private static final CloudStorageHelper[] Instance = new CloudStorageHelper[UserConfig.MAX_ACCOUNT_COUNT];

    /** Default backup server (Solare Singapore04, see huanghun-backup-server README). */
    public static final String DEFAULT_SERVER_URL = "http://sin04.solare.cc:26138";
    private static final String LEGACY_DEFAULT_SERVER_URL = "http://147.185.221.211:2044";

    private static final String PREFS = "nekocloud";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_ENROLLMENT_CODE = "enrollment_code";
    private static final String KEY_REGISTERED_PREFIX = "registered_";
    private static final String KEY_REGISTER_ATTEMPT_PREFIX = "register_attempt_";
    private static final long REGISTER_COOLDOWN_MS = 60_000L;
    private static final String KEY_KEY_VERSION_PREFIX = "key_version_";
    private static final String KEY_SERVER_TIME_OFFSET = "server_time_offset_sec";

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "huanghun-cloud");
        thread.setDaemon(true);
        return thread;
    });
    private static final SecureRandom RANDOM = new SecureRandom();

    public CloudStorageHelper(int num) {
        super(num);
    }

    public static CloudStorageHelper getInstance(int num) {
        CloudStorageHelper localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (CloudStorageHelper.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new CloudStorageHelper(num);
                }
            }
        }
        return localInstance;
    }

    // ------------------------------------------------------------------
    // Configuration
    // ------------------------------------------------------------------

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getServerUrl() {
        String url = prefs().getString(KEY_SERVER_URL, DEFAULT_SERVER_URL);
        if (LEGACY_DEFAULT_SERVER_URL.equals(url)) {
            // v15 shipped a stale default that never answered, so auto
            // sync silently failed forever. Migrate it to the real
            // server; registrations against the dead address are void.
            SharedPreferences.Editor editor = prefs().edit()
                    .putString(KEY_SERVER_URL, DEFAULT_SERVER_URL)
                    .remove(KEY_ENROLLMENT_CODE);
            for (String key : prefs().getAll().keySet()) {
                if (key.startsWith(KEY_REGISTERED_PREFIX)) {
                    editor.remove(key);
                }
            }
            editor.apply();
            return DEFAULT_SERVER_URL;
        }
        String normalized = normalizeServerUrl(url);
        return normalized == null ? DEFAULT_SERVER_URL : normalized;
    }

    /** Returns the normalized URL actually stored, or null when invalid. */
    public static String setServerUrl(String url) {
        String normalized = normalizeServerUrl(url);
        if (normalized == null) {
            return null;
        }
        SharedPreferences.Editor editor = prefs().edit().putString(KEY_SERVER_URL, normalized);
        // Registrations belong to the old server; force a fresh register
        // (same device keys, they are just public keys to the new server).
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith(KEY_REGISTERED_PREFIX)) {
                editor.remove(key);
            }
        }
        editor.apply();
        return normalized;
    }

    private static String normalizeServerUrl(String url) {
        if (url == null) {
            return null;
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return null;
        }
        try {
            URL parsed = new URL(trimmed);
            if (TextUtils.isEmpty(parsed.getHost())) {
                return null;
            }
        } catch (Exception e) {
            return null;
        }
        return trimmed;
    }

    public long getUid() {
        try {
            UserConfig config = UserConfig.getInstance(getCurrentAccount());
            return config.isClientActivated() ? config.getClientUserId() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    // ------------------------------------------------------------------
    // Four storage methods (same shapes as the old Bot Cloud transport)
    // ------------------------------------------------------------------

    public void setItem(String key, String value, Utilities.Callback2<String, String> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("key", key);
            body.put("value", value);
        } catch (Exception e) {
            deliver(callback, null, e.toString());
            return;
        }
        requestJson("POST", "/v1/storage/saveStorageValue", body, (res, error) ->
                deliver(callback, error == null ? res : null, error));
    }

    public void getItem(String key, Utilities.Callback2<String, String> callback) {
        getItems(new String[]{key}, (res, error) -> {
            if (error == null) {
                callback.run(res == null ? null : res.get(key), null);
            } else {
                callback.run(null, error);
            }
        });
    }

    public void getItems(String[] keys, Utilities.Callback2<HashMap<String, String>, String> callback) {
        JSONObject body = new JSONObject();
        try {
            JSONArray array = new JSONArray();
            for (String key : keys) {
                array.put(key);
            }
            body.put("keys", array);
        } catch (Exception e) {
            deliver(callback, null, e.toString());
            return;
        }
        requestJson("POST", "/v1/storage/getStorageValues", body, (res, error) -> {
            if (error != null) {
                deliver(callback, null, error);
                return;
            }
            HashMap<String, String> map = new HashMap<>();
            try {
                JSONObject object = new JSONObject(res == null ? "{}" : res);
                Iterator<String> iterator = object.keys();
                while (iterator.hasNext()) {
                    String key = iterator.next();
                    if (!object.isNull(key)) {
                        map.put(key, object.optString(key));
                    }
                }
            } catch (Exception e) {
                deliver(callback, null, e.toString());
                return;
            }
            deliver(callback, map, null);
        });
    }

    public void removeItem(String key, Utilities.Callback2<String, String> callback) {
        removeItems(new String[]{key}, callback);
    }

    public void removeItems(String[] keys, Utilities.Callback2<String, String> callback) {
        JSONObject body = new JSONObject();
        try {
            JSONArray array = new JSONArray();
            for (String key : keys) {
                array.put(key);
            }
            body.put("keys", array);
        } catch (Exception e) {
            deliver(callback, null, e.toString());
            return;
        }
        requestJson("POST", "/v1/storage/deleteStorageValues", body, (res, error) ->
                deliver(callback, error == null ? res : null, error));
    }

    public void getKeys(Utilities.Callback2<String[], String> callback) {
        requestJson("POST", "/v1/storage/getStorageKeys", new JSONObject(), (res, error) -> {
            if (error != null) {
                deliver(callback, null, error);
                return;
            }
            try {
                JSONArray array = new JSONArray(res == null ? "[]" : res);
                String[] keys = new String[array.length()];
                for (int i = 0; i < array.length(); i++) {
                    keys[i] = array.optString(i);
                }
                deliver(callback, keys, null);
            } catch (Exception e) {
                deliver(callback, null, e.toString());
            }
        });
    }

    // ------------------------------------------------------------------
    // Double backup (latest + previous) and public state
    // ------------------------------------------------------------------

    /** Backup generations for this account, newest first (at most two). */
    public void getStorageBackups(Utilities.Callback2<JSONArray, String> callback) {
        requestJson("GET", "/v1/storage/backups", null, (res, error) -> {
            if (error != null) {
                deliver(callback, null, error);
                return;
            }
            try {
                JSONObject object = new JSONObject(res == null ? "{}" : res);
                JSONArray backups = object.optJSONArray("backups");
                deliver(callback, backups == null ? new JSONArray() : backups, null);
            } catch (Exception e) {
                deliver(callback, null, e.toString());
            }
        });
    }

    /** Writes the chosen generation back into the live key area. */
    public void restoreStorageBackup(String backupId, Utilities.Callback2<String, String> callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("backup_id", backupId);
        } catch (Exception e) {
            deliver(callback, null, e.toString());
            return;
        }
        requestJson("POST", "/v1/storage/restore", body, (res, error) ->
                deliver(callback, error == null ? res : null, error));
    }

    /** Publishes this account's own display-only state. */
    public void putPublicState(JSONObject state, Utilities.Callback2<String, String> callback) {
        requestJson("PUT", "/v1/public-state", state, (res, error) ->
                deliver(callback, error == null ? res : null, error));
    }

    /** Reads another Huanghun user's display-only state (404 when none). */
    public void getPublicState(long targetUid, Utilities.Callback2<JSONObject, String> callback) {
        // Public display state must stay readable even when this viewer
        // account's device is not registered/approved yet; the request
        // carries our public key so the server can verify the signature
        // without a registration. Private backups are unaffected.
        requestJson("GET", "/v1/public-state/" + targetUid, null, true, (res, error) -> {
            if (error != null) {
                deliver(callback, null, error);
                return;
            }
            try {
                JSONObject object = new JSONObject(res == null ? "{}" : res);
                JSONObject state = object.optJSONObject("state");
                deliver(callback, state == null ? new JSONObject() : state, null);
            } catch (Exception e) {
                deliver(callback, null, e.toString());
            }
        });
    }

    /** Join requests from new devices of this account awaiting approval. */
    public void getPendingDevices(Utilities.Callback2<JSONArray, String> callback) {
        requestJson("GET", "/v1/devices/pending", null, (res, error) -> {
            if (error != null) {
                deliver(callback, null, error);
                return;
            }
            try {
                JSONObject object = new JSONObject(res == null ? "{}" : res);
                JSONArray pending = object.optJSONArray("pending");
                deliver(callback, pending == null ? new JSONArray() : pending, null);
            } catch (Exception e) {
                deliver(callback, null, e.toString());
            }
        });
    }

    /** Approves or rejects a new device's join request (this device signs). */
    public void decidePendingDevice(String deviceId, boolean approve,
                                    Utilities.Callback2<String, String> callback) {
        requestJson("POST", "/v1/devices/pending/" + deviceId + (approve ? "/approve" : "/reject"),
                new JSONObject(), (res, error) ->
                        deliver(callback, error == null ? res : null, error));
    }

    // ------------------------------------------------------------------
    // Signed request plumbing
    // ------------------------------------------------------------------

    private static <T> void deliver(Utilities.Callback2<T, String> callback, T result, String error) {
        if (callback == null) {
            return;
        }
        // Async cloud callbacks run after the startup try/catch has
        // returned; an exception here would crash the app on open
        // (first reachable-server sync in v16/v17). Isolate centrally.
        AndroidUtilities.runOnUIThread(() -> {
            try {
                callback.run(result, error);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private void requestJson(String method, String path, JSONObject body,
                             Utilities.Callback2<String, String> callback) {
        requestJson(method, path, body, false, callback);
    }

    private void requestJson(String method, String path, JSONObject body,
                             boolean includePublicKey,
                             Utilities.Callback2<String, String> callback) {
        long uid = getUid();
        if (uid <= 0) {
            deliver(callback, null, "NO_ACCOUNT");
            return;
        }
        byte[] bodyBytes = body == null ? new byte[0] : body.toString().getBytes(StandardCharsets.UTF_8);
        EXECUTOR.execute(() -> {
            String error = null;
            String result = null;
            try {
                result = requestJsonBlocking(uid, method, path, bodyBytes, true, includePublicKey);
            } catch (CloudException e) {
                error = e.getMessage();
            } catch (Throwable e) {
                FileLog.e(e);
                error = e.toString();
            }
            final String finalResult = result;
            final String finalError = error;
            AndroidUtilities.runOnUIThread(() -> {
                if (callback != null) {
                    try {
                        callback.run(finalResult, finalError);
                    } catch (Throwable e) {
                        FileLog.e(e);
                    }
                }
            });
        });
    }

    /**
     * One signed request. On an auth failure that a (re-)registration can
     * fix (first use on this server, server reset, revoked key) it
     * registers this device once and retries the original request once.
     */
    private String requestJsonBlocking(long uid, String method, String path, byte[] bodyBytes,
                                       boolean allowRegisterRetry,
                                       boolean includePublicKey) throws Exception {
        ensureDeviceKey(uid);
        try {
            return signedRequest(uid, method, path, bodyBytes, includePublicKey);
        } catch (CloudException e) {
            if (!allowRegisterRetry) {
                throw e;
            }
            if ("timestamp_out_of_range".equals(e.code)) {
                // Offset was refreshed from X-HH-Server-Time; retry once.
                return signedRequest(uid, method, path, bodyBytes, includePublicKey);
            }
            if (e.httpStatus == 401 && !"replay_detected".equals(e.code)) {
                // Also for public-state reads: servers before 1.2 require
                // a registered viewer device and reject the public-key
                // read, and the old code skipped registration exactly
                // there, so membership/gifts never synced to a viewer
                // that had not synced itself yet. Register this viewer
                // device (first-come for its own account) and retry.
                registerDevice(uid);
                return signedRequest(uid, method, path, bodyBytes, includePublicKey);
            }
            throw e;
        }
    }

    private String signedRequest(long uid, String method, String path, byte[] bodyBytes,
                                 boolean includePublicKey) throws Exception {
        String deviceId = deviceId(uid);
        long timestamp = System.currentTimeMillis() / 1000L + prefs().getLong(KEY_SERVER_TIME_OFFSET, 0L);
        String nonce = randomHex(16);
        String canonical = "HH-BACKUP-REQ-v1\n" + method + "\n" + path + "\n" + uid + "\n"
                + deviceId + "\n" + timestamp + "\n" + nonce + "\n"
                + sha256Hex(bodyBytes) + "\n\n";
        HttpURLConnection connection = open(method, path, bodyBytes.length > 0);
        connection.setRequestProperty("X-HH-Uid", Long.toString(uid));
        connection.setRequestProperty("X-HH-Device", deviceId);
        connection.setRequestProperty("X-HH-Timestamp", Long.toString(timestamp));
        connection.setRequestProperty("X-HH-Nonce", nonce);
        connection.setRequestProperty("X-HH-Signature", sign(uid, canonical));
        if (includePublicKey) {
            connection.setRequestProperty("X-HH-Public-Key",
                    Base64.encodeToString(publicKeySpki(uid), Base64.NO_WRAP));
        }
        return execute(connection, bodyBytes);
    }

    private void registerDevice(long uid) throws Exception {
        // Identity is the Telegram UID alone: one device key per UID,
        // one registration attempt per UID per minute. Every 401 used
        // to re-register (auto retry, manual taps, public-state reads
        // for many accounts), exhausting the server register limit
        // into 429 rate_limited and blocking device approval.
        long now = System.currentTimeMillis();
        long lastAttempt = prefs().getLong(KEY_REGISTER_ATTEMPT_PREFIX + uid, 0L);
        if (now - lastAttempt < REGISTER_COOLDOWN_MS) {
            throw new CloudException(409, "device_approval_pending",
                    "新设备加入申请已发送，请在已登录的设备上批准，批准后自动同步");
        }
        prefs().edit().putLong(KEY_REGISTER_ATTEMPT_PREFIX + uid, now).apply();
        try {
            registerDeviceOnce(uid, true);
        } catch (CloudException e) {
            if ("device_revoked".equals(e.code)) {
                // The old key can never register again; rotate to a fresh
                // Keystore key and register that instead.
                rotateDeviceKey(uid);
                registerDeviceOnce(uid, true);
            } else if ("already_registered".equals(e.code)) {
                prefs().edit().putBoolean(KEY_REGISTERED_PREFIX + uid, true).apply();
                return;
            } else if ("device_approval_pending".equals(e.code)) {
                // No enrollment codes: the server recorded a join request
                // signed by this device key. An already-registered device
                // of the same account approves it in-app; auto sync keeps
                // retrying and completes once approved. Knowing the uid
                // alone can never register or read anything.
                throw new CloudException(e.httpStatus, "device_approval_pending",
                        "新设备加入申请已发送，请在已登录的设备上批准，批准后自动同步");
            } else {
                throw e;
            }
        }
        prefs().edit().putBoolean(KEY_REGISTERED_PREFIX + uid, true).apply();
    }

    private void registerDeviceOnce(long uid, boolean allowTimeRetry) throws Exception {
        ensureDeviceKey(uid);
        byte[] spki = publicKeySpki(uid);
        long timestamp = System.currentTimeMillis() / 1000L + prefs().getLong(KEY_SERVER_TIME_OFFSET, 0L);
        String nonce = randomHex(16);
        String canonical = "HH-BACKUP-REGISTER-v1\n" + uid + "\n" + timestamp + "\n" + nonce + "\n"
                + sha256Hex(spki) + "\n"
                + sha256Hex(new byte[0]);
        JSONObject body = new JSONObject();
        body.put("uid", Long.toString(uid));
        body.put("public_key_spki_b64", Base64.encodeToString(spki, Base64.NO_WRAP));
        String label = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        body.put("label", label.length() > 64 ? label.substring(0, 64) : label);
        body.put("timestamp", timestamp);
        body.put("nonce", nonce);
        body.put("signature_b64", sign(uid, canonical));
        byte[] bodyBytes = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = open("POST", "/v1/register", true);
        try {
            execute(connection, bodyBytes);
        } catch (CloudException e) {
            if (allowTimeRetry && "timestamp_out_of_range".equals(e.code)) {
                registerDeviceOnce(uid, false);
                return;
            }
            throw e;
        }
    }

    private HttpURLConnection open(String method, String path, boolean hasBody) throws Exception {
        URL url = new URL(getServerUrl() + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        if (hasBody) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        }
        return connection;
    }

    private String execute(HttpURLConnection connection, byte[] bodyBytes) throws Exception {
        try {
            if (bodyBytes.length > 0) {
                connection.setFixedLengthStreamingMode(bodyBytes.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(bodyBytes);
                }
            }
            int status = connection.getResponseCode();
            updateServerTimeOffset(connection.getHeaderField("X-HH-Server-Time"));
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String text = stream == null ? "" : readFully(stream);
            if (status >= 200 && status < 300) {
                return text;
            }
            String code = "http_" + status;
            String message = text;
            try {
                JSONObject error = new JSONObject(text).optJSONObject("error");
                if (error != null) {
                    code = error.optString("code", code);
                    message = error.optString("message", message);
                }
            } catch (Exception ignored) {
            }
            throw new CloudException(status, code, code + ": " + message);
        } finally {
            connection.disconnect();
        }
    }

    private static String readFully(InputStream stream) throws Exception {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void updateServerTimeOffset(String serverTime) {
        if (TextUtils.isEmpty(serverTime)) {
            return;
        }
        try {
            long offset = Long.parseLong(serverTime.trim()) - System.currentTimeMillis() / 1000L;
            if (Math.abs(offset) < 7L * 24 * 3600
                    && offset != prefs().getLong(KEY_SERVER_TIME_OFFSET, 0L)) {
                prefs().edit().putLong(KEY_SERVER_TIME_OFFSET, offset).apply();
            }
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Device key (Android Keystore, one key pair per Telegram account)
    // ------------------------------------------------------------------

    private static String keyAlias(long uid) {
        int version = prefs().getInt(KEY_KEY_VERSION_PREFIX + uid, 1);
        return "huanghun_cloud_" + uid + "_v" + version;
    }

    private static void rotateDeviceKey(long uid) {
        int version = prefs().getInt(KEY_KEY_VERSION_PREFIX + uid, 1);
        prefs().edit()
                .putInt(KEY_KEY_VERSION_PREFIX + uid, version + 1)
                .remove(KEY_REGISTERED_PREFIX + uid)
                .apply();
    }

    private static void ensureDeviceKey(long uid) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(keyAlias(uid))) {
            return;
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
        generator.initialize(new KeyGenParameterSpec.Builder(
                keyAlias(uid), KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build());
        generator.generateKeyPair();
        prefs().edit().remove(KEY_REGISTERED_PREFIX + uid).apply();
    }

    private static byte[] publicKeySpki(long uid) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        return keyStore.getCertificate(keyAlias(uid)).getPublicKey().getEncoded();
    }

    private static String deviceId(long uid) throws Exception {
        return sha256Hex(publicKeySpki(uid)).substring(0, 32);
    }

    private static String sign(long uid, String canonical) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        PrivateKey privateKey = (PrivateKey) keyStore.getKey(keyAlias(uid), null);
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(privateKey);
        signature.update(canonical.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(signature.sign(), Base64.NO_WRAP);
    }

    private static String randomHex(int bytes) {
        byte[] random = new byte[bytes];
        RANDOM.nextBytes(random);
        StringBuilder builder = new StringBuilder(bytes * 2);
        for (byte b : random) {
            builder.append(Character.forDigit((b >> 4) & 0xF, 16));
            builder.append(Character.forDigit(b & 0xF, 16));
        }
        return builder.toString();
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder builder = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            builder.append(Character.forDigit((b >> 4) & 0xF, 16));
            builder.append(Character.forDigit(b & 0xF, 16));
        }
        return builder.toString();
    }

    private static final class CloudException extends Exception {
        final int httpStatus;
        final String code;

        CloudException(int httpStatus, String code, String message) {
            super(message);
            this.httpStatus = httpStatus;
            this.code = code;
        }
    }
}
