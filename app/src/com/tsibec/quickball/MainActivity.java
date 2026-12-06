package com.tsibec.quickball;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MainActivity extends Activity {
    private BallPrefs prefs;
    private ShortcutStore store;
    private boolean visitedPower;
    private ScrollView scroll;
    private Ui.Toggle visibleToggle;

    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (values, key) -> {
        if (BallPrefs.VISIBLE.equals(key) && visibleToggle != null) visibleToggle.setChecked(prefs.visible());
    };

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        prefs = new BallPrefs(this);
        store = new ShortcutStore(this);
        visitedPower = savedState != null && savedState.getBoolean("visitedPower");
        applyRecentsVisibility();
    }

    @Override protected void onStart() {
        super.onStart();
        prefs.values.registerOnSharedPreferenceChangeListener(listener);
    }

    @Override protected void onResume() {
        super.onResume();
        applyRecentsVisibility();
        render();
    }

    private void applyRecentsVisibility() {
        ActivityManager am = getSystemService(ActivityManager.class);
        if (am == null) return;
        boolean exclude = prefs.hideRecents();
        for (ActivityManager.AppTask task : am.getAppTasks()) {
            task.setExcludeFromRecents(exclude);
        }
    }

    @Override protected void onStop() {
        prefs.values.unregisterOnSharedPreferenceChangeListener(listener);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("visitedPower", visitedPower);
    }

    private void render() {
        int previousScroll = scroll == null ? 0 : scroll.getScrollY();
        FrameLayout root = Ui.screen(this);
        LinearLayout content = Ui.column(this);
        Ui.pad(content, 0, 0, 0, 96);
        scroll = Ui.scroll(this, content);
        root.addView(scroll, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        addHeader(content);

        boolean accessibility = BallPrefs.accessibilityEnabled(this);
        boolean power = prefs.values.getBoolean(BallPrefs.POWER_DONE, false);
        boolean recents = prefs.hideRecents() || prefs.values.getBoolean(BallPrefs.RECENTS_DONE, false);
        int remaining = (accessibility ? 0 : 1) + (power ? 0 : 1) + (recents ? 0 : 1);
        if (remaining > 0) addGuide(content, accessibility, power, recents, remaining);

        Ui.section(content, "My Shortcuts");
        List<Shortcut> shortcuts;
        try {
            shortcuts = store.load();
        } catch (IOException e) {
            ShortcutStore.showReadError(this);
            shortcuts = Collections.emptyList();
        }
        addShortcuts(content, shortcuts);

        LinearLayout create = Ui.row(this);
        create.setGravity(Gravity.CENTER);
        create.setBackground(Ui.rounded(this, Ui.DAI, 25));
        create.addView(new IconView(this, IconView.Kind.PLUS, Ui.WHITE, 18),
                new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 24)));
        TextView label = Ui.bold(this, "New Shortcut", 16, Ui.WHITE);
        Ui.pad(label, 8, 0, 0, 0);
        create.addView(label);
        create.setContentDescription("New Shortcut");
        label.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Ui.click(create, 0x33FFFFFF, () -> edit(null));
        FrameLayout.LayoutParams button = new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 50), Gravity.BOTTOM);
        button.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 20));
        root.addView(create, button);
        ScrollView currentScroll = scroll;
        currentScroll.post(() -> currentScroll.scrollTo(0, previousScroll));
    }

    private void addHeader(LinearLayout content) {
        LinearLayout header = Ui.row(this);
        Ui.pad(header, 20, 16, 20, 6);
        TextView title = Ui.bold(this, "QuickBall", 28, Ui.INK);
        title.setAccessibilityHeading(true);
        header.addView(title, Ui.weight());
        IconView settings = new IconView(this, IconView.Kind.SETTINGS, Ui.INK, 22);
        settings.setContentDescription("Settings");
        Ui.click(settings, () -> launch(new Intent(this, SettingsActivity.class), "Unable to open QuickBall settings"));
        header.addView(settings, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        content.addView(header);

        LinearLayout visibility = Ui.toggleRow(this, "Show floating ball", prefs.visible(), 14, Ui.SUB, checked -> {
            if (checked != prefs.visible()) prefs.set(BallPrefs.VISIBLE, checked);
        });
        visibleToggle = (Ui.Toggle) visibility.getChildAt(1);
        Ui.add(content, visibility, 20, 2, 12);
    }

    private void addGuide(LinearLayout content, boolean accessibility, boolean power, boolean recents, int remaining) {
        LinearLayout guide = Ui.card(this);
        Ui.pad(guide, 16, 16, 16, 6);
        guide.addView(Ui.bold(this, "Complete " + remaining + " more step(s) to keep QuickBall running", 15, Ui.INK));
        addGuideRow(guide, accessibility, "Enable Accessibility",
                "If greyed out: App Info -> menu -> Allow restricted settings", "Enable",
                () -> openSettings(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Ui.line(guide, Ui.SEPARATOR);
        addGuideRow(guide, power, "Set Battery Saver to Unrestricted & enable Auto-start",
                "Prevents Android from killing the overlay while locked", visitedPower ? "Done" : "Configure", () -> {
                    if (visitedPower) {
                        prefs.set(BallPrefs.POWER_DONE, true);
                        render();
                    } else if (openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", getPackageName(), null)))) {
                        visitedPower = true;
                    }
                });
        if (!prefs.hideRecents()) {
            Ui.line(guide, Ui.SEPARATOR);
            addGuideRow(guide, recents, "Lock QuickBall in Recents", "Pull down the card and tap the lock icon", "How",
                    () -> new AlertDialog.Builder(this).setTitle("Lock QuickBall in Recents")
                            .setMessage("Open Recents, find the QuickBall card, pull it down, and tap the lock icon.")
                            .setNegativeButton("Later", null)
                            .setPositiveButton("Locked", (dialog, button) -> {
                                prefs.set(BallPrefs.RECENTS_DONE, true);
                                render();
                            }).show());
        }
        Ui.add(content, guide, 16, 0, 18);
    }

    private void addGuideRow(LinearLayout guide, boolean done, String title, String detail,
                             String label, Runnable action) {
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 0, 11, 0, 11);
        IconView mark = new IconView(this, IconView.Kind.CHECK, Ui.WHITE, done ? 12 : 0);
        mark.setBackground(done ? Ui.rounded(this, Shortcut.COLORS[2], 10)
                : Ui.outline(this, Ui.WHITE, 10, 0xFFB8C1CA));
        mark.setContentDescription(done ? "Completed" : "Pending");
        row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        LinearLayout description = Ui.column(this);
        Ui.pad(description, 12, 0, done ? 0 : 8, 0);
        description.addView(Ui.text(this, title, 14, done ? Ui.SUB : Ui.INK));
        if (!done) {
            TextView note = Ui.text(this, detail, 12, Ui.SUB);
            Ui.pad(note, 0, 3, 0, 0);
            description.addView(note);
        }
        row.addView(description, Ui.weight());
        if (!done) {
            TextView button = Ui.button(this, label, Ui.ACCENT, Ui.PALE, 14, action);
            button.setTextSize(13);
            Ui.pad(button, 12, 6, 12, 6);
            row.addView(button);
        }
        guide.addView(row);
    }

    private boolean openSettings(Intent intent) {
        return launch(intent, "Unable to open system settings");
    }

    private boolean launch(Intent intent, String error) {
        try {
            startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            Ui.toast(this, error);
            return false;
        }
    }

    private void addShortcuts(LinearLayout content, List<Shortcut> shortcuts) {
        LinearLayout group = Ui.card(this);
        renderShortcutRows(group, shortcuts);
        Ui.onReorder(group, (from, to) -> {
            List<Shortcut> order = new ArrayList<>(shortcuts);
            order.add(to, order.remove(from));
            try {
                store.write(order);
                shortcuts.clear();
                shortcuts.addAll(order);
                renderShortcutRows(group, shortcuts);
            } catch (IOException e) {
                Ui.toast(this, "Failed to save shortcut order");
            }
        });
        Ui.add(content, group, 16, 0, 0);
    }

    private void renderShortcutRows(LinearLayout group, List<Shortcut> shortcuts) {
        group.removeAllViews();
        if (shortcuts.isEmpty()) {
            TextView empty = Ui.centered(this, "No shortcuts yet", 14, Ui.SUB);
            Ui.pad(empty, 14, 16, 14, 16);
            group.addView(empty);
            return;
        }
        for (Shortcut shortcut : shortcuts) {
            LinearLayout row = Ui.row(this);
            Ui.pad(row, 14, 12, 14, 12);
            if (group.getChildCount() > 0) {
                android.graphics.drawable.LayerDrawable background = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(Ui.SEPARATOR),
                                new android.graphics.drawable.ColorDrawable(Ui.WHITE)});
                background.setLayerInset(1, 0, Ui.dp(this, 1), 0, 0);
                row.setBackground(background);
                Ui.pad(row, 14, 12, 14, 12);
            }
            row.addView(IconView.shortcut(this, shortcut, 38, 11, 22));
            LinearLayout labels = Ui.column(this);
            Ui.pad(labels, 12, 0, 8, 0);
            TextView name = Ui.bold(this, shortcut.name, 15.5f, Ui.INK);
            Ui.ellipsize(name);
            TextView summary = Ui.text(this, shortcut.summary(), 12.5f, Ui.SUB);
            Ui.ellipsize(summary);
            Ui.pad(summary, 0, 2, 0, 0);
            labels.addView(name);
            labels.addView(summary);
            row.addView(labels, Ui.weight());
            if (shortcut.doubleTap) {
                TextView badge = Ui.text(this, "2x", 11.5f, Ui.ACCENT);
                Ui.pad(badge, 6, 2, 6, 2);
                badge.setBackground(Ui.rounded(this, Ui.PALE, 6));
                row.addView(badge);
            }
            Ui.click(row, () -> edit(shortcut.id()));
            row.setOnLongClickListener(view -> {
                Ui.startDrag(row, row);
                return true;
            });
            group.addView(row);
        }
    }

    private void edit(String id) {
        Intent intent = new Intent(this, EditorActivity.class);
        if (id != null) intent.putExtra(EditorActivity.SHORTCUT_ID, id);
        launch(intent, "Unable to open shortcut editor");
    }
}
