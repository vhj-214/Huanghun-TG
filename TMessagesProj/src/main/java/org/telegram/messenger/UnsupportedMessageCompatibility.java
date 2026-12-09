package org.telegram.messenger;

/** Layer markers in local unsupported-media caches, not Telegram wire metadata. */
public final class UnsupportedMessageCompatibility {
    private UnsupportedMessageCompatibility() {
    }

    public static byte[] cacheMarker(int layer) {
        // Keep the historical storage format (big endian), without changing Utilities.
        return new byte[] {(byte) (layer >>> 24), (byte) (layer >>> 16),
                (byte) (layer >>> 8), (byte) layer};
    }

    public static boolean needsReload(byte[] bytes, int currentLayer) {
        if (currentLayer <= 0) {
            return false;
        }
        if (bytes == null || bytes.length == 0) {
            return true;
        }
        final int layer;
        if (bytes.length == 1) {
            layer = bytes[0] & 0xff;
        } else if (bytes.length == 4) {
            int big = (bytes[0] & 0xff) << 24 | (bytes[1] & 0xff) << 16
                    | (bytes[2] & 0xff) << 8 | bytes[3] & 0xff;
            int little = (bytes[3] & 0xff) << 24 | (bytes[2] & 0xff) << 16
                    | (bytes[1] & 0xff) << 8 | bytes[0] & 0xff;
            // Historical layer markers fit in 16 bits. Do not interpret arbitrary
            // unsupported payloads as layers merely because they have four bytes.
            if (big > 0 && big <= 0xffff) {
                layer = big;
            } else if (little > 0 && little <= 0xffff) {
                layer = little;
            } else {
                return false;
            }
        } else {
            return false;
        }
        // Current/future caches must remain terminal, even after a failed reload.
        return layer > 0 && layer < currentLayer;
    }
}
