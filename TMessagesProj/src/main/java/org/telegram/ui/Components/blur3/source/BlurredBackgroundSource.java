package org.telegram.ui.Components.blur3.source;

import android.graphics.Canvas;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.source.GlassSource;

/** Huanghun's legacy blur3 source; also a {@link GlassSource}, so official glass screens can take it as-is. */
public interface BlurredBackgroundSource extends GlassSource {
    BlurredBackgroundDrawable createDrawable();

    void draw(Canvas canvas, float left, float top, float right, float bottom);


    default void dispatchOnDrawablesRelativePositionChange() {}
}
