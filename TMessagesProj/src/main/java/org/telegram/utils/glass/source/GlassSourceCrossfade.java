package org.telegram.utils.glass.source;

/**
 * Lightweight compatibility holder for the optional glass source transition.
 * The legacy Huanghun blur implementation does not need to render this source,
 * but SimpleActionBar keeps the progress callback so callers remain compatible.
 */
public class GlassSourceCrossfade {
    private float progress;

    public void setProgress(float progress) {
        this.progress = progress;
    }

    public float getProgress() {
        return progress;
    }
}
