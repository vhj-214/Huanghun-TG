package org.telegram.messenger;

import android.text.TextUtils;

import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;

import java.util.ArrayList;

/** Minimal rich quote compatibility used to display quote_rich as ordinary text. */
public final class RichQuote {
    private RichQuote() { }

    public static void fillFlat(TLRPC.MessageReplyHeader header) {
        if (header == null || header.quote_rich == null || header.quote_text != null) {
            return;
        }
        ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
        header.quote_text = flatText(header.quote_rich, entities);
        header.flags |= 64;
        header.quote_entities = entities;
        if (!entities.isEmpty()) {
            header.flags |= 128;
        }
    }

    private static String flatText(ArrayList<TL_iv.RichText> fragments, ArrayList<TLRPC.MessageEntity> entities) {
        StringBuilder result = new StringBuilder();
        if (fragments == null) return "";
        for (int i = 0; i < fragments.size(); i++) {
            if (i > 0) result.append('\n');
            append(fragments.get(i), result, entities);
        }
        return result.toString();
    }

    private static void append(TL_iv.RichText text, StringBuilder out, ArrayList<TLRPC.MessageEntity> entities) {
        if (text == null || text instanceof TL_iv.textEmpty || text instanceof TL_iv.textImage) return;
        if (text instanceof TL_iv.textPlain) {
            String value = ((TL_iv.textPlain) text).text;
            if (value != null) out.append(value);
            return;
        }
        if (text instanceof TL_iv.textMath) {
            String value = ((TL_iv.textMath) text).source;
            if (value != null) out.append(value);
            return;
        }
        if (text instanceof TL_iv.textConcat) {
            for (TL_iv.RichText child : ((TL_iv.textConcat) text).texts) append(child, out, entities);
            return;
        }
        if (text instanceof TL_iv.textDiff) {
            TL_iv.textDiff diff = (TL_iv.textDiff) text;
            append(diff.text != null && !TextUtils.isEmpty(flatText(diff.text)) ? diff.text : diff.old_text, out, entities);
            return;
        }
        int start = out.length();
        append(text.text, out, entities);
        TLRPC.MessageEntity entity = null;
        if (text instanceof TL_iv.textBold) entity = new TLRPC.TL_messageEntityBold();
        else if (text instanceof TL_iv.textItalic) entity = new TLRPC.TL_messageEntityItalic();
        else if (text instanceof TL_iv.textUnderline) entity = new TLRPC.TL_messageEntityUnderline();
        else if (text instanceof TL_iv.textStrike) entity = new TLRPC.TL_messageEntityStrike();
        else if (text instanceof TL_iv.textFixed) entity = new TLRPC.TL_messageEntityCode();
        else if (text instanceof TL_iv.textSpoiler) entity = new TLRPC.TL_messageEntitySpoiler();
        else if (text instanceof TL_iv.textUrl) {
            TLRPC.TL_messageEntityTextUrl url = new TLRPC.TL_messageEntityTextUrl();
            url.url = ((TL_iv.textUrl) text).url;
            entity = url;
        }
        if (entity != null && out.length() > start) {
            entity.offset = start;
            entity.length = out.length() - start;
            entities.add(entity);
        }
    }

    private static String flatText(TL_iv.RichText text) {
        StringBuilder result = new StringBuilder();
        append(text, result, new ArrayList<>());
        return result.toString();
    }
}
