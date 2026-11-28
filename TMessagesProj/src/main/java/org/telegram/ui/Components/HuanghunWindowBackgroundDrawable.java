package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.ActionBar.Theme;

/**
 * Huanghun iOS 液态水晶玻璃的窗口兜底层。
 *
 * <p>为什么需要它：所有页面改成半透明玻璃以后，只要某一层没有壁纸垫底，
 * 用户就会看到窗口黑底（深色主题）或白底（浅色主题），也就是“黑边 / 黑底 /
 * 白底闪一下”。把窗口本身的背景换成当前壁纸的快照，任何半透明表面透下去
 * 看到的都是壁纸，从结构上消除了黑底的可能。</p>
 *
 * <p>实现上刻意不共享 {@link Theme#getCachedWallpaper()} 的实例：那个 Drawable
 * 只能有一个回调宿主，挂到窗口上会和页面里的壁纸抢动画，表现为壁纸跳动。
 * 这里只把它按窗口尺寸栅格化成一张位图快照，绘制开销是一次
 * {@code drawBitmap}，既不注册动画回调，也不会和页面抢资源。</p>
 *
 * <p>壁纸缺失、解码失败、内存不足时退回柔和的玻璃渐变（不是纯黑也不是纯白），
 * 所以异常情况下界面依然是中性的深灰/浅灰玻璃底，不会露出刺眼的纯色块。</p>
 */
public class HuanghunWindowBackgroundDrawable extends Drawable implements NotificationCenter.NotificationCenterDelegate {

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF fallbackRect = new RectF();

    @Nullable
    private Bitmap snapshot;
    private int snapshotWidth;
    private int snapshotHeight;
    private int fallbackWidth;
    private int fallbackHeight;
    private boolean observerRegistered;
    private boolean darkFallback = true;

    public HuanghunWindowBackgroundDrawable() {
        registerObserver();
        try {
            darkFallback = Theme.isCurrentThemeDark();
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    private void registerObserver() {
        if (observerRegistered) {
            return;
        }
        try {
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewWallpapper);
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
            observerRegistered = true;
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    private void unregisterObserver() {
        if (!observerRegistered) {
            return;
        }
        observerRegistered = false;
        try {
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewWallpapper);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    /** 壁纸或主题变化后丢掉快照，下一次绘制自动重建。 */
    public void invalidateSnapshot() {
        snapshot = null;
        snapshotWidth = 0;
        snapshotHeight = 0;
        fallbackWidth = 0;
        fallbackHeight = 0;
        try {
            darkFallback = Theme.isCurrentThemeDark();
        } catch (Throwable error) {
            FileLog.e(error);
        }
        invalidateSelf();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewWallpapper || id == NotificationCenter.didSetNewTheme) {
            AndroidUtilities.runOnUIThread(this::invalidateSnapshot);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            return;
        }
        final Bitmap bitmap = obtainSnapshot(bounds.width(), bounds.height());
        if (bitmap != null) {
            try {
                canvas.drawBitmap(bitmap, null, bounds, bitmapPaint);
                return;
            } catch (Throwable error) {
                FileLog.e(error);
                snapshot = null;
            }
        }
        drawFallback(canvas, bounds);
    }

    @Nullable
    private Bitmap obtainSnapshot(int width, int height) {
        if (width <= 0 || height <= 0) {
            return null;
        }
        if (snapshot != null && snapshotWidth == width && snapshotHeight == height) {
            return snapshot;
        }
        final Drawable wallpaper;
        try {
            wallpaper = Theme.getCachedWallpaperNonBlocking();
        } catch (Throwable error) {
            FileLog.e(error);
            return null;
        }
        if (wallpaper == null) {
            return null;
        }
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bitmap);
            final Rect previous = wallpaper.copyBounds();
            wallpaper.setBounds(0, 0, width, height);
            wallpaper.draw(canvas);
            wallpaper.setBounds(previous);
        } catch (Throwable error) {
            FileLog.e(error);
            if (bitmap != null) {
                try {
                    bitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
            return null;
        }
        snapshot = bitmap;
        snapshotWidth = width;
        snapshotHeight = height;
        return bitmap;
    }

    private void drawFallback(@NonNull Canvas canvas, @NonNull Rect bounds) {
        if (fallbackPaint.getShader() == null
                || fallbackWidth != bounds.width()
                || fallbackHeight != bounds.height()) {
            fallbackWidth = bounds.width();
            fallbackHeight = bounds.height();
            final int top = darkFallback ? 0xFF0C0E12 : 0xFFF4F6FA;
            final int bottom = darkFallback ? 0xFF1A1E25 : 0xFFE3E8F0;
            try {
                fallbackPaint.setShader(new LinearGradient(
                        0, 0, 0, bounds.height(), top, bottom, Shader.TileMode.CLAMP));
            } catch (Throwable error) {
                FileLog.e(error);
                fallbackPaint.setShader(null);
                fallbackPaint.setColor(darkFallback ? 0xFF14171C : 0xFFEDF0F5);
            }
        }
        fallbackRect.set(bounds);
        try {
            canvas.drawRect(fallbackRect, fallbackPaint);
        } catch (Throwable error) {
            FileLog.e(error);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        bitmapPaint.setAlpha(alpha);
        fallbackPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        bitmapPaint.setColorFilter(colorFilter);
        fallbackPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }

    /** 窗口销毁时调用，避免通知中心残留引用。 */
    public void release() {
        unregisterObserver();
        if (snapshot != null) {
            try {
                snapshot.recycle();
            } catch (Throwable ignored) {
            }
            snapshot = null;
        }
        snapshotWidth = 0;
        snapshotHeight = 0;
    }
}
