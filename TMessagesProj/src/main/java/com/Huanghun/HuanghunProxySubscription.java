package com.Huanghun;

import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.ProxyRotationController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 机场订阅导入。
 *
 * <p>用户填一个订阅地址，客户端自己把里面的节点抓下来，写进 Telegram 原生的代理列表，
 * 再交给 {@link ConnectionsManager} 使用。整个链路走 Telegram 自己的 MTProto / SOCKS5
 * 代理实现，不需要 VpnService，也不会出现系统 VPN 图标。</p>
 *
 * <p>订阅内容支持常见的几种写法：</p>
 * <ul>
 *   <li>{@code tg://proxy?server=...&port=...&secret=...}</li>
 *   <li>{@code https://t.me/proxy?server=...&port=...&secret=...}</li>
 *   <li>{@code tg://socks?server=...&port=...&user=...&pass=...}</li>
 *   <li>{@code socks5://user:pass@host:port}</li>
 *   <li>{@code mtproto://host:port?secret=...}</li>
 *   <li>{@code host:port} / {@code host:port:secret}</li>
 * </ul>
 *
 * <p>很多机场把订阅内容做成一整段 Base64，这里也会自动解码后再解析。</p>
 */
public final class HuanghunProxySubscription {

    public interface Callback {
        void onResult(boolean success, int count, String message);
    }

    private static final String PREF_URL = "huanghun_proxy_subscription_url";
    private static final String PREF_LAST_SYNC = "huanghun_proxy_subscription_last_sync";
    private static final String PREF_NODE_COUNT = "huanghun_proxy_subscription_node_count";

    private static final long SYNC_INTERVAL_MS = 30L * 60L * 1000L;
    private static final int TIMEOUT_MS = 15_000;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final String[] MARKERS = new String[]{
            "tg://proxy?", "tg:proxy?", "tg://socks?", "tg:socks?",
            "https://t.me/proxy?", "http://t.me/proxy?",
            "https://telegram.me/proxy?", "http://telegram.me/proxy?",
            "https://telegram.dog/proxy?", "http://telegram.dog/proxy?",
            "https://t.me/socks?", "http://t.me/socks?",
            "https://telegram.me/socks?", "http://telegram.me/socks?",
            "t.me/proxy?", "t.me/socks?",
            "telegram.me/proxy?", "telegram.me/socks?",
            "socks5://", "socks://", "mtproto://"
    };

    private static volatile boolean syncing;
    private static boolean initDone;

    private HuanghunProxySubscription() {
    }

    // ------------------------------------------------------------------
    // 订阅地址
    // ------------------------------------------------------------------

    public static String getUrl() {
        String url = preferences().getString(PREF_URL, "");
        return url == null ? "" : url.trim();
    }

    public static boolean hasSubscription() {
        return !TextUtils.isEmpty(getUrl());
    }

    public static boolean isSyncing() {
        return syncing;
    }

    public static long getLastSyncTime() {
        return preferences().getLong(PREF_LAST_SYNC, 0L);
    }

    public static int getNodeCount() {
        return preferences().getInt(PREF_NODE_COUNT, 0);
    }

    /**
     * 保存订阅地址。只接受 http / https，避免被 {@code file://} 之类的地址读到本地文件。
     *
     * @return 地址格式是否可接受（空字符串表示清除订阅，也算成功）
     */
    public static boolean setUrl(String url) {
        String value = url == null ? "" : url.trim();
        if (!TextUtils.isEmpty(value)) {
            try {
                Uri uri = Uri.parse(value);
                String scheme = uri.getScheme();
                if (scheme == null) {
                    return false;
                }
                scheme = scheme.toLowerCase(Locale.US);
                if (!scheme.equals("http") && !scheme.equals("https")) {
                    return false;
                }
                if (TextUtils.isEmpty(uri.getHost())) {
                    return false;
                }
            } catch (Throwable error) {
                FileLog.e(error);
                return false;
            }
        }
        preferences().edit()
                .putString(PREF_URL, value)
                .putLong(PREF_LAST_SYNC, 0L)
                .apply();
        return true;
    }

    /** 应用启动时调用：距离上次同步超过半小时就在后台拉一次。 */
    public static void init() {
        if (initDone) {
            return;
        }
        initDone = true;
        if (!hasSubscription()) {
            return;
        }
        long lastSync = getLastSyncTime();
        if (System.currentTimeMillis() - lastSync < SYNC_INTERVAL_MS) {
            return;
        }
        syncNow(false, null);
    }

    // ------------------------------------------------------------------
    // 同步
    // ------------------------------------------------------------------

    public static void syncNow(boolean activate, Callback callback) {
        final String url = getUrl();
        if (TextUtils.isEmpty(url)) {
            deliver(callback, false, 0, "请先填写订阅地址");
            return;
        }
        synchronized (HuanghunProxySubscription.class) {
            if (syncing) {
                deliver(callback, false, 0, "正在同步，请稍候");
                return;
            }
            syncing = true;
        }
        Utilities.globalQueue.postRunnable(() -> {
            ArrayList<SharedConfig.ProxyInfo> parsed = null;
            String error = null;
            try {
                parsed = fetchAndParse(url);
            } catch (Throwable throwable) {
                FileLog.e(throwable);
                error = describeError(throwable);
            }
            final ArrayList<SharedConfig.ProxyInfo> result = parsed;
            final String failure = error;
            AndroidUtilities.runOnUIThread(() -> {
                synchronized (HuanghunProxySubscription.class) {
                    syncing = false;
                }
                if (result == null || result.isEmpty()) {
                    deliver(callback, false, 0, failure != null ? failure : "订阅里没有可识别的代理节点");
                    return;
                }
                try {
                    applyParsed(result, activate);
                    deliver(callback, true, result.size(), null);
                } catch (Throwable throwable) {
                    FileLog.e(throwable);
                    deliver(callback, false, 0, "导入节点失败：" + describeError(throwable));
                }
            });
        });
    }

    /** 清除订阅地址，并删除由订阅导入、且当前没有在用的节点。 */
    public static void clear() {
        setUrl("");
        Set<String> keys = BuiltInProxyClient.getSubscriptionFingerprints();
        SharedConfig.loadProxyList();
        for (SharedConfig.ProxyInfo proxy : new ArrayList<>(SharedConfig.proxyList)) {
            if (keys.contains(BuiltInProxyClient.fingerprint(proxy)) && proxy != SharedConfig.currentProxy) {
                SharedConfig.deleteProxy(proxy);
            }
        }
        BuiltInProxyClient.setSubscriptionProxies(new ArrayList<>());
        preferences().edit().remove(PREF_NODE_COUNT).apply();
    }

    private static void applyParsed(ArrayList<SharedConfig.ProxyInfo> parsed, boolean activate) {
        SharedConfig.loadProxyList();
        Set<String> previousKeys = BuiltInProxyClient.getSubscriptionFingerprints();

        ArrayList<SharedConfig.ProxyInfo> stored = new ArrayList<>();
        Set<String> newKeys = new HashSet<>();
        for (SharedConfig.ProxyInfo candidate : parsed) {
            SharedConfig.ProxyInfo saved = SharedConfig.addProxy(candidate);
            if (newKeys.add(BuiltInProxyClient.fingerprint(saved))) {
                stored.add(saved);
            }
        }
        // 订阅里已经下线的节点要清掉，否则列表会越攒越多；当前正在用的那条保留。
        for (SharedConfig.ProxyInfo proxy : new ArrayList<>(SharedConfig.proxyList)) {
            String fingerprint = BuiltInProxyClient.fingerprint(proxy);
            if (previousKeys.contains(fingerprint) && !newKeys.contains(fingerprint)
                    && proxy != SharedConfig.currentProxy) {
                SharedConfig.deleteProxy(proxy);
            }
        }
        SharedConfig.saveProxyList();
        BuiltInProxyClient.setSubscriptionProxies(stored);

        SharedPreferences preferences = preferences();
        boolean proxyEnabled = preferences.getBoolean("proxy_enabled", false);
        boolean currentIsSubscription = SharedConfig.currentProxy != null
                && previousKeys.contains(BuiltInProxyClient.fingerprint(SharedConfig.currentProxy));
        if (activate || (proxyEnabled && currentIsSubscription)) {
            applyProxy(stored.get(0));
        }

        preferences.edit()
                .putInt(PREF_NODE_COUNT, stored.size())
                .putLong(PREF_LAST_SYNC, System.currentTimeMillis())
                .apply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }

    private static void applyProxy(SharedConfig.ProxyInfo proxy) {
        SharedConfig.currentProxy = proxy;
        SharedPreferences.Editor editor = preferences().edit();
        editor.putString("proxy_ip", proxy.address);
        editor.putString("proxy_user", proxy.username);
        editor.putString("proxy_pass", proxy.password);
        editor.putInt("proxy_port", proxy.port);
        editor.putString("proxy_secret", proxy.secret);
        editor.putBoolean("proxy_enabled", true);
        if (!TextUtils.isEmpty(proxy.secret)) {
            editor.putBoolean("proxy_enabled_calls", false);
        }
        editor.apply();

        ConnectionsManager.setProxySettings(true, proxy.address, proxy.port,
                proxy.username, proxy.password, proxy.secret);

        // 多节点时打开自动切换，节点挂掉后由 ProxyRotationController 选延迟最低的。
        if (SharedConfig.proxyList.size() > 1 && !SharedConfig.proxyRotationEnabled) {
            SharedConfig.proxyRotationEnabled = true;
            SharedConfig.saveConfig();
            ProxyRotationController.onRotationSettingsChanged();
        }
    }

    // ------------------------------------------------------------------
    // 网络
    // ------------------------------------------------------------------

    private static ArrayList<SharedConfig.ProxyInfo> fetchAndParse(String url) throws Exception {
        HttpURLConnection connection = null;
        InputStream input = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "HuanghunProxySubscription/1.0");
            connection.setRequestProperty("Accept", "*/*");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("订阅地址返回 HTTP " + code);
            }
            input = connection.getInputStream();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (output.size() + read > MAX_BYTES) {
                    throw new IllegalStateException("订阅内容超过 2 MB，已中止");
                }
                output.write(buffer, 0, read);
            }
            return parseSubscription(output.toString("UTF-8"));
        } finally {
            try {
                if (input != null) input.close();
            } catch (Exception ignore) {
            }
            if (connection != null) connection.disconnect();
        }
    }

    private static String describeError(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        if (error instanceof java.net.SocketTimeoutException) {
            return "连接订阅地址超时";
        }
        if (error instanceof java.net.UnknownHostException) {
            return "无法解析订阅地址的域名";
        }
        if (TextUtils.isEmpty(message)) {
            return "无法连接订阅地址";
        }
        return message;
    }

    // ------------------------------------------------------------------
    // 解析
    // ------------------------------------------------------------------

    static ArrayList<SharedConfig.ProxyInfo> parseSubscription(String raw) {
        ArrayList<SharedConfig.ProxyInfo> result = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) {
            return result;
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n');
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        parseLines(text, result);
        if (result.isEmpty()) {
            String compact = text.replaceAll("\\s+", "");
            if (compact.length() >= 8 && compact.matches("[A-Za-z0-9+/=_-]+")) {
                byte[] decoded = null;
                try {
                    decoded = Base64.decode(compact, Base64.DEFAULT);
                } catch (Throwable ignore) {
                    try {
                        decoded = Base64.decode(compact, Base64.URL_SAFE);
                    } catch (Throwable ignored) {
                    }
                }
                if (decoded != null) {
                    String decodedText = new String(decoded, StandardCharsets.UTF_8);
                    parseLines(decodedText.replace("\r\n", "\n").replace('\r', '\n'), result);
                }
            }
        }
        return result;
    }

    private static void parseLines(String text, ArrayList<SharedConfig.ProxyInfo> out) {
        Set<String> seen = new HashSet<>();
        for (SharedConfig.ProxyInfo existing : out) {
            seen.add(BuiltInProxyClient.fingerprint(existing));
        }
        String[] lines = text.split("\n");
        for (String line : lines) {
            SharedConfig.ProxyInfo info = parseLine(line);
            if (info != null && seen.add(BuiltInProxyClient.fingerprint(info))) {
                out.add(info);
            }
        }
    }

    private static SharedConfig.ProxyInfo parseLine(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        String line = rawLine.trim();
        if (line.length() < 5 || line.startsWith("#") || line.startsWith("//")) {
            return null;
        }
        String lower = line.toLowerCase(Locale.US);
        int markerIndex = -1;
        for (String marker : MARKERS) {
            int found = lower.indexOf(marker);
            if (found >= 0 && (markerIndex < 0 || found < markerIndex)) {
                markerIndex = found;
            }
        }
        if (markerIndex < 0) {
            return parsePlainHostPort(line);
        }
        String candidate = line.substring(markerIndex).trim();
        int whitespace = firstWhitespace(candidate);
        if (whitespace > 0) {
            candidate = candidate.substring(0, whitespace);
        }
        return parseUri(candidate);
    }

    private static SharedConfig.ProxyInfo parseUri(String candidate) {
        String lower = candidate.toLowerCase(Locale.US);
        try {
            if (lower.startsWith("tg:")) {
                String normalized = candidate;
                if (lower.startsWith("tg:proxy?")) {
                    normalized = "tg://proxy?" + candidate.substring("tg:proxy?".length());
                } else if (lower.startsWith("tg:socks?")) {
                    normalized = "tg://socks?" + candidate.substring("tg:socks?".length());
                }
                Uri uri = Uri.parse(normalized);
                return buildProxyInfo(
                        uri.getQueryParameter("server"),
                        uri.getQueryParameter("port"),
                        uri.getQueryParameter("user"),
                        uri.getQueryParameter("pass"),
                        uri.getQueryParameter("secret"));
            }
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                Uri uri = Uri.parse(candidate);
                String host = uri.getHost();
                String path = uri.getPath();
                if (host != null && path != null) {
                    host = host.toLowerCase(Locale.US);
                    if ((host.equals("t.me") || host.equals("telegram.me") || host.equals("telegram.dog"))
                            && (path.startsWith("/proxy") || path.startsWith("/socks"))) {
                        return buildProxyInfo(
                                uri.getQueryParameter("server"),
                                uri.getQueryParameter("port"),
                                uri.getQueryParameter("user"),
                                uri.getQueryParameter("pass"),
                                uri.getQueryParameter("secret"));
                    }
                }
                return null;
            }
            if (lower.startsWith("socks5://") || lower.startsWith("socks://")) {
                Uri uri = Uri.parse(candidate);
                String address = uri.getHost();
                int port = uri.getPort();
                String user = null;
                String password = null;
                String userInfo = uri.getUserInfo();
                if (!TextUtils.isEmpty(userInfo)) {
                    int separator = userInfo.indexOf(':');
                    if (separator >= 0) {
                        user = decodeValue(userInfo.substring(0, separator));
                        password = decodeValue(userInfo.substring(separator + 1));
                    } else {
                        user = decodeValue(userInfo);
                    }
                }
                return buildProxyInfo(address, port > 0 ? String.valueOf(port) : null, user, password, null);
            }
            if (lower.startsWith("mtproto://")) {
                Uri uri = Uri.parse(candidate);
                String address = uri.getHost();
                int port = uri.getPort();
                String secret = uri.getQueryParameter("secret");
                return buildProxyInfo(address, port > 0 ? String.valueOf(port) : null, null, null, secret);
            }
        } catch (Throwable error) {
            FileLog.e(error);
        }
        return parseParams(candidate);
    }

    /** 兜底：处理 {@code server=...&port=...&secret=...} 这种裸参数。 */
    private static SharedConfig.ProxyInfo parseParams(String text) {
        int index = text.toLowerCase(Locale.US).indexOf("server=");
        if (index < 0) {
            return null;
        }
        String body = text.substring(index);
        String[] params = body.split("[&\\n\\r\\s]+");
        String address = null;
        String port = null;
        String user = null;
        String password = null;
        String secret = null;
        for (String param : params) {
            int separator = param.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String key = param.substring(0, separator).trim().toLowerCase(Locale.US);
            String value = decodeValue(param.substring(separator + 1).trim());
            if (TextUtils.isEmpty(value)) {
                continue;
            }
            switch (key) {
                case "server":
                    address = value;
                    break;
                case "port":
                    port = value;
                    break;
                case "user":
                    user = value;
                    break;
                case "pass":
                case "password":
                    password = value;
                    break;
                case "secret":
                    secret = value;
                    break;
                default:
                    break;
            }
        }
        return buildProxyInfo(address, port, user, password, secret);
    }

    /** 兼容 {@code host:port} / {@code host:port:secret} 的纯文本节点列表。 */
    private static SharedConfig.ProxyInfo parsePlainHostPort(String line) {
        String[] parts = line.split(":");
        if (parts.length != 2 && parts.length != 3) {
            return null;
        }
        String host = parts[0].trim();
        String port = parts[1].trim();
        if (!host.matches("[A-Za-z0-9.-]+") || !port.matches("\\d{1,5}")) {
            return null;
        }
        String secret = parts.length == 3 ? parts[2].trim() : null;
        if (secret != null && !secret.matches("[0-9a-fA-F]{16,}")) {
            return null;
        }
        return buildProxyInfo(host, port, null, null, secret);
    }

    private static SharedConfig.ProxyInfo buildProxyInfo(String address, String port, String user, String password, String secret) {
        if (TextUtils.isEmpty(address) || TextUtils.isEmpty(port)) {
            return null;
        }
        address = address.trim();
        int parsedPort;
        try {
            parsedPort = Integer.parseInt(port.trim());
        } catch (Throwable ignore) {
            return null;
        }
        if (address.length() > 253 || parsedPort < 1 || parsedPort > 65535) {
            return null;
        }
        if (address.matches(".*[\\s\\x00-\\x1f<>\"'].*")) {
            return null;
        }
        return new SharedConfig.ProxyInfo(address, parsedPort,
                emptyIfNull(user), emptyIfNull(password), emptyIfNull(secret));
    }

    private static String decodeValue(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (Throwable ignore) {
            return value;
        }
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    private static int firstWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static void deliver(Callback callback, boolean success, int count, String message) {
        if (callback == null) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> callback.onResult(success, count, message));
    }

    private static SharedPreferences preferences() {
        return MessagesController.getGlobalMainSettings();
    }
}
