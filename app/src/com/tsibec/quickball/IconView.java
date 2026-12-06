package com.tsibec.quickball;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class IconView extends View {
    enum Kind { SHOT, HAND, TORCH, LOCK, SHADE, SHARE, LINK, CLOCK, APP, PLUS,
        CHECK, BACK, SETTINGS, SEARCH, GRIP, CLOSE }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Kind kind;
    private final int size;

    IconView(Context context, Kind kind, int color, int sizeDp) {
        super(context);
        this.kind = kind;
        size = Ui.dp(context, sizeDp);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(kind == Kind.CHECK ? 2.6f : 1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override public void setContentDescription(CharSequence description) {
        super.setContentDescription(description);
        setImportantForAccessibility(description == null ? IMPORTANT_FOR_ACCESSIBILITY_NO
                : IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    static IconView shortcut(Context context, Shortcut shortcut, int size, int radius, int glyphSize) {
        IconView view = new IconView(context, forShortcut(shortcut), Ui.WHITE, glyphSize);
        view.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                Ui.dp(context, size), Ui.dp(context, size)));
        view.setBackground(Ui.rounded(context, shortcut.color, radius));
        return view;
    }

    private static Kind forShortcut(Shortcut shortcut) {
        if (shortcut.steps.isEmpty()) return Kind.APP;
        Shortcut.Step first = shortcut.steps.get(0);
        switch (first.type) {
            case SHOT:
                if (shortcut.steps.size() > 1) {
                    Shortcut.Step next = shortcut.steps.get(1);
                    if (next.type == Shortcut.Type.GEMINI && !next.autoSend) return Kind.HAND;
                }
                return Kind.SHOT;
            case GEMINI:
            case SHARE: return Kind.SHARE;
            case TORCH: return Kind.TORCH;
            case SYSTEM:
                if (first.system == Shortcut.SystemAction.LOCK) return Kind.LOCK;
                if (first.system == Shortcut.SystemAction.BACK) return Kind.BACK;
                if (first.system == Shortcut.SystemAction.SCREENSHOT) return Kind.SHOT;
                return Kind.SHADE;
            case URL: return Kind.LINK;
            case WAIT: return Kind.CLOCK;
            default: return Kind.APP;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        canvas.scale(size / 24f, size / 24f);
        switch (kind) {
            case SHOT:
            case HAND:
                lines(canvas, 4, 8, 4, 4, 8, 4);
                lines(canvas, 16, 4, 20, 4, 20, 8);
                lines(canvas, 20, 16, 20, 20, 16, 20);
                lines(canvas, 8, 20, 4, 20, 4, 16);
                if (kind == Kind.SHOT) canvas.drawCircle(12, 12, 3, paint);
                else plus(canvas, 3);
                break;
            case TORCH:
                lines(canvas, 8, 3, 16, 3, 14.8f, 8, 14.8f, 20, 9.2f, 20, 9.2f, 8, 8, 3);
                lines(canvas, 9.2f, 8, 14.8f, 8);
                lines(canvas, 12, 12, 12, 15);
                break;
            case LOCK:
                canvas.drawRoundRect(5, 11, 19, 20, 2, 2, paint);
                canvas.drawArc(8, 4, 16, 12, 180, 180, false, paint);
                lines(canvas, 8, 8, 8, 11);
                lines(canvas, 16, 8, 16, 11);
                break;
            case SHADE:
                canvas.drawRoundRect(4, 3.5f, 20, 10.5f, 1.5f, 1.5f, paint);
                lines(canvas, 12, 13.5f, 12, 20.5f);
                lines(canvas, 8.8f, 17.3f, 12, 20.5f, 15.2f, 17.3f);
                break;
            case SHARE:
                lines(canvas, 4, 11, 20, 4, 13, 20, 10, 14, 4, 11);
                lines(canvas, 10, 14, 20, 4);
                break;
            case LINK:
                canvas.drawCircle(12, 12, 8, paint);
                canvas.drawOval(8, 4, 16, 20, paint);
                lines(canvas, 4, 12, 20, 12);
                break;
            case CLOCK:
                canvas.drawCircle(12, 12, 8, paint);
                lines(canvas, 12, 7, 12, 12, 15, 14);
                break;
            case APP:
                canvas.drawRoundRect(5, 5, 19, 19, 3, 3, paint);
                break;
            case PLUS: plus(canvas, 7); break;
            case CHECK: lines(canvas, 5, 12.5f, 9.5f, 17, 19, 7.5f); break;
            case BACK: lines(canvas, 15, 5, 8, 12, 15, 19); break;
            case SETTINGS:
                canvas.drawCircle(12, 12, 3, paint);
                for (int i = 0; i < 8; i++) {
                    lines(canvas, 12, 2.8f, 12, 5.2f);
                    canvas.rotate(45, 12, 12);
                }
                break;
            case SEARCH:
                canvas.drawCircle(11, 11, 6, paint);
                lines(canvas, 16, 16, 20, 20);
                break;
            case GRIP:
                lines(canvas, 4, 8, 20, 8);
                lines(canvas, 4, 16, 20, 16);
                break;
            case CLOSE:
                lines(canvas, 6, 6, 18, 18);
                lines(canvas, 6, 18, 18, 6);
                break;
        }
        canvas.restore();
    }

    private void plus(Canvas canvas, int radius) {
        lines(canvas, 12 - radius, 12, 12 + radius, 12);
        lines(canvas, 12, 12 - radius, 12, 12 + radius);
    }

    private void lines(Canvas canvas, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        canvas.drawPath(path, paint);
    }
}
