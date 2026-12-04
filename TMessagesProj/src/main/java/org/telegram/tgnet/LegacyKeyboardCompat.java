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
        return TLRPC.KeyboardButton.fromConstructor(constructor) == null ? null :
            TLRPC.KeyboardButton.TLdeserialize(stream, constructor, exception);
    }

    public static TL_keyboard.ButtonTypeProto typeOf(TLRPC.KeyboardButton button) {
        if (button != null && button.protocolButton != null) return button.protocolButton.getType();
        return new TL_keyboard.TL_buttonTypeDefault();
    }
}
