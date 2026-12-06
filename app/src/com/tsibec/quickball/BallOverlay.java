package com.tsibec.quickball;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

final class BallOverlay {
    private static final long DOUBLE_MS = 180;
    private static final long LONG_MS = 500;
    private static final long IDLE_MS = 3_000;
    private static final int MOVE_MS = 250;
    private static final int PANEL_MS = 80;

    private final BallService service;
    private final BallPrefs prefs;
    private final Handler handler;
    private final WindowManager windows;
    private final int size;
    private final int slop;
    private final int doubleSlop;
    private final BallView ball;
    private final WindowManager.LayoutParams ballParams;
    private final Rect screen = new Rect();
    private final Rect safe = new Rect();
    private final Rect keyboard = new Rect();
    private final Runnable idleLater = this::goIdle;
    private final Runnable longLater = this::longPress;
    private final Runnable singleLater = this::singleTap;
    private final Runnable removeFeedback = this::clearFeedback;
    private List<Shortcut> shortcuts = Collections.emptyList();
    private Shortcut doubleTap;
    private FrameLayout panel;
    private BallView panelBall;
    private LinearLayout menu;
    private FrameLayout feedback;
    private ValueAnimator movement;
    private boolean shown;
    private boolean dockedLeft;
    private float dockRatio;
    private boolean idle;
    private boolean touching;
    private boolean dragging;
    private boolean longPressed;
    private boolean pendingTap;
    private boolean secondTap;
    private boolean closingPanel;
    private long tapTime;
    private float tapX;
    private float tapY;
    private float downX;
    private float downY;
    private int startX;
    private int startY;
    private int x;
    private int y;

    BallOverlay(BallService service, BallPrefs prefs, Handler handler) {
        this.service = service;
        this.prefs = prefs;
        this.handler = handler;
        windows = (WindowManager) service.getSystemService(BallService.WINDOW_SERVICE);
        size = dp(44);
        ViewConfiguration configuration = ViewConfiguration.get(service);
        slop = configuration.getScaledTouchSlop();
        doubleSlop = configuration.getScaledDoubleTapSlop();
        dockedLeft = prefs.left();
        dockRatio = prefs.position();
        ball = new BallView();
        ballParams = layout(size, size, 0);
        ball.setOnApplyWindowInsetsListener((view, insets) -> {
            view.post(this::refreshGeometry);
            return insets;
        });
        refreshGeometry();
    }

    private int dp(float value) { return Ui.dp(service, value); }

    private WindowManager.LayoutParams layout(int width, int height, int extraFlags) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | extraFlags, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setFitInsetsTypes(0);
        return params;
    }

    void refreshGeometry() {
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        Rect bounds = metrics.getBounds();
        Insets bars = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.mandatorySystemGestures());
        Rect nextSafe = new Rect(bars.left, bars.top, bounds.width() - bars.right, bounds.height() - bars.bottom);
        Rect nextScreen = new Rect(0, 0, bounds.width(), bounds.height());
        if (screen.equals(nextScreen) && safe.equals(nextSafe)) return;
        if (!screen.equals(nextScreen)) keyboard.setEmpty();
        screen.set(nextScreen);
        safe.set(nextSafe);
        cancelGesture();
        closePanelNow();
        cancelMove();
        position(dockX(), targetY());
        resetIdle();
    }

    void setShortcuts(List<Shortcut> shortcuts) {
        this.shortcuts = shortcuts;
        doubleTap = null;
        for (Shortcut shortcut : shortcuts) {
            if (shortcut.doubleTap) {
                doubleTap = shortcut;
                break;
            }
        }
        ball.invalidate();
        if (panel != null) {
            closePanelNow();
            resetIdle();
        }
    }

    void setVisible(boolean visible) {
        if (!visible) {
            shown = false;
            cancelGesture();
            closePanelNow();
            handler.removeCallbacks(idleLater);
            cancelMove();
            idle = false;
            remove(ball);
            return;
        }
        if (shown) return;
        shown = true;
        idle = false;
        position(dockX(), targetY());
        ball.setAlpha(1f);
        ballParams.x = x;
        ballParams.y = y;
        if (!add(ball, ballParams)) shown = false;
        resetIdle();
    }

    void idleSettingChanged() {
        if (!prefs.idle() && idle) {
            idle = false;
            ball.setAlpha(1f);
            moveTo(dockX(), targetY(), MOVE_MS);
        }
        resetIdle();
    }

    void setKeyboard(Rect bounds) {
        if (keyboard.equals(bounds)) return;
        keyboard.set(bounds);
        if (touching || pendingTap) return;
        moveTo(dockX(), targetY(), MOVE_MS);
    }

    private int minY() { return safe.top + dp(8); }
    private int maxY() { return Math.max(minY(), safe.bottom - dp(8) - size); }
    private int storedY() { return minY() + Math.round((maxY() - minY()) * dockRatio); }

    private int dockX() {
        if (idle) return dockedLeft ? -size / 2 : screen.right - size / 2;
        return dockedLeft ? safe.left + dp(6) : safe.right - size - dp(6);
    }

    private int targetY() { return avoidKeyboard(dockX(), storedY()); }

    private int clampY(int top) { return Math.max(minY(), Math.min(maxY(), top)); }

    private int avoidKeyboard(int left, int top) {
        int clamped = clampY(top);
        if (!keyboard.isEmpty() && Rect.intersects(keyboard, new Rect(left, clamped, left + size, clamped + size))) {
            clamped = Math.max(minY(), keyboard.top - size - dp(12));
        }
        return clamped;
    }

    private void position(int x, int y) {
        this.x = x;
        this.y = y;
        if (ball.getParent() != null && (ballParams.x != x || ballParams.y != y)) {
            ballParams.x = x;
            ballParams.y = y;
            windows.updateViewLayout(ball, ballParams);
        }
        if (panelBall != null) {
            panelBall.setTranslationX(x);
            panelBall.setTranslationY(y);
        }
        if (menu != null && !closingPanel) anchorMenu();
    }

    private void cancelMove() {
        if (movement != null) {
            movement.cancel();
            movement = null;
        }
    }

    private void moveTo(int left, int top, int duration) {
        cancelMove();
        if (x == left && y == top) return;
        if (!shown) {
            position(left, top);
            return;
        }
        int fromX = x;
        int fromY = y;
        movement = ValueAnimator.ofFloat(0, 1);
        movement.setDuration(duration);
        movement.setInterpolator(new DecelerateInterpolator());
        movement.addUpdateListener(animator -> {
            float progress = (float) animator.getAnimatedValue();
            position(Math.round(fromX + (left - fromX) * progress), Math.round(fromY + (top - fromY) * progress));
        });
        movement.start();
    }

    private void resetIdle() {
        handler.removeCallbacks(idleLater);
        if (shown && prefs.idle() && !touching && panel == null) handler.postDelayed(idleLater, IDLE_MS);
    }

    private void goIdle() {
        if (!shown || touching || panel != null || !prefs.idle()) return;
        idle = true;
        ball.setAlpha(.55f);
        moveTo(dockX(), targetY(), 180);
    }

    private void wake() {
        handler.removeCallbacks(idleLater);
        cancelMove();
        if (!idle) return;
        idle = false;
        ball.setAlpha(1f);
    }

    private boolean touch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                long now = SystemClock.uptimeMillis();
                secondTap = pendingTap && now - tapTime <= DOUBLE_MS
                        && Math.hypot(downX - tapX, downY - tapY) <= doubleSlop;
                if (pendingTap) {
                    handler.removeCallbacks(singleLater);
                    pendingTap = false;
                }
                touching = true;
                dragging = false;
                longPressed = false;
                wake();
                ball.setScaleX(0.92f);
                ball.setScaleY(0.92f);
                startX = Math.max(safe.left, Math.min(safe.right - size, x));
                startY = y;
                handler.postDelayed(longLater, LONG_MS);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!touching || longPressed) return true;
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!dragging && Math.hypot(dx, dy) > slop) {
                    dragging = true;
                    secondTap = false;
                    handler.removeCallbacks(longLater);
                }
                if (dragging) {
                    dragTo(dx, dy);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!touching) return true;
                touching = false;
                ball.setScaleX(1f);
                ball.setScaleY(1f);
                handler.removeCallbacks(longLater);
                if (dragging) {
                    dragging = false;
                    float dragDy = event.getRawY() - downY;
                    dragTo(event.getRawX() - downX, dragDy);
                    finishDrag(dragDy);
                } else if (!longPressed) {
                    if (secondTap && doubleTap != null) {
                        closePanelNow();
                        service.run(doubleTap);
                        moveTo(dockX(), targetY(), MOVE_MS);
                    } else if (doubleTap == null) {
                        ball.performClick();
                    } else {
                        pendingTap = true;
                        tapTime = SystemClock.uptimeMillis();
                        tapX = event.getRawX();
                        tapY = event.getRawY();
                        handler.postDelayed(singleLater, DOUBLE_MS);
                    }
                }
                resetIdle();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                moveTo(dockX(), targetY(), MOVE_MS);
                resetIdle();
                return true;
            default:
                return true;
        }
    }

    private void dragTo(float dx, float dy) {
        int left = Math.max(safe.left, Math.min(safe.right - size, startX + Math.round(dx)));
        position(left, avoidKeyboard(left, startY + Math.round(dy)));
    }

    private void finishDrag(float dy) {
        dockedLeft = x + size / 2 < screen.centerX();
        int range = maxY() - minY();
        if (range > 0 && Math.abs(dy) > slop) {
            int requestedY = clampY(startY + Math.round(dy));
            dockRatio = (float) (requestedY - minY()) / range;
        }
        prefs.setPosition(dockedLeft, dockRatio);
        closePanelNow();
        moveTo(dockX(), targetY(), MOVE_MS);
    }

    private void cancelGesture() {
        handler.removeCallbacks(longLater);
        handler.removeCallbacks(singleLater);
        ball.setScaleX(1f);
        ball.setScaleY(1f);
        touching = false;
        dragging = false;
        pendingTap = false;
        secondTap = false;
        longPressed = false;
    }

    private void longPress() {
        if (!touching || dragging) return;
        longPressed = true;
        (panelBall == null ? ball : panelBall).performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        closePanelNow();
        service.openHome();
        touching = false;
        moveTo(dockX(), targetY(), MOVE_MS);
        resetIdle();
    }

    private void singleTap() {
        pendingTap = false;
        if (shown) ball.performClick();
    }

    private void togglePanel() {
        if (panel == null || closingPanel) {
            closePanelNow();
            openPanel();
        } else {
            closePanel();
        }
        moveTo(dockX(), targetY(), MOVE_MS);
        resetIdle();
    }

    private void openPanel() {
        if (!shown) return;
        wake();
        int width = Math.min(dp(236), Math.max(dp(144), safe.width() - size - dp(22)));
        panel = new FrameLayout(service);
        panel.setBackgroundColor(0x3812161B);
        panel.setOnClickListener(view -> closePanel());
        panelBall = new BallView();
        panelBall.setContentDescription("Collapse QuickBall panel");
        panel.addView(panelBall, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
        panelBall.setTranslationX(x);
        panelBall.setTranslationY(y);

        menu = Ui.column(service);
        menu.setBackground(Ui.rounded(service, 0xF72F3843, 18));
        Ui.pad(menu, 8, 8, 8, 8);
        menu.setClickable(true);
        LinearLayout rows = Ui.column(service);
        int count = 0;
        for (Shortcut shortcut : shortcuts) {
            if (!shortcut.inPanel) continue;
            addPanelRow(rows, shortcut, count == 0);
            count++;
        }
        if (count > 0) {
            // Measure wrapped rows so larger system fonts still get a scrollable viewport.
            rows.measure(View.MeasureSpec.makeMeasureSpec(width - dp(16), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int height = Math.min(rows.getMeasuredHeight(), Math.min(dp(350), Math.max(dp(48), safe.height() - dp(78))));
            ScrollView scrolling = Ui.scroll(service, rows);
            menu.addView(scrolling, new LinearLayout.LayoutParams(Ui.MATCH, height));
        }
        Ui.line(menu, 0x1AFFFFFF);
        TextView edit = Ui.text(service, "Edit Shortcut", 13, 0x9EFFFFFF);
        Ui.pad(edit, 8, 10, 8, 6);
        edit.setMinHeight(dp(36));
        Ui.click(edit, 0x20FFFFFF, () -> {
            closePanelNow();
            service.openHome();
            resetIdle();
        });
        menu.addView(edit, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        menu.setAlpha(0);
        menu.setScaleX(.9f);
        menu.setScaleY(.9f);
        panel.addView(menu, new FrameLayout.LayoutParams(width, Ui.WRAP, Gravity.TOP | Gravity.LEFT));
        LinearLayout opening = menu;
        opening.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                                 int oldLeft, int oldTop, int oldRight, int oldBottom) {
                opening.removeOnLayoutChangeListener(this);
                if (menu != opening || closingPanel) return;
                anchorMenu();
                opening.animate().alpha(1).scaleX(1).scaleY(1).setDuration(PANEL_MS).start();
            }
        });
        if (!add(panel, layout(Ui.MATCH, Ui.MATCH, 0))) closePanelNow();
        else ball.setVisibility(View.INVISIBLE);
    }

    private void addPanelRow(LinearLayout rows, Shortcut shortcut, boolean first) {
        LinearLayout row = Ui.row(service);
        Ui.pad(row, 8, 9, 8, 9);
        if (first) row.setBackground(Ui.rounded(service, 0x12FFFFFF, 12));
        row.addView(IconView.shortcut(service, shortcut, 32, 10, 18));
        TextView name = Ui.text(service, shortcut.name, 15, Ui.WHITE);
        Ui.ellipsize(name);
        Ui.pad(name, 12, 0, 4, 0);
        row.addView(name, Ui.weight());
        if (shortcut.doubleTap) {
            TextView badge = Ui.text(service, "2x", 11, 0x99FFFFFF);
            Ui.pad(badge, 5, 2, 5, 2);
            badge.setBackground(Ui.outline(service, 0, 6, 0x4DFFFFFF));
            row.addView(badge);
        }
        Ui.click(row, 0x25FFFFFF, () -> {
            closePanelNow();
            service.run(shortcut);
            resetIdle();
        });
        rows.addView(row, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
    }

    private void anchorMenu() {
        if (menu.getWidth() == 0 || menu.getHeight() == 0) return;
        int left = dockedLeft ? x + size + dp(10) : x - dp(10) - menu.getWidth();
        int top = y + size / 2 - menu.getHeight() / 2;
        left = Math.max(safe.left + dp(8), Math.min(safe.right - menu.getWidth() - dp(8), left));
        top = Math.max(safe.top + dp(8), Math.min(safe.bottom - menu.getHeight() - dp(8), top));
        menu.setTranslationX(left);
        menu.setTranslationY(top);
        menu.setPivotX(dockedLeft ? 0 : menu.getWidth());
        menu.setPivotY(Math.max(0, Math.min(menu.getHeight(), y + size / 2f - top)));
    }

    private void closePanel() {
        if (panel == null || closingPanel) return;
        closingPanel = true;
        LinearLayout closing = menu;
        closing.animate().alpha(0).scaleX(.9f).scaleY(.9f).setDuration(PANEL_MS)
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        if (menu == closing) {
                            closePanelNow();
                            resetIdle();
                        }
                    }
                }).start();
    }

    private void closePanelNow() {
        if (panel == null) return;
        menu.animate().setListener(null).cancel();
        remove(panel);
        panel = null;
        panelBall = null;
        menu = null;
        closingPanel = false;
        ball.setVisibility(View.VISIBLE);
    }

    void showFeedback(Bitmap preview, boolean toGemini) {
        clearFeedback();
        feedback = new FrameLayout(service);
        FrameLayout layer = feedback;
        View flash = new View(service) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(Canvas canvas) {
                paint.setColor(0xF2FFFFFF);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(5));
                float inset = dp(5) / 2f;
                canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset, dp(20), dp(20), paint);
            }
        };
        layer.addView(flash, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout banner = Ui.row(service);
        banner.setBackground(Ui.rounded(service, Ui.DAI, 22));
        Ui.pad(banner, 10, 9, 16, 9);
        ImageView thumb = new ImageView(service);
        thumb.setImageBitmap(preview);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Ui.outline(service, Ui.WHITE, 5, Ui.WHITE));
        thumb.setClipToOutline(true);
        banner.addView(thumb, new LinearLayout.LayoutParams(dp(26), dp(40)));
        String message = toGemini ? "Screenshot captured, sending to Gemini" : "Screenshot captured";
        TextView label = Ui.text(service, message, 14, Ui.WHITE);
        Ui.pad(label, 10, 0, 0, 0);
        label.setMaxWidth(Math.max(dp(80), safe.width() - dp(76)));
        banner.addView(label);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        top.topMargin = safe.top + dp(10);
        layer.addView(banner, top);
        layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (add(layer, layout(Ui.MATCH, Ui.MATCH, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE))) {
            flash.animate().alpha(0).setDuration(250).start();
            handler.postDelayed(removeFeedback, 1_200);
        } else {
            feedback = null;
            Toast.makeText(service, message, Toast.LENGTH_SHORT).show();
        }
    }

    boolean clearFeedback() {
        if (feedback == null) return false;
        handler.removeCallbacks(removeFeedback);
        remove(feedback);
        feedback = null;
        return true;
    }

    private boolean add(View view, WindowManager.LayoutParams params) {
        try {
            windows.addView(view, params);
            return true;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException e) {
            android.util.Log.w("QB", "Unable to show accessibility overlay");
            return false;
        }
    }

    private void remove(View view) {
        if (view.getParent() != null) windows.removeViewImmediate(view);
    }

    void close() {
        setVisible(false);
        clearFeedback();
    }

    private final class BallView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        BallView() {
            super(service);
            setContentDescription("QuickBall");
            setFocusable(true);
            setOnClickListener(view -> togglePanel());
            setOnTouchListener((view, event) -> touch(event));
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, size, size)));
        }

        @Override protected void onDraw(Canvas canvas) {
            float center = getWidth() / 2f;
            paint.setColor(this == panelBall ? Ui.DAI : 0xD92F3843);
            canvas.drawCircle(center, center, center, paint);
            paint.setColor(0x8CFFFFFF);
            canvas.drawCircle(center, center, dp(9), paint);
            paint.setColor(doubleTap == null ? Shortcut.COLORS[1] : doubleTap.color);
            canvas.drawCircle(center, center, dp(6), paint);
        }
    }
}
