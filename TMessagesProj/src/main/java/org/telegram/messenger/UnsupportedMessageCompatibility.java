package org.telegram.messenger;

import java.util.HashSet;
import java.util.Set;

/** Local cache metadata only: never a Telegram constructor or protocol layer. */
public final class UnsupportedMessageCompatibility {
    // Bump only when an actual receive/parse compatibility fix requires a same-layer retry.
    private static final int REVISION = 1;
    private static final int MAGIC = 0x4848524d; // HHRM
    private static final int MAX_LAYER = 65535;
    private static final int MAX_ATTEMPTS = 256;
    private final Set<String> attempted = new HashSet<>();

    public static byte[] cacheMarker(int layer) {
        byte[] bytes = new byte[12];
        writeInt(bytes, 0, MAGIC);
        writeInt(bytes, 4, layer);
        writeInt(bytes, 8, REVISION);
        return bytes;
    }

    public static boolean needsReload(byte[] bytes, int currentLayer) {
        if (currentLayer <= 0 || currentLayer > MAX_LAYER) return false;
        if (bytes == null || bytes.length == 0) return true;
        if (bytes.length == 12 && readInt(bytes, 0) == MAGIC) {
            int layer = readInt(bytes, 4);
            int revision = readInt(bytes, 8);
            return layer > 0 && layer <= MAX_LAYER && (layer < currentLayer
                    || layer == currentLayer && revision >= 0 && revision < REVISION);
        }
        final int layer;
        if (bytes.length == 1) {
            layer = bytes[0] & 0xff;
        } else if (bytes.length == 4) {
            // Historical storage uses Utilities.intToBytes (big endian), whereas
            // Utilities.bytesToInt reads little endian. Accept both old formats.
            int big = readInt(bytes, 0);
            int little = (bytes[0] & 0xff) | (bytes[1] & 0xff) << 8
                    | (bytes[2] & 0xff) << 16 | (bytes[3] & 0xff) << 24;
            layer = big > 0 && big <= MAX_LAYER ? big : little;
        } else {
            // Opaque old unsupported payloads are not evidence of a stale layer.
            return false;
        }
        // Legacy markers have no receive-compatibility revision. Migrate once,
        // including same-layer caches produced by an incomplete schema upgrade.
        return layer > 0 && layer <= currentLayer;
    }

    /** One automatic attempt per message/mode, with a hard per-account session cap. */
    public synchronized boolean tryAcquire(long dialogId, int messageId, int mode, byte[] bytes, int layer) {
        if (messageId <= 0 || attempted.size() >= MAX_ATTEMPTS || !needsReload(bytes, layer)) return false;
        return attempted.add(dialogId + ":" + mode + ":" + messageId);
    }

    public synchronized void clear() {
        attempted.clear();
    }

    private static int readInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xff) << 24 | (bytes[offset + 1] & 0xff) << 16
                | (bytes[offset + 2] & 0xff) << 8 | bytes[offset + 3] & 0xff;
    }

    private static void writeInt(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >>> 24);
        bytes[offset + 1] = (byte) (value >>> 16);
        bytes[offset + 2] = (byte) (value >>> 8);
        bytes[offset + 3] = (byte) value;
    }
}
