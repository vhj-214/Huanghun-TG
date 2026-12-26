package org.telegram.ui.Components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;

public class EmojiTextView extends TextView {

    public EmojiTextView(Context context) {
        super(context);
        setTypeface(AndroidUtilities.regular());
    }

    public EmojiTextView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        applyRegularTypeface();
    }

    public EmojiTextView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        applyRegularTypeface();
    }

    public EmojiTextView(Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        applyRegularTypeface();
    }

    private void applyRegularTypeface() {
        // Only override an XML/theme font when a custom font mode is actually active;
        // regular() is Typeface.DEFAULT otherwise.
        android.graphics.Typeface typeface = AndroidUtilities.regular();
        if (typeface != android.graphics.Typeface.DEFAULT) {
            setTypeface(typeface);
        }
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        text = Emoji.replaceEmoji(text, getPaint().getFontMetricsInt(), false);
        super.setText(text, type);
    }

}
