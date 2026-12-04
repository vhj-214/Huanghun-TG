package org.telegram.utils.glass.source;

import android.graphics.Canvas;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawableRenderNode;
import org.telegram.ui.Components.blur3.source.BlurredBackgroundSource;

public interface GlassSource extends BlurredBackgroundSource {
    void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom);

    default void draw(@NonNull Canvas canvas) {
        final android.graphics.Rect bounds = canvas.getClipBounds();
        draw(canvas, bounds.left, bounds.top, bounds.right, bounds.bottom);
    }

    @Override
    default BlurredBackgroundDrawable createDrawable() {
        return new BlurredBackgroundDrawableRenderNode(this);
    }

    default long getGenerationId() {
        return 0;
    }
}
