package com.tsibec.quickball;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.IntConsumer;

public final class EditorActivity extends Activity {
    static final String SHORTCUT_ID = "id";
    private static final int PICK_APP = 1;
    private static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
    private static final int DECIMAL = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;

    private ShortcutStore store;
    private Shortcut draft;
    private String baseline;
    private boolean existing;
    private int picking = -1;
    private final Map<Shortcut.Step, String> waitValues = new IdentityHashMap<>();
    private LinearLayout nameBox;
    private LinearLayout palette;
    private LinearLayout steps;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new ShortcutStore(this);
        try {
            if (state == null) {
                String id = getIntent().getStringExtra(SHORTCUT_ID);
                draft = id == null ? new Shortcut() : store.find(id);
                existing = id != null;
                if (draft == null) {
                    Ui.toast(this, "Shortcut not found");
                    finish();
                    return;
                }
                baseline = draft.snapshot();
            } else {
                draft = new Shortcut(new JSONObject(state.getString("draft")));
                baseline = state.getString("baseline");
                existing = state.getBoolean("existing");
                picking = state.getInt("picking", -1);
                ArrayList<String> waits = state.getStringArrayList("waits");
                if (waits != null) {
                    for (int i = 0; i < draft.steps.size(); i++) {
                        if (waits.get(i) != null) waitValues.put(draft.steps.get(i), waits.get(i));
                    }
                }
            }
        } catch (IOException | JSONException e) {
            ShortcutStore.showReadError(this);
            finish();
            return;
        }
        Ui.backCallback(this, this::confirmBack);
        render(state == null ? 0 : state.getInt("scroll"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (draft == null) return;
        state.putString("draft", draft.snapshot());
        state.putString("baseline", baseline);
        state.putBoolean("existing", existing);
        state.putInt("picking", picking);
        state.putInt("scroll", scroll.getScrollY());
        ArrayList<String> waits = new ArrayList<>();
        for (Shortcut.Step step : draft.steps) waits.add(waitValues.get(step));
        state.putStringArrayList("waits", waits);
    }

    private void render(int previousScroll) {
        LinearLayout page = Ui.page(this);
        LinearLayout bar = Ui.bar(this, "Edit Shortcut", this::confirmBack);
        bar.addView(Ui.button(this, "Save", Ui.ACCENT, Color.TRANSPARENT, 10, this::save));
        page.addView(bar);

        LinearLayout content = Ui.column(this);
        Ui.pad(content, 0, 0, 0, 16);
        scroll = Ui.scroll(this, content);
        Ui.scrollInPage(page, scroll);

        nameBox = Ui.row(this);
        Ui.pad(nameBox, 16, 14, 16, 14);
        nameBox.setBackground(Ui.rounded(this, Ui.WHITE, 16));
        nameBox.addView(IconView.shortcut(this, draft, 44, 13, 22));
        EditText name = Ui.edit(this, draft.name, "Shortcut name", 19, TEXT, true, value -> draft.name = value);
        Ui.medium(name);
        Ui.pad(name, 14, 0, 0, 0);
        nameBox.addView(name, Ui.weight());
        Ui.add(content, nameBox, 16, 4, 8);

        palette = Ui.row(this);
        renderPalette();
        Ui.add(content, palette, 16, 0, 12);
        Ui.section(content, "Steps");
        steps = Ui.column(this);
        Ui.add(content, steps, 16, 0, 12);
        renderSteps();
        Ui.onReorder(steps, (from, to) -> {
            draft.steps.add(to, draft.steps.remove(from));
            refreshSteps();
        });
        addStepButton(content);
        addTriggers(content);

        if (existing) {
            TextView delete = Ui.button(this, "Delete Shortcut", Shortcut.COLORS[0], Color.TRANSPARENT, 12, this::delete);
            Ui.add(content, delete, 16, 12, 0);
        }

        TextView run = Ui.button(this, "Test Run", Ui.DAI, Ui.MOON, 24, this::run);
        run.setTextSize(15.5f);
        run.setMinimumHeight(Ui.dp(this, 46));
        run.setBackground(Ui.outline(this, Ui.MOON, 24, Ui.DAI));
        Ui.add(page, run, 16, 6, 16);
        scroll.post(() -> scroll.scrollTo(0, previousScroll));
    }

    private void renderPalette() {
        palette.removeAllViews();
        for (int i = 0; i < Shortcut.COLORS.length; i++) {
            int color = Shortcut.COLORS[i];
            boolean selected = color == draft.color;
            FrameLayout swatch = new FrameLayout(this);
            swatch.setContentDescription(Shortcut.COLOR_NAMES[i]);
            swatch.setSelected(selected);
            if (selected) {
                View ring = new View(this);
                ring.setBackground(Ui.outline(this, Ui.MOON, 16, Ui.INK));
                swatch.addView(ring, new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30), Gravity.CENTER));
            }
            View dot = new View(this);
            dot.setBackground(Ui.rounded(this, color, 11));
            swatch.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
            Ui.click(swatch, () -> {
                draft.color = color;
                renderPalette();
                refreshNameIcon();
            });
            palette.addView(swatch, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 44)));
        }
    }

    private void refreshNameIcon() {
        nameBox.removeViewAt(0);
        nameBox.addView(IconView.shortcut(this, draft, 44, 13, 22), 0);
    }

    private void refreshSteps() {
        renderSteps();
        refreshNameIcon();
    }

    private void renderSteps() {
        steps.removeAllViews();
        for (int i = 0; i < draft.steps.size(); i++) {
            Shortcut.Step step = draft.steps.get(i);
            LinearLayout item = Ui.column(this);
            if (i > 0) {
                View link = new View(this);
                link.setBackgroundColor(0xFFC9D1D8);
                LinearLayout.LayoutParams connector = new LinearLayout.LayoutParams(Ui.dp(this, 2), Ui.dp(this, 12));
                connector.leftMargin = Ui.dp(this, 28);
                item.addView(link, connector);
            }
            LinearLayout card = Ui.card(this);
            Ui.pad(card, 16, 10, 12, 13);
            item.addView(card, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            addStepHeader(item, card, step, i);
            addStepOptions(card, step);
            steps.addView(item, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        }
    }

    private void addStepHeader(LinearLayout item, LinearLayout card, Shortcut.Step step, int position) {
        LinearLayout header = Ui.row(this);
        TextView number = Ui.centered(this, Integer.toString(position + 1), 13, Ui.INK);
        Ui.medium(number);
        number.setBackground(Ui.rounded(this, Ui.MOON, 13));
        header.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        TextView title = Ui.bold(this, step.type.label, 15.5f, Ui.INK);
        Ui.pad(title, 10, 0, 0, 0);
        header.addView(title, Ui.weight());

        IconView delete = new IconView(this, IconView.Kind.CLOSE, Ui.SUB, 16);
        delete.setContentDescription("Delete step " + (position + 1));
        Ui.click(delete, () -> {
            draft.steps.remove(step);
            waitValues.remove(step);
            refreshSteps();
        });
        header.addView(delete, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 40)));

        IconView grip = new IconView(this, IconView.Kind.GRIP, 0xFFC4CCD3, 18);
        grip.setContentDescription("Reorder step " + (position + 1));
        grip.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) Ui.startDrag(grip, item);
            return true;
        });
        header.addView(grip, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 40)));
        card.addView(header);
    }

    private void addStepOptions(LinearLayout card, Shortcut.Step step) {
        switch (step.type) {
            case SHOT:
                addOption(card, Ui.toggleRow(this, "Hide floating ball while capturing", step.hideBall, 14, Ui.INK,
                        checked -> step.hideBall = checked), 4);
                addOption(card, Ui.text(this, "Image quality (WebP)", 12, Ui.SUB), 6);
                Shortcut.ShotQuality[] qualities = Shortcut.ShotQuality.values();
                String[] qualityLabels = new String[qualities.length];
                for (int i = 0; i < qualities.length; i++) qualityLabels[i] = qualities[i].detail;
                addChoice(card, qualityLabels, step.quality.ordinal(), selected -> {
                    step.quality = qualities[selected];
                    refreshNameIcon();
                });
                break;
            case GEMINI:
                addField(card, "Prompt text", step.text, "Optional",
                        TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, false, value -> step.text = value);
                addOption(card, Ui.toggleRow(this, "Auto-tap Send", step.autoSend, 14, Ui.INK, checked -> {
                    step.autoSend = checked;
                    refreshNameIcon();
                }), 4);
                addOption(card, Ui.text(this, "When off, attaches the image in Gemini so you can type first.", 12, Ui.SUB), 2);
                break;
            case APP:
            case SHARE:
                String label = step.packageName.isEmpty()
                        ? (step.type == Shortcut.Type.SHARE ? "System Share Sheet" : "Choose App")
                        : AppCatalog.label(this, step.packageName);
                TextView app = Ui.button(this, label, Ui.ACCENT, Ui.MOON, 10, () -> pickApp(step));
                app.setGravity(Gravity.CENTER_VERTICAL);
                app.setMinHeight(Ui.dp(this, 42));
                addOption(card, app, 6);
                break;
            case URL:
                addField(card, "URL", step.url, "https://", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                        true, value -> step.url = value);
                break;
            case SYSTEM:
                Shortcut.SystemAction[] actions = Shortcut.SystemAction.values();
                String[] actionLabels = new String[actions.length];
                for (int i = 0; i < actions.length; i++) actionLabels[i] = actions[i].label;
                addChoice(card, actionLabels, step.system.ordinal(), selected -> {
                    step.system = actions[selected];
                    refreshNameIcon();
                });
                break;
            case TORCH:
                Shortcut.Torch[] modes = Shortcut.Torch.values();
                String[] modeLabels = new String[modes.length];
                for (int i = 0; i < modes.length; i++) modeLabels[i] = modes[i].label;
                addChoice(card, modeLabels, step.torch.ordinal(), selected -> step.torch = modes[selected]);
                break;
            case WAIT:
                addField(card, "Seconds (0.5-10)", waitValues.getOrDefault(step, step.secondsLabel()), "1",
                        DECIMAL, true, value -> {
                            String normalized = value.trim().replace(',', '.');
                            try {
                                double seconds = Double.parseDouble(normalized);
                                if (seconds >= .5 && seconds <= 10) {
                                    step.seconds = seconds;
                                    waitValues.remove(step);
                                    return;
                                }
                            } catch (NumberFormatException ignored) {
                                // Keep incomplete input so the user can continue editing.
                            }
                            waitValues.put(step, value);
                        });
                break;
        }
    }

    private void addChoice(LinearLayout card, String[] values, int initial, IntConsumer choose) {
        Spinner spinner = new Spinner(this, Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(initial, false);
        spinner.setMinimumHeight(Ui.dp(this, 40));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                choose.accept(position);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        addOption(card, spinner, 4);
    }

    private void addField(LinearLayout card, String label, String value, String hint, int type,
                          boolean singleLine, java.util.function.Consumer<String> change) {
        LinearLayout field = Ui.column(this);
        field.setBackground(Ui.rounded(this, Ui.MOON, 10));
        Ui.pad(field, 12, 8, 12, 8);
        TextView title = Ui.text(this, label, 12, Ui.SUB);
        field.addView(title);
        EditText edit = Ui.edit(this, value, hint, 14, type, singleLine, change);
        edit.setId(View.generateViewId());
        title.setLabelFor(edit.getId());
        Ui.pad(edit, 0, 4, 0, 0);
        field.addView(edit, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        addOption(card, field, 6);
    }

    private void addOption(LinearLayout card, View option, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        params.leftMargin = Ui.dp(this, 36);
        params.topMargin = Ui.dp(this, top);
        card.addView(option, params);
    }

    private void addStepButton(LinearLayout content) {
        LinearLayout button = Ui.row(this);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(Ui.dp(this, 46));
        GradientDrawable border = Ui.rounded(this, Color.TRANSPARENT, 14);
        border.setStroke(Ui.dp(this, 1.5f), 0xFFB8C2CB, Ui.dp(this, 5), Ui.dp(this, 4));
        button.setBackground(border);
        button.addView(new IconView(this, IconView.Kind.PLUS, Ui.SUB, 16),
                new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 24)));
        TextView label = Ui.text(this, "Add Step", 15, Ui.SUB);
        Ui.pad(label, 6, 0, 0, 0);
        button.addView(label);
        button.setContentDescription("Add Step");
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Ui.click(button, () -> {
            Shortcut.Type[] types = Shortcut.Type.values();
            String[] names = new String[types.length];
            for (int i = 0; i < names.length; i++) names[i] = types[i].label;
            new AlertDialog.Builder(this).setTitle("Add Step").setItems(names, (dialog, index) -> {
                draft.steps.add(new Shortcut.Step(types[index]));
                refreshSteps();
                scroll.post(() -> scroll.smoothScrollTo(0, button.getBottom() - scroll.getHeight() + Ui.dp(this, 16)));
            }).show();
        });
        Ui.add(content, button, 16, 0, 0);
    }

    private void addTriggers(LinearLayout content) {
        LinearLayout triggers = Ui.card(this);
        Ui.pad(triggers, 16, 4, 16, 4);
        LinearLayout panel = Ui.toggleRow(this, "Show in panel", draft.inPanel, 14.5f,
                Ui.INK, checked -> draft.inPanel = checked);
        Ui.pad(panel, 0, 6, 0, 6);
        triggers.addView(panel);
        Ui.line(triggers, Ui.SEPARATOR);
        LinearLayout doubleTap = Ui.toggleRow(this, "Run on ball double-tap", draft.doubleTap, 14.5f,
                Ui.INK, checked -> draft.doubleTap = checked);
        Ui.pad(doubleTap, 0, 6, 0, 6);
        triggers.addView(doubleTap);
        Ui.add(content, triggers, 16, 14, 0);
    }

    private void pickApp(Shortcut.Step step) {
        picking = draft.steps.indexOf(step);
        try {
            startActivityForResult(new Intent(this, AppPickerActivity.class)
                    .putExtra(AppPickerActivity.SHARE, step.type == Shortcut.Type.SHARE)
                    .putExtra(AppPickerActivity.PACKAGE, step.packageName), PICK_APP);
        } catch (RuntimeException e) {
            picking = -1;
            Ui.toast(this, "Unable to open app picker");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_APP || draft == null) return;
        if (result == RESULT_OK && data != null && picking >= 0 && picking < draft.steps.size()) {
            String packageName = data.getStringExtra(AppPickerActivity.PACKAGE);
            if (packageName != null) {
                draft.steps.get(picking).packageName = packageName;
                refreshSteps();
            }
        }
        picking = -1;
    }

    private boolean validSteps() {
        if (draft.steps.isEmpty()) {
            Ui.toast(this, "Please add at least one step");
            return false;
        }
        for (int i = 0; i < draft.steps.size(); i++) {
            Shortcut.Step step = draft.steps.get(i);
            String issue = null;
            if (step.type == Shortcut.Type.WAIT && waitValues.containsKey(step)) issue = "Wait duration must be 0.5-10 seconds";
            if (step.type == Shortcut.Type.APP && step.packageName.isEmpty()) issue = "Please choose an app";
            if (step.type == Shortcut.Type.URL) {
                try {
                    ShortcutRunner.requireUrl(step.url);
                } catch (IllegalArgumentException e) {
                    issue = e.getMessage();
                }
            }
            if (issue != null) {
                Ui.toast(this, "Step " + (i + 1) + ": " + issue);
                return false;
            }
        }
        return true;
    }

    private void save() {
        String name = draft.name.trim();
        if (name.isEmpty()) {
            Ui.toast(this, "Please enter a shortcut name");
            return;
        }
        if (!validSteps()) return;
        draft.name = name;
        try {
            store.save(draft);
            finish();
        } catch (IOException e) {
            Ui.toast(this, "Failed to save shortcut");
        }
    }

    private void run() {
        BallService service = BallService.connected();
        if (service == null) {
            Ui.toast(this, "Please enable QuickBall Accessibility service first");
            return;
        }
        if (validSteps()) service.run(draft);
    }

    private void delete() {
        new AlertDialog.Builder(this).setTitle("Delete this shortcut?")
                .setMessage(draft.name).setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, button) -> {
                    try {
                        store.delete(draft.id());
                        finish();
                    } catch (IOException e) {
                        Ui.toast(this, "Failed to delete shortcut");
                    }
                }).show();
    }

    private void confirmBack() {
        if (draft == null || (waitValues.isEmpty() && draft.snapshot().equals(baseline))) {
            finish();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Discard changes?")
                .setNegativeButton("Keep Editing", null)
                .setPositiveButton("Discard", (dialog, button) -> finish()).show();
    }

    @Override public void onBackPressed() { confirmBack(); }
}
