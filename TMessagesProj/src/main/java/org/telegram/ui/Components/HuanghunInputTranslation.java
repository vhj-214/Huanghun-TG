package org.telegram.ui.Components;

import java.util.List;

/** Pure text/snapshot rules shared by the outgoing-translation bridge and its regression tests. */
final class HuanghunInputTranslation {
    private static final String PREFIX = "__HH_INPUT_EMOJI_";

    private static String token(int index) {
        return PREFIX + index + "__";
    }

    static String protect(String source, List<int[]> ranges, List<String> emojis) {
        // Never mistake a literal user token for a placeholder we generated.
        if (source.contains(PREFIX)) return null;
        StringBuilder result = new StringBuilder(source.length());
        int end = 0;
        for (int[] range : ranges) {
            if (range[0] < end || range[1] <= range[0] || range[1] > source.length()) continue;
            result.append(source, end, range[0]);
            emojis.add(source.substring(range[0], range[1]));
            result.append(token(emojis.size() - 1));
            end = range[1];
        }
        return result.append(source, end, source.length()).toString();
    }

    static String restore(String translation, List<String> emojis, String original) {
        if (translation == null || translation.trim().isEmpty()) return original;
        for (int i = 0; i < emojis.size(); i++) {
            // A provider that drops/rewrites a token must not silently erase an emoji.
            if (!translation.contains(token(i))) return original;
        }
        for (int i = 0; i < emojis.size(); i++) {
            translation = translation.replace(token(i), emojis.get(i));
        }
        return translation;
    }

    static boolean isCurrent(int generation, int expectedGeneration, int account, int expectedAccount,
                             long dialog, long expectedDialog, CharSequence text, String original) {
        return generation == expectedGeneration && account == expectedAccount && dialog == expectedDialog
            && text != null && original.contentEquals(text);
    }
}
