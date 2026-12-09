package org.telegram.tgnet;

import org.telegram.tgnet.tl.TL_keyboard;

import java.util.ArrayList;

/** Bridges the fork's legacy TLRPC keyboard API to the current TL_keyboard API. */
public final class LegacyKeyboardCompat {
    private LegacyKeyboardCompat() { }

    public static void writeKeyboardRows(OutputSerializedData stream, ArrayList<TLRPC.TL_keyboardButtonRow> rows) {
        Vector.serialize(stream, rows);
    }

    public static void writeInlineRows(OutputSerializedData stream, ArrayList<TLRPC.TL_keyboardButtonRow> rows) {
        Vector.serialize(stream, rows);
    }

    public static TLRPC.KeyboardButton readButton(InputSerializedData stream, int constructor, boolean exception) {
        TLRPC.KeyboardButton legacy = TLRPC.KeyboardButton.fromConstructor(constructor);
        if (legacy != null) {
            return TLRPC.KeyboardButton.TLdeserialize(stream, constructor, exception);
        }

        // Current inline markup uses TL_keyboard.KeyboardInlineButton. Consume
        // the modern wire object and retain it behind the old source API. If
        // this returned null without reading the payload, the next row would
        // read button fields as its constructor and report magic 0.
        TL_keyboard.KeyboardInlineButton modern =
            TL_keyboard.KeyboardInlineButton.TLdeserialize(stream, constructor, exception);
        if (modern != null) {
            TLRPC.TL_keyboardButtonModernCompat result = new TLRPC.TL_keyboardButtonModernCompat();
            result.protocolButton = modern;
            result.text = modern.text;
            result.flags = modern.flags;
            return result;
        }
        return null;
    }

    public static TL_keyboard.ButtonTypeProto typeOf(TLRPC.KeyboardButton button) {
        if (button != null && button.protocolButton != null) return button.protocolButton.getType();
        return new TL_keyboard.TL_buttonTypeDefault();
    }
}
