package com.tsibec.quickball;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Consumer;

final class Ui {
    static final int INK = 0xFF1D232A;
    static final int DAI = 0xFF2F3843;
    static final int MOON = 0xFFEEF2F5;
    static final int SUB = 0xFF67717C;
    static final int LINE = 0xFFDCE2E8;
    static final int SEPARATOR = 0xFFEEF1F4;
    static final int ACCENT = 0xFF3F7590;
    static final int PALE = 0xFFE6EFF4;
    static final int WHITE = Color.WHITE;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Ui() {}

    static int dp(Context context, float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    static LinearLayout column(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    static LinearLayout row(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    static FrameLayout screen(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(MOON);
        root.setFocusableInTouchMode(true);
        activity.setContentView(root);
        root.requestFocus();
        return root;
    }

    static LinearLayout page(Activity activity) {
        LinearLayout page = column(activity);
        screen(activity).addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
        return page;
    }

    static TextView text(Context context, CharSequence value, float size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    static TextView bold(Context context, CharSequence value, float size, int color) {
        TextView view = text(context, value, size, color);
        medium(view);
        return view;
    }

    static void medium(TextView view) {
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    static void ellipsize(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }

    static TextView centered(Context context, CharSequence value, float size, int color) {
        TextView view = text(context, value, size, color);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, WRAP, 1); }

    static GradientDrawable rounded(Context context, int color, float radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        return background;
    }

    static GradientDrawable outline(Context context, int color, float radius, int stroke) {
        GradientDrawable background = rounded(context, color, radius);
        background.setStroke(dp(context, 1.5f), stroke);
        return background;
    }

    static void pad(View view, int left, int top, int right, int bottom) {
        Context context = view.getContext();
        view.setPadding(dp(context, left), dp(context, top), dp(context, right), dp(context, bottom));
    }

    static void add(LinearLayout parent, View view, int side, int top, int bottom) {
        Context context = parent.getContext();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.setMargins(dp(context, side), dp(context, top), dp(context, side), dp(context, bottom));
        parent.addView(view, params);
    }

    static void line(LinearLayout parent, int color) {
        View divider = new View(parent.getContext());
        divider.setBackgroundColor(color);
        parent.addView(divider, new LinearLayout.LayoutParams(MATCH, dp(parent.getContext(), 1)));
    }

    static void section(LinearLayout parent, String text) {
        add(parent, text(parent.getContext(), text, 13, SUB), 20, 0, 8);
    }

    static LinearLayout card(Context context) {
        LinearLayout card = column(context);
        card.setBackground(rounded(context, WHITE, 16));
        card.setClipToOutline(true);
        return card;
    }

    static ScrollView scroll(Context context, LinearLayout content) {
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        return scroll;
    }

    static void scrollInPage(LinearLayout page, ScrollView scroll) {
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
    }

    static void click(View view, Runnable action) {
        click(view, 0x143F7590, action);
    }

    static void click(View view, int ripple, Runnable action) {
        view.setForeground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                rounded(view.getContext(), WHITE, 10)));
        view.setFocusable(true);
        view.setOnClickListener(clicked -> action.run());
    }

    static TextView button(Context context, String label, int textColor, int background,
                           float radius, Runnable action) {
        TextView view = centered(context, label, 15, textColor);
        medium(view);
        view.setBackground(rounded(context, background, radius));
        pad(view, 12, 8, 12, 8);
        click(view, textColor == WHITE ? 0x33FFFFFF : 0x143F7590, action);
        return view;
    }

    static LinearLayout bar(Activity activity, String title, Runnable back) {
        LinearLayout bar = row(activity);
        pad(bar, 12, 0, 12, 0);
        bar.setMinimumHeight(dp(activity, 52));
        IconView icon = new IconView(activity, IconView.Kind.BACK, INK, 22);
        icon.setContentDescription("Back");
        click(icon, back);
        bar.addView(icon, new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 44)));
        TextView heading = bold(activity, title, 16, INK);
        heading.setAccessibilityHeading(true);
        bar.addView(heading, weight());
        return bar;
    }

    static EditText edit(Context context, String value, String hint, float size, int inputType,
                         boolean singleLine, Consumer<String> onChange) {
        EditText edit = new EditText(context);
        edit.setBackground(null);
        edit.setTextSize(size);
        edit.setTextColor(INK);
        edit.setHintTextColor(SUB);
        edit.setSingleLine(singleLine);
        edit.setInputType(inputType);
        edit.setText(value);
        edit.setHint(hint);
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                onChange.accept(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        return edit;
    }

    static LinearLayout toggleRow(Context context, String label, boolean checked, float size,
                                  int color, Consumer<Boolean> onChange) {
        LinearLayout row = row(context);
        TextView text = text(context, label, size, color);
        row.addView(text, weight());
        LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(dp(context, 44), dp(context, 36));
        sizeParams.leftMargin = dp(context, 12);
        Toggle toggle = new Toggle(context);
        toggle.setContentDescription(label);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((button, value) -> onChange.accept(value));
        row.addView(toggle, sizeParams);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setOnClickListener(view -> toggle.performClick());
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return row;
    }

    static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    static void startDrag(View grip, View item) {
        grip.startDragAndDrop(ClipData.newPlainText("", ""), new View.DragShadowBuilder(item), item, 0);
    }

    interface Move { void apply(int from, int to); }

    static void onReorder(LinearLayout group, Move move) {
        group.setOnDragListener((view, event) -> {
            Object object = event.getLocalState();
            if (!(object instanceof View) || ((View) object).getParent() != group) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    ((View) object).setAlpha(.45f);
                    return true;
                case DragEvent.ACTION_DROP:
                    int from = group.indexOfChild((View) object);
                    int to = group.getChildCount() - 1;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        if (event.getY() < group.getChildAt(i).getBottom()) {
                            to = i;
                            break;
                        }
                    }
                    ((View) object).setAlpha(1f);
                    if (from != to) move.apply(from, to);
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:
                    ((View) object).setAlpha(1f);
                    return true;
                default:
                    return true;
            }
        });
    }

    static void backCallback(Activity activity, Runnable action) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, action::run);
        }
    }

    static final class Toggle extends CompoundButton {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Toggle(Context context) {
            super(context);
            setButtonDrawable(null);
            setBackground(null);
            setFocusable(true);
            setClickable(true);
        }

        @Override public CharSequence getAccessibilityClassName() {
            return android.widget.Switch.class.getName();
        }

        // CompoundButton only redraws its drawables on state change; this toggle paints itself.
        @Override public void setChecked(boolean checked) {
            super.setChecked(checked);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            Context context = getContext();
            float left = (getWidth() - dp(context, 44)) / 2f;
            float top = (getHeight() - dp(context, 26)) / 2f;
            float right = left + dp(context, 44);
            float bottom = top + dp(context, 26);
            float radius = (bottom - top) / 2;
            paint.setColor(isChecked() ? ACCENT : 0xFFC9D0D7);
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);
            paint.setColor(WHITE);
            canvas.drawCircle(isChecked() ? right - radius : left + radius,
                    top + radius, dp(context, 10), paint);
        }
    }
}
