package org.telegram.messenger;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Central, deliberately conservative parameters for multi-channel file
 * transfers. Tune transfer behaviour here only; the operation classes must
 * not grow their own magic numbers.
 *
 * <p>Baseline is the official client: 128 KiB download chunks with 4
 * in-flight requests (512 KiB / 8 with the server-side
 * {@code getfile_experimental_params}), a 2 MiB non-Premium / 16 MiB Premium
 * native download byte budget per datacenter, 128 KiB upload parts inside a
 * 2 MiB window, 2 large + 5 small downloads per datacenter queue
 * (server-configurable) and one large + one small upload at a time. The
 * native layer already spreads requests over 4 download and 4 upload TCP
 * connections per datacenter (DOWNLOAD/UPLOAD_CONNECTIONS_COUNT) and caps
 * in-flight requests at 64 download / 30 upload; nothing here raises those
 * native ceilings.
 *
 * <p>The boost tier applies to real Premium, to local Premium
 * ({@link UserConfig#isPremiumOrLocal()}), or to the explicit
 * enhanced-file-loader / upload-boost switches. It only changes client-side
 * scheduling: chunk sizes stay within what the official experimental mode
 * already sends, windows widen adaptively only while measured throughput
 * improves, and every error shrinks the window again. Server limits are
 * untouched: FLOOD_WAIT / FLOOD_PREMIUM_WAIT handling stays in the native
 * layer, the 4 GiB Premium upload size still requires real Premium (the
 * server rejects oversized parts from free accounts), and queue sizes are
 * derived from the server-provided values instead of replacing them.
 */
public final class TransferTuning {

    private TransferTuning() {
    }

    // ---- shared adaptive-window probing --------------------------------
    /** Measurement period once the first samples are in. */
    public static final int TUNE_WINDOW_MS = 1500;
    /** Requests added/removed per probe step. */
    public static final int TUNE_STEP = 2;
    /** Heap below this keeps the smaller windows and single uploads. */
    public static final long LOW_MEMORY_HEAP_BYTES = 192L * 1024 * 1024;

    // ---- download -------------------------------------------------------
    public static final int DOWNLOAD_CHUNK_SMALL = 32 * 1024;
    public static final int DOWNLOAD_CHUNK_BIG = 128 * 1024;
    /** Same chunk size the official experimental mode uses; not larger. */
    public static final int DOWNLOAD_CHUNK_BIG_BOOST = 512 * 1024;
    public static final int DOWNLOAD_CHUNK_ANIMATION = 128 * 1024;
    public static final int DOWNLOAD_BASE_REQUESTS = 4;
    public static final int DOWNLOAD_BASE_REQUESTS_BOOST = 8;
    public static final int DOWNLOAD_ANIMATION_REQUESTS = 4;
    /**
     * Hard per-file ceiling: 16 x 512 KiB = 8 MiB in flight, spread over the
     * 4 native download connections (4 requests each). Reached only through
     * adaptive probing, never as the starting window.
     */
    public static final int DOWNLOAD_MAX_REQUESTS_BOOST = 16;
    public static final int DOWNLOAD_MAX_REQUESTS_LOW_MEMORY = 12;
    /**
     * Shared budget for all adaptively tuned downloads, so several large
     * files split it instead of each taking the per-file ceiling. Half of
     * the native MAX_DOWNLOAD_REQUESTS (64), leaving room for small files,
     * streaming and cancels.
     */
    public static final int DOWNLOAD_DC_BUDGET = 32;
    public static final int DOWNLOAD_BIG_FILE_FROM = 10 * 1024 * 1024;
    public static final int DOWNLOAD_BIG_FILE_FROM_BOOST = 4 * 1024 * 1024;

    // ---- upload ---------------------------------------------------------
    // Chunk sizes are in KiB here, matching FileUploadOperation's sizing math.
    public static final int UPLOAD_MIN_CHUNK_KB = 128;
    /** Largest part size official clients use for big files. */
    public static final int UPLOAD_MIN_CHUNK_BOOST_KB = 512;
    public static final int UPLOAD_MIN_CHUNK_SLOW_KB = 32;
    public static final int UPLOAD_WINDOW_KB = 2 * 1024;
    public static final int UPLOAD_WINDOW_BOOST_KB = 4 * 1024;
    public static final int UPLOAD_WINDOW_SLOW_KB = 32;
    /** Adaptive ceiling: 10 x 512 KiB = 5 MiB in flight per file. */
    public static final int UPLOAD_MAX_REQUESTS_BOOST = 10;
    public static final int UPLOAD_MAX_WINDOW_BOOST_KB = 5 * 1024;
    public static final int UPLOAD_MAX_WINDOW_LOW_MEMORY_KB = 4 * 1024;
    public static final int UPLOAD_INITIAL_REQUESTS = 8;
    public static final int UPLOAD_INITIAL_REQUESTS_SLOW = 1;

    // ---- simultaneous operations ---------------------------------------
    /**
     * Boosted download queues add a little to the server-provided values
     * (official defaults: 2 large / 5 small per datacenter) but never exceed
     * these caps, and follow the server down if it lowers its values.
     */
    public static final int LARGE_QUEUE_BOOST_BONUS = 1;
    public static final int LARGE_QUEUE_MAX = 3;
    public static final int SMALL_QUEUE_BOOST_BONUS = 3;
    public static final int SMALL_QUEUE_MAX = 8;
    /** Official is 1 large + 1 small upload; boost allows 2 + 2. */
    public static final int UPLOADS_SIMULTANEOUS = 1;
    public static final int UPLOADS_SIMULTANEOUS_BOOST = 2;

    public static boolean isLowMemory() {
        final long maxHeap = Runtime.getRuntime().maxMemory();
        return maxHeap > 0 && maxHeap < LOW_MEMORY_HEAP_BYTES;
    }

    /** Real Premium, local Premium, or the explicit download switch. */
    public static boolean isDownloadBoosted(int currentAccount) {
        return NekoConfig.enhancedFileLoader.Bool()
                || UserConfig.getInstance(currentAccount).isPremiumOrLocal();
    }

    /** Real Premium, local Premium, or the explicit upload switch. */
    public static boolean isUploadBoosted(int currentAccount) {
        return NekoConfig.uploadBoost.Bool()
                || UserConfig.getInstance(currentAccount).isPremiumOrLocal();
    }

    public static int downloadMaxRequests() {
        return isLowMemory() ? DOWNLOAD_MAX_REQUESTS_LOW_MEMORY : DOWNLOAD_MAX_REQUESTS_BOOST;
    }

    public static int uploadMaxWindowKb() {
        return isLowMemory() ? UPLOAD_MAX_WINDOW_LOW_MEMORY_KB : UPLOAD_MAX_WINDOW_BOOST_KB;
    }

    /** Active-operation limit for one datacenter download queue. */
    public static int downloadQueueMax(int currentAccount, boolean large, int serverValue) {
        int max = Math.max(1, serverValue);
        if (!isDownloadBoosted(currentAccount)) {
            return max;
        }
        return large
                ? Math.min(LARGE_QUEUE_MAX, max + LARGE_QUEUE_BOOST_BONUS)
                : Math.min(SMALL_QUEUE_MAX, max + SMALL_QUEUE_BOOST_BONUS);
    }

    /** Simultaneous uploads of one kind (large or small). */
    public static int uploadsSimultaneous(int currentAccount) {
        return isUploadBoosted(currentAccount) && !isLowMemory()
                ? UPLOADS_SIMULTANEOUS_BOOST : UPLOADS_SIMULTANEOUS;
    }
}
