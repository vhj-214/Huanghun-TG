package org.telegram.ui.Components.chat;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.inset.InAppKeyboardInsetView;
import org.telegram.ui.Components.inset.WindowInsetsProvider;

public class ChatInputViewsContainer extends FrameLayout {
    public static final int INPUT_BUBBLE_RADIUS = 22;
    public static final int INPUT_KEYBOARD_RADIUS = 29;

    public static final int INPUT_BUBBLE_BOTTOM = 9;

    // Apple (iOS) three-segment bottom bar: [attach circle] gap [input capsule] gap [voice/send circle].
    // Segment glass diameter equals the 44dp button row; the capsule is inset by diameter+gap on both
    // sides of the island's visual rect (island bounds inset by the 7dp drawable padding).
    // ChatActivityEnterView mirrors this: its message container gets 52dp side margins and the attach
    // button sits at -52dp inside it, so buttons and glass segments stay aligned.
    public static final int APPLE_SEGMENT_DIAMETER = 44;
    public static final int APPLE_SEGMENT_GAP = 8;
    public static final int APPLE_CAPSULE_INSET = APPLE_SEGMENT_DIAMETER + APPLE_SEGMENT_GAP;

    private WindowInsetsProvider windowInsetsProvider;

    private final View fadeView;
    private final FrameLayout inputIslandBubbleContainer;
    private final FrameLayout inAppKeyboardBubbleContainer;

    public ChatInputViewsContainer(@NonNull Context context) {
        super(context);

        inputIslandBubbleContainer = new FrameLayout(context);
        addView(inputIslandBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        inAppKeyboardBubbleContainer = new FrameLayout(context) {
            @Override
            public void addView(View child, int width, int height) {
                super.addView(child, width, height);
                checkViewsPositions();
            }
        };
        addView(inAppKeyboardBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        fadeView = new View(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (backgroundWithFadeDrawable != null) {
                    backgroundWithFadeDrawable.draw(canvas);
                }
                super.dispatchDraw(canvas);
            }
        };
    }

    public View getFadeView() {
        return fadeView;
    }

    public void setWindowInsetsProvider(WindowInsetsProvider windowInsetsProvider) {
        this.windowInsetsProvider = windowInsetsProvider;
    }



    public boolean drawInputBackground = true;

    /** [DICTATION] draws the listening / enhancing glow right above the input island's glass. */
    public interface IslandDrawer {
        void draw(Canvas canvas, Rect island);
    }

    public IslandDrawer dictationDrawer; // [DICTATION]
    public IslandDrawer voiceRimDrawer; // [VOICE-RIM-WAVES] Night: the recording's light pulses along the island's rim
    public IslandDrawer aiGlowDrawer; // [AI-ALWAYS] subtle Night glint around the island while the AI rewrite runs
    public BlurredBackgroundDrawable blurredBackgroundDrawable;
    private BlurredBackgroundDrawable underKeyboardBackgroundDrawable;
    // 外壳基础透明度与显示动画透明度分离，避免液态玻璃在动画结束后重新变成实体白色。
    private int inputBubbleBaseAlpha = 255;
    private int underKeyboardBaseAlpha = 255;
    public void setInputIslandBubbleDrawable(BlurredBackgroundDrawable drawable) {
        blurredBackgroundDrawable = drawable;
        blurredBackgroundDrawable.setPadding(dp(7));
        blurredBackgroundDrawable.setRadius(dp(INPUT_BUBBLE_RADIUS));
    }

    public void setUnderKeyboardBackgroundDrawable(BlurredBackgroundDrawable drawable) {
        underKeyboardBackgroundDrawable = drawable;
        underKeyboardBackgroundDrawable.enableInAppKeyboardOptimization();
        underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), 0, 0);
        underKeyboardBackgroundDrawable.setThickness(dp(32));
        underKeyboardBackgroundDrawable.setIntensity(0.4f);
        underKeyboardBackgroundDrawable.setAlpha(underKeyboardBaseAlpha);
    }

    /** 为聊天输入外壳设置固定玻璃透明度；现有显示/隐藏动画仍由 setInputBubbleAlpha 控制。 */
    public void setInputBubbleBaseAlpha(int alpha) {
        inputBubbleBaseAlpha = Math.max(0, Math.min(255, alpha));
        setInputBubbleAlpha(255);
    }

    /** 为应用内键盘承接面板设置与输入岛一致的玻璃透明度。 */
    public void setUnderKeyboardBaseAlpha(int alpha) {
        underKeyboardBaseAlpha = Math.max(0, Math.min(255, alpha));
        if (underKeyboardBackgroundDrawable != null) {
            underKeyboardBackgroundDrawable.setAlpha(underKeyboardBaseAlpha);
        }
    }

    public void updateColors() {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }
        if (appleLeftDrawable != null) {
            appleLeftDrawable.updateColors();
        }
        if (appleCenterDrawable != null) {
            appleCenterDrawable.updateColors();
        }
        if (appleRightDrawable != null) {
            appleRightDrawable.updateColors();
        }
        if (underKeyboardBackgroundDrawable != null) {
            underKeyboardBackgroundDrawable.updateColors();
        }
        invalidate();
    }

    /* Apple three-segment glass (separate drawables: one blur source registration per segment) */

    private BlurredBackgroundDrawable appleLeftDrawable;
    private BlurredBackgroundDrawable appleCenterDrawable;
    private BlurredBackgroundDrawable appleRightDrawable;
    private boolean appleSegmentedEnabled;
    private boolean appleSegmentsSuspended;

    public void setAppleSegmentDrawables(BlurredBackgroundDrawable left,
                                         BlurredBackgroundDrawable center,
                                         BlurredBackgroundDrawable right) {
        appleLeftDrawable = left;
        appleCenterDrawable = center;
        appleRightDrawable = right;
        for (BlurredBackgroundDrawable d : new BlurredBackgroundDrawable[] {left, center, right}) {
            if (d != null) {
                d.setPadding(dp(7));
                d.setRadius(dp(INPUT_BUBBLE_RADIUS));
            }
        }
        applyInputBubbleAlpha();
        invalidate();
    }

    /** Apple style on: draw attach circle / input capsule / voice-send circle as separated glass. */
    public void setAppleSegmentedEnabled(boolean enabled) {
        if (appleSegmentedEnabled != enabled) {
            appleSegmentedEnabled = enabled;
            invalidate();
        }
    }

    /**
     * Temporarily fall back to the single island (recording, dictation, voice preview, bot webview,
     * live comments...): those flows animate across the whole island and must not be split.
     */
    public void setAppleSegmentsSuspended(boolean suspended) {
        if (appleSegmentsSuspended != suspended) {
            appleSegmentsSuspended = suspended;
            invalidate();
        }
    }

    private boolean isAppleSegmentedActive() {
        // Channel side buttons shrink the island via offsets while the enter view keeps its own
        // geometry, so segments would misalign there: single island in that state.
        return appleSegmentedEnabled && !appleSegmentsSuspended
            && appleLeftDrawable != null && appleCenterDrawable != null && appleRightDrawable != null
            && inputBubbleOffsetLeft == 0 && inputBubbleOffsetRight == 0
            && getMeasuredWidth() > dp(APPLE_CAPSULE_INSET * 2 + 80);
    }

    private final Rect appleSegmentRect = new Rect();

    private void drawAppleSegments(Canvas canvas, Rect islandBounds) {
        final int pad = dp(7);
        final int visualLeft = islandBounds.left + pad;
        final int visualRight = islandBounds.right - pad;
        final int visualBottom = islandBounds.bottom - pad;
        final int diameter = Math.min(dp(APPLE_SEGMENT_DIAMETER),
            Math.max(0, islandBounds.height() - pad * 2));
        final int capsuleInset = dp(APPLE_CAPSULE_INSET);

        // Left circle (attach), bottom-aligned so multiline capsules keep it on the button row.
        appleSegmentRect.set(visualLeft - pad, visualBottom - diameter - pad,
            visualLeft + diameter + pad, visualBottom + pad);
        appleLeftDrawable.setBounds(appleSegmentRect);
        appleLeftDrawable.draw(canvas);

        // Center capsule (emoji + text + in-capsule buttons), full island height.
        appleSegmentRect.set(visualLeft + capsuleInset - pad, islandBounds.top,
            visualRight - capsuleInset + pad, islandBounds.bottom);
        appleCenterDrawable.setBounds(appleSegmentRect);
        appleCenterDrawable.draw(canvas);

        // Right circle (voice / send).
        appleSegmentRect.set(visualRight - diameter - pad, visualBottom - diameter - pad,
            visualRight + pad, visualBottom + pad);
        appleRightDrawable.setBounds(appleSegmentRect);
        appleRightDrawable.draw(canvas);
    }


    @NonNull
    public FrameLayout getInputIslandBubbleContainer() {
        return inputIslandBubbleContainer;
    }

    @NonNull
    public FrameLayout getInAppKeyboardBubbleContainer() {
        return inAppKeyboardBubbleContainer;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        checkViewsPositions();
        checkInAppKeyboardChild();
    }



    private void checkInAppKeyboardViewHeight() {
        LayoutParams lp = (LayoutParams) inAppKeyboardBubbleContainer.getLayoutParams();

        final int oldHeight = lp.height;
        final int newHeight = windowInsetsProvider.getInAppKeyboardRecommendedViewHeight();

        if (oldHeight != newHeight) {
            lp.height = newHeight;
            requestLayout();
        }
    }

    private final Path underKeyboardPath = new Path();

    private int currentBlurredHeight;
    private void checkBlurredHeight(boolean force) {
        checkViewsPositions();

        final int blurredHeight = inputBubbleHeightRound + dp(INPUT_BUBBLE_BOTTOM) + Math.round(maxBottomInset);
        if (currentBlurredHeight != blurredHeight || force) {
            currentBlurredHeight = blurredHeight;

            final int r = dp(INPUT_KEYBOARD_RADIUS);
            tmpRectF.set(0, getMeasuredHeight() - imeBottomInset, getMeasuredWidth(), getMeasuredHeight());
            underKeyboardPath.rewind();
            underKeyboardPath.addRoundRect(tmpRectF, new float[] {r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            underKeyboardPath.close();
            invalidate();
        }
    }

    private float maxBottomInset;
    private float imeBottomInset;
    private boolean needDrawInAppKeyboard;

    public void checkInsets() {
        maxBottomInset = windowInsetsProvider.getAnimatedMaxBottomInset();
        imeBottomInset = windowInsetsProvider.getAnimatedImeBottomInset();

        needDrawInAppKeyboard = windowInsetsProvider.inAppViewIsVisible();

        if ((inAppKeyboardBubbleContainer.getVisibility() == VISIBLE) != needDrawInAppKeyboard) {
            inAppKeyboardBubbleContainer.setVisibility(needDrawInAppKeyboard ? VISIBLE : GONE);
        }

        checkInAppKeyboardViewHeight();
        checkBlurredHeight(false);
        checkInAppKeyboardChild();

        if (underKeyboardBackgroundDrawable != null) {
            int leftBottomRadius = 0;
            int rightBottomRadius = 0;
            if (Build.VERSION.SDK_INT >= 31) {
                final WindowInsets insets = getRootWindowInsets();
                if (insets != null) {
                    final RoundedCorner bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT);
                    final RoundedCorner bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT);
                    leftBottomRadius = bottomLeft == null ? 0 : bottomLeft.getRadius();
                    rightBottomRadius = bottomRight == null ? 0 : bottomRight.getRadius();
                }
            }
            underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), rightBottomRadius, leftBottomRadius, true);
        }
    }

    private void checkViewsPositions() {
        inputIslandBubbleContainer.setTranslationY(-maxBottomInset - dp(INPUT_BUBBLE_BOTTOM));
        inAppKeyboardBubbleContainer.setTranslationY(inAppKeyboardBubbleContainer.getMeasuredHeight() - imeBottomInset);
    }


    private void checkInAppKeyboardChild() {
        final int navbarHeight = windowInsetsProvider.getCurrentNavigationBarInset();
        final float keyboardHeight = windowInsetsProvider.getAnimatedImeBottomInset();

        for (int a = 0, N = inAppKeyboardBubbleContainer.getChildCount(); a < N; a++) {
            final View child = inAppKeyboardBubbleContainer.getChildAt(a);
            if (child instanceof InAppKeyboardInsetView) {
                InAppKeyboardInsetView insetView = (InAppKeyboardInsetView) child;
                insetView.applyNavigationBarHeight(navbarHeight);
                insetView.applyInAppKeyboardAnimatedHeight(keyboardHeight);
            }
        }
    }



    /* */

    private float inputBubbleOffsetLeft;
    private float inputBubbleOffsetRight;

    private float inputBubbleHeight;
    private int inputBubbleHeightRound;
    public void setInputBubbleHeight(float height) {
        inputBubbleHeight = height;
        inputBubbleHeightRound = Math.round(inputBubbleHeight);
        checkBlurredHeight(false);
    }

    public void setInputBubbleOffsets(float left, float right) {
        inputBubbleOffsetLeft = left;
        inputBubbleOffsetRight = right;
        invalidate();
    }

    public float getInputBubbleHeight() {
        return inputBubbleHeight;
    }

    public float getInputBubbleTop() {
        return getInputBubbleBottom() - getInputBubbleHeight();
    }

    public float getInputBubbleBottom() {
        return getMeasuredHeight() - maxBottomInset - dp(INPUT_BUBBLE_BOTTOM);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        checkBlurredHeight(true);
        checkDrawableBounds();
        checkViewsPositions();
        checkInAppKeyboardChild();
    }

    /* Render */

    private final Rect tmpRect = new Rect();
    private final RectF tmpRectF = new RectF();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        underKeyboardBackgroundDrawable.setBounds(
            0,
            getMeasuredHeight() - (int) imeBottomInset,
            getMeasuredWidth(),
            Math.max(getMeasuredHeight(), getMeasuredHeight() - (int) imeBottomInset + dp(INPUT_KEYBOARD_RADIUS * 2))
        );

        final int blurTop = getMeasuredHeight() - currentBlurredHeight;

        tmpRect.set(
            Math.round(inputBubbleOffsetLeft),
            0,
            getMeasuredWidth() - Math.round(inputBubbleOffsetRight),
            inputBubbleHeightRound
        );
        tmpRect.inset(0, -dp(7));
        tmpRect.offset(0, blurTop + (int) bubbleInputTranlationY);

        blurredBackgroundDrawable.setBounds(tmpRect);
        final boolean appleSegmented = drawInputBackground && isAppleSegmentedActive();
        if (appleSegmented) {
            drawAppleSegments(canvas, tmpRect);
        } else if (drawInputBackground) {
            blurredBackgroundDrawable.draw(canvas);
        }
        // Rim/glow drawers follow the capsule when segmented, the whole island otherwise
        // (dictation suspends segmentation, so its glow keeps the single-island rect).
        final Rect drawerRect = appleSegmented
            ? appleCenterDrawable.getPaddedBounds()
            : blurredBackgroundDrawable.getPaddedBounds();
        if (dictationDrawer != null && drawInputBackground) { // [DICTATION] glow above the island's glass, under its content
            dictationDrawer.draw(canvas, drawerRect);
        }
        if (voiceRimDrawer != null && drawInputBackground) { // [VOICE-RIM-WAVES] the same slot: above the glass, under the content
            voiceRimDrawer.draw(canvas, drawerRect);
        }
        if (aiGlowDrawer != null && drawInputBackground) { // [AI-ALWAYS]
            aiGlowDrawer.draw(canvas, drawerRect);
        }

        if (needDrawInAppKeyboard) {
            underKeyboardBackgroundDrawable.draw(canvas);
        }

        super.dispatchDraw(canvas);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean needClip = child == inAppKeyboardBubbleContainer;
        if (needClip) {
            canvas.save();
            canvas.clipPath(underKeyboardBackgroundDrawable.getPath());
        }

        final boolean result = super.drawChild(canvas, child, drawingTime);
        if (needClip) {
            canvas.restore();
        }

        return result;
    }





    private BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable;

    public void setBackgroundWithFadeDrawable(BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable) {
        this.backgroundWithFadeDrawable = backgroundWithFadeDrawable;
    }

    private float blurredBottomHeight;
    public void setBlurredBottomHeight(float height) {
        if (blurredBottomHeight != height) {
            blurredBottomHeight = height;
            checkDrawableBounds();
        }
    }

    private float bubbleInputTranlationY;
    public void setInputBubbleTranslationY(float translationY) {
        this.bubbleInputTranlationY = translationY;
        invalidate();
    }

    // Huanghun keeps the fixed glass alpha (inputBubbleBaseAlpha) apart from the show/hide animation alpha;
    // the official extra alpha (New Voice preview splits the island) is a third multiplier on top of both.
    private int inputBubbleAnimatedAlpha = 255;
    private float inputBubbleExtraAlpha = 1f;

    /** Extra multiplier for the input island (New Voice preview splits it into separate islands). */
    public void setInputBubbleExtraAlpha(float extraAlpha) {
        if (inputBubbleExtraAlpha != extraAlpha) {
            inputBubbleExtraAlpha = extraAlpha;
            applyInputBubbleAlpha();
            invalidate();
        }
    }

    public void setInputBubbleAlpha(int alpha) {
        inputBubbleAnimatedAlpha = Math.max(0, Math.min(255, alpha));
        applyInputBubbleAlpha();
    }

    private void applyInputBubbleAlpha() {
        final int alpha = Math.round(inputBubbleBaseAlpha * inputBubbleAnimatedAlpha / 255f * inputBubbleExtraAlpha);
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setAlpha(alpha);
        }
        if (appleLeftDrawable != null) {
            appleLeftDrawable.setAlpha(alpha);
        }
        if (appleCenterDrawable != null) {
            appleCenterDrawable.setAlpha(alpha);
        }
        if (appleRightDrawable != null) {
            appleRightDrawable.setAlpha(alpha);
        }
    }

    private void checkDrawableBounds() {
        if (backgroundWithFadeDrawable == null) {
            return;
        }

        final int oldBound = backgroundWithFadeDrawable.getBounds().top;
        final int newBound = getMeasuredHeight() - Math.round(blurredBottomHeight);

        if (oldBound != newBound) {
            backgroundWithFadeDrawable.setBounds(0, newBound, getMeasuredWidth(), getMeasuredHeight());
            fadeView.invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
            invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
        }
    }


    private boolean captured;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getAction();

        if (action == MotionEvent.ACTION_DOWN) {
            final int x = (int) event.getX();
            final int y = (int) event.getY();

            // 透明度只影响外观，不影响输入岛原有的触摸拦截范围。
            captured = blurredBackgroundDrawable != null && blurredBackgroundDrawable.getBounds().contains(x, y)
                || underKeyboardBackgroundDrawable != null && underKeyboardBackgroundDrawable.getBounds().contains(x, y);

        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            captured = false;
        }

        return captured;
    }
}
