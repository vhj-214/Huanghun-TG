package tw.nekomimi.nekogram.helpers;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.TypefaceSpan;

import java.util.List;
import java.util.WeakHashMap;

import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.NaConfig;

public class TypefaceHelper {

    private static final String TEST_TEXT;
    private static final int CANVAS_SIZE = 40;
    private static final Paint PAINT = new Paint() {{
        setTextSize(20);
        setAntiAlias(false);
        setSubpixelText(false);
        setFakeBoldText(false);
    }};

    private static Boolean mediumWeightSupported = null;
    private static Boolean italicSupported = null;

    static {
        var lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
        if (List.of("zh", "ja", "ko").contains(lang)) {
            TEST_TEXT = "你好";
        } else if (List.of("ar", "fa").contains(lang)) {
            TEST_TEXT = "مرحبا";
        } else if ("iw".equals(lang)) {
            TEST_TEXT = "שלום";
        } else if ("th".equals(lang)) {
            TEST_TEXT = "สวัสดี";
        } else if ("hi".equals(lang)) {
            TEST_TEXT = "नमस्ते";
        } else if (List.of("ru", "uk", "ky", "be", "sr").contains(lang)) {
            TEST_TEXT = "Привет";
        } else {
            TEST_TEXT = "R";
        }
    }

    private static final String HUANGHUN_FONT_PREFIX = "fonts/huanghun/";
    private static final String[] HUANGHUN_FONT_ASSETS = new String[] {
            "",
            // User-provided cute font: keep it immediately after the Huanghun default option.
            HUANGHUN_FONT_PREFIX + "aiai_cute.ttf",
            HUANGHUN_FONT_PREFIX + "zcool_kuaile.ttf",
            HUANGHUN_FONT_PREFIX + "zcool_xiaowei.ttf",
            HUANGHUN_FONT_PREFIX + "mashan_zheng.ttf",
            HUANGHUN_FONT_PREFIX + "zhimang_xing.ttf",
            HUANGHUN_FONT_PREFIX + "long_cang.ttf",
            HUANGHUN_FONT_PREFIX + "huninn.ttf",
            HUANGHUN_FONT_PREFIX + "hanzi_pinyin_top.ttf",
            HUANGHUN_FONT_PREFIX + "zcool_qingke_huangyou.ttf",
            HUANGHUN_FONT_PREFIX + "smiley_sans.ttf",
            HUANGHUN_FONT_PREFIX + "lxgw_wenkai.ttf",
            HUANGHUN_FONT_PREFIX + "liu_jian_mao_cao.ttf",
            HUANGHUN_FONT_PREFIX + "maoken_assorted_sans_lite.ttf",
            HUANGHUN_FONT_PREFIX + "black_sugar_plum_candy.ttf",
            HUANGHUN_FONT_PREFIX + "lxgw_975_yuan.ttf",
            HUANGHUN_FONT_PREFIX + "maoken_yingbi_kaishu.ttf",
            HUANGHUN_FONT_PREFIX + "lxgw_marker_gothic.ttf",
            HUANGHUN_FONT_PREFIX + "zhuque_fangsong.ttf"
    };
    // Each font file can be tens of megabytes. Retain normal/bold/italic variants so list
    // layouts and message cells never repeatedly reopen an asset while the user scrolls.
    private static final Typeface[][] HUANGHUN_TYPEFACE_CACHE = new Typeface[HUANGHUN_FONT_ASSETS.length][4];

    /** True when the user picked a bundled Huanghun font (including the pinyin font). */
    public static boolean isHuanghunTypefaceSelected() {
        final int selectedTypeface = NekoConfig.huanghunCustomTypeface.Int();
        return selectedTypeface > 0 && selectedTypeface < HUANGHUN_FONT_ASSETS.length;
    }

    /**
     * Resolves a platform typeface (DEFAULT / DEFAULT_BOLD / MONOSPACE / SANS_SERIF)
     * to the selected Huanghun font, preserving bold/italic style. Missing glyphs
     * (digits, currency symbols, code punctuation) fall back through Android's font
     * fallback chain, so amounts and code stay readable in any selected font.
     */
    public static Typeface resolve(Typeface fallback) {
        if (fallback == null || !isHuanghunTypefaceSelected()) {
            return fallback;
        }
        Typeface selected = getHuanghunTypefaceByStyle(fallback.getStyle());
        return selected != null ? selected : fallback;
    }

    public static Typeface monospace() {
        return resolve(Typeface.MONOSPACE);
    }

    public static Typeface monospace(int style) {
        if (isHuanghunTypefaceSelected()) {
            Typeface selected = getHuanghunTypefaceByStyle(style);
            if (selected != null) {
                return selected;
            }
        }
        return Typeface.create(Typeface.MONOSPACE, style);
    }

    // Views already processed for a given font selection: value packs
    // (fontIndex << 32) | childCountAtProcessing. applyToViewTree runs on
    // every onResume (whole decor tree), every fragment createView and
    // every dialog/sheet show; without marks each call re-walked thousands
    // of views on the main thread. A subtree is skipped only when the font
    // selection and the group's child count are both unchanged, so newly
    // added children (count change) are still visited, and a font change
    // (index change) re-processes everything. Weak keys: marks die with
    // the views. UI-thread confined in practice; map access is guarded.
    private static final WeakHashMap<View, Long> PROCESSED_VIEWS = new WeakHashMap<>();

    /**
     * Safety net for views built without an explicit setTypeface (anonymous
     * subclasses, XML inflation, later additions): any TextView still on a
     * platform font is moved to the selected font, preserving its style.
     * Explicit choices (serif article font, emoji font, already-custom) stay.
     */
    public static void applyToViewTree(View root) {
        if (root == null) {
            return;
        }
        final int selectedTypeface = NekoConfig.huanghunCustomTypeface.Int();
        if (selectedTypeface <= 0 || selectedTypeface >= HUANGHUN_FONT_ASSETS.length) {
            return;
        }
        applyToViewTree(root, selectedTypeface, true);
    }

    private static void applyToViewTree(View view, int selectedTypeface, boolean isRoot) {
        final int childCount = view instanceof ViewGroup group ? group.getChildCount() : 0;
        final long mark = ((long) selectedTypeface << 32) | (childCount & 0xFFFFFFFFL);
        synchronized (PROCESSED_VIEWS) {
            Long previous = PROCESSED_VIEWS.get(view);
            if (previous != null && previous == mark) {
                return;
            }
            PROCESSED_VIEWS.put(view, mark);
        }
        if (view instanceof TextView textView) {
            Typeface current = textView.getTypeface();
            if (current == null || current == Typeface.DEFAULT || current == Typeface.DEFAULT_BOLD
                    || current == Typeface.SANS_SERIF || current == Typeface.MONOSPACE) {
                Typeface resolved = getHuanghunTypefaceByStyle(
                        current == null ? Typeface.NORMAL : current.getStyle());
                if (resolved != null && resolved != current) {
                    textView.setTypeface(resolved);
                }
            }
        }
        if (view instanceof ViewGroup group) {
            // Adapter-driven lists recycle/bind cells continuously; their
            // cells set typefaces explicitly (the v14 full-coverage pass),
            // and descending into them made every onResume walk the whole
            // visible message/dialog list. The root itself is exempt so a
            // caller passing a list directly still gets the traversal.
            if (!isRoot && (view instanceof RecyclerView || view instanceof AbsListView)) {
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                applyToViewTree(group.getChildAt(i), selectedTypeface, false);
            }
            // Children added during traversal (setTypeface does not add,
            // but layout listeners might) must not be marked as processed:
            // refresh the mark to the count we actually covered.
            if (group.getChildCount() != childCount) {
                synchronized (PROCESSED_VIEWS) {
                    PROCESSED_VIEWS.remove(view);
                }
            }
        }
    }

    public static Typeface createTypeface(String assetPath) {
        // Every bundled text font follows the selection, including monospace,
        // tabular-number and currency-symbol fonts; Android font fallback covers
        // any glyph the selected font lacks.
        if (isHuanghunTypefaceSelected()) {
            Typeface selected = getHuanghunTypeface(assetPath);
            if (selected != null) {
                return selected;
            }
        }
        return switch (assetPath) {
            case AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM -> {
                // A selected Huanghun font already handled this above; only force
                // the weight fallback on the plain system-font path.
                if (NekoConfig.forceFontWeightFallback.Bool() && NekoConfig.huanghunCustomTypeface.Int() == 0) {
                    yield createTypeface(700, false);
                }
                yield isMediumWeightSupported() ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.create("sans-serif", Typeface.BOLD);
            }
            case AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC -> {
                if (NekoConfig.forceFontWeightFallback.Bool() && NekoConfig.huanghunCustomTypeface.Int() == 0) {
                    yield createTypeface(700, true);
                }
                yield isMediumWeightSupported() ? Typeface.create("sans-serif-medium", Typeface.ITALIC) : Typeface.create("sans-serif", Typeface.BOLD_ITALIC);
            }
            case AndroidUtilities.TYPEFACE_RCONDENSED_BOLD ->
                    Typeface.create("sans-serif-condensed", Typeface.BOLD);
            case AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD ->
                    createTypeface(800, false);
            case AndroidUtilities.TYPEFACE_RITALIC ->
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? Typeface.create(Typeface.SANS_SERIF, 400, true) : Typeface.create("sans-serif", Typeface.ITALIC);
            case AndroidUtilities.TYPEFACE_ROBOTO_MONO ->
                    Typeface.MONOSPACE;
            case "fonts/rregular.ttf" ->
                    Typeface.create("sans-serif", Typeface.NORMAL);
            default -> createTypefaceFromAsset(assetPath);
        };
    }

    /**
     * Keeps Telegram's regular/bold/italic call sites on the selected Huanghun family.
     * The bundled display fonts provide a single weight, so style is applied by Android.
     */
    @Nullable
    public static Typeface getHuanghunTypeface(String requestedAssetPath) {
        final int selectedTypeface = NekoConfig.huanghunCustomTypeface.Int();
        if (selectedTypeface <= 0 || selectedTypeface >= HUANGHUN_FONT_ASSETS.length) {
            return null;
        }
        int style = Typeface.NORMAL;
        if (requestedAssetPath.contains("italic")) {
            style = requestedAssetPath.contains("medium") || requestedAssetPath.contains("bold") ? Typeface.BOLD_ITALIC : Typeface.ITALIC;
        } else if (requestedAssetPath.contains("medium") || requestedAssetPath.contains("bold") || requestedAssetPath.contains("rextrabold")) {
            style = Typeface.BOLD;
        }
        return getHuanghunTypefaceByStyle(style);
    }

    // Last selected font's style row, published for lock-free reads:
    // resolve()/createTypeface() run per cell bind and per paint setup.
    private static volatile int cachedTypefaceIndex = -1;
    private static volatile Typeface[] cachedTypefaceStyles;

    @Nullable
    public static Typeface getHuanghunTypefaceByStyle(int style) {
        final int selectedTypeface = NekoConfig.huanghunCustomTypeface.Int();
        if (selectedTypeface <= 0 || selectedTypeface >= HUANGHUN_FONT_ASSETS.length) {
            return null;
        }
        if (style >= 0 && style < 4 && selectedTypeface == cachedTypefaceIndex) {
            Typeface[] styles = cachedTypefaceStyles;
            if (styles != null && styles[style] != null) {
                return styles[style];
            }
        }
        try {
            synchronized (HUANGHUN_TYPEFACE_CACHE) {
                Typeface cached = HUANGHUN_TYPEFACE_CACHE[selectedTypeface][style];
                if (cached != null) {
                    cachedTypefaceStyles = HUANGHUN_TYPEFACE_CACHE[selectedTypeface];
                    cachedTypefaceIndex = selectedTypeface;
                    return cached;
                }
                Typeface baseTypeface = HUANGHUN_TYPEFACE_CACHE[selectedTypeface][Typeface.NORMAL];
                if (baseTypeface == null) {
                    baseTypeface = createTypefaceFromAsset(HUANGHUN_FONT_ASSETS[selectedTypeface]);
                    HUANGHUN_TYPEFACE_CACHE[selectedTypeface][Typeface.NORMAL] = baseTypeface;
                }
                Typeface resolved = style == Typeface.NORMAL ? baseTypeface : Typeface.create(baseTypeface, style);
                HUANGHUN_TYPEFACE_CACHE[selectedTypeface][style] = resolved;
                cachedTypefaceStyles = HUANGHUN_TYPEFACE_CACHE[selectedTypeface];
                cachedTypefaceIndex = selectedTypeface;
                return resolved;
            }
        } catch (Throwable e) {
            FileLog.e("Could not load Huanghun font '" + HUANGHUN_FONT_ASSETS[selectedTypeface] + "'", e);
            return null;
        }
    }

    @Nullable
    public static Typeface getHuanghunTypeface(boolean bold) {
        return getHuanghunTypeface(bold ? AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM : "fonts/rregular.ttf");
    }

    /** Releases cached bundled typefaces before an explicit app restart or memory cleanup. */
    public static void clearHuanghunTypefaceCache() {
        cachedTypefaceIndex = -1;
        cachedTypefaceStyles = null;
        synchronized (PROCESSED_VIEWS) {
            PROCESSED_VIEWS.clear();
        }
        synchronized (HUANGHUN_TYPEFACE_CACHE) {
            for (int index = 0; index < HUANGHUN_TYPEFACE_CACHE.length; index++) {
                for (int style = 0; style < HUANGHUN_TYPEFACE_CACHE[index].length; style++) {
                    HUANGHUN_TYPEFACE_CACHE[index][style] = null;
                }
            }
        }
    }

    public static Typeface createTypefaceFromAsset(String assetPath) {
        Typeface.Builder builder = new Typeface.Builder(ApplicationLoader.applicationContext.getAssets(), assetPath);
        if (assetPath.contains("rextrabold")) {
            builder.setWeight(800);
        }
        if (assetPath.contains("medium") || assetPath.contains("rbold")) {
            builder.setWeight(700);
        }
        if (assetPath.contains("italic")) {
            builder.setItalic(true);
        }
        return builder.build();
    }

    public static boolean isMediumWeightSupported() {
        if (mediumWeightSupported == null) {
            mediumWeightSupported = testTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            FileLog.d("mediumWeightSupported = " + mediumWeightSupported);
        }
        return mediumWeightSupported;
    }

    public static boolean isItalicSupported() {
        if (italicSupported == null) {
            italicSupported = testTypeface(Typeface.create("sans-serif", Typeface.ITALIC));
            FileLog.d("italicSupported = " + italicSupported);
        }
        return italicSupported;
    }

    private static boolean testTypeface(Typeface typeface) {
        Canvas canvas = new Canvas();

        Bitmap bitmap1 = Bitmap.createBitmap(CANVAS_SIZE * 2, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
        canvas.setBitmap(bitmap1);
        PAINT.setTypeface(null);
        canvas.drawText(TEST_TEXT, 0, CANVAS_SIZE, PAINT);

        Bitmap bitmap2 = Bitmap.createBitmap(CANVAS_SIZE * 2, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
        canvas.setBitmap(bitmap2);
        PAINT.setTypeface(typeface);
        canvas.drawText(TEST_TEXT, 0, CANVAS_SIZE, PAINT);

        boolean supported = !bitmap1.sameAs(bitmap2);
        AndroidUtilities.recycleBitmaps(List.of(bitmap1, bitmap2));
        return supported;
    }

    public static Typeface createTypeface(int weight, boolean italic) {
        if (isHuanghunTypefaceSelected()) {
            int style = weight >= 600
                    ? (italic ? Typeface.BOLD_ITALIC : Typeface.BOLD)
                    : (italic ? Typeface.ITALIC : Typeface.NORMAL);
            Typeface selected = getHuanghunTypefaceByStyle(style);
            if (selected != null) {
                return selected;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Typeface.create(null, weight, italic);
        }
        if (weight == 700) {
            return Typeface.create("sans-serif", italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
        }
        var family = switch (weight) {
            case 800 -> "sans-serif-black";
            case 500 -> "sans-serif-medium";
            default -> "sans-serif";
        };
        return Typeface.create(family, italic ? Typeface.ITALIC : Typeface.NORMAL);
    }

    public static SpannableStringBuilder getTitleText(int currentAccount) {
        String title = NaConfig.INSTANCE.getCustomTitle().String();
        if (NaConfig.INSTANCE.getCustomTitleUserName().Bool()) {
            TLRPC.User self = UserConfig.getInstance(currentAccount).getCurrentUser();
            if (self != null && self.first_name != null) {
                title = self.first_name;
            }
        }
        var builder = new SpannableStringBuilder(title);
        builder.setSpan(new LeadingMarginSpan.Standard(dp(2), 0), 0, builder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Typeface titleTypeface = NekoConfig.typeface.Bool() && NekoConfig.forceFontWeightFallback.Bool() && NekoConfig.huanghunCustomTypeface.Int() == 0 ? createTypeface(700, false) : createTypeface(600, false);
        builder.setSpan(new TypefaceSpan(titleTypeface, 0, Theme.key_telegram_color_dialogsLogo, null), 0, builder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return builder;
    }

}
