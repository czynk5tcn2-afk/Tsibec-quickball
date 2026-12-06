package com.tsibec.quickball;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private BallPrefs prefs;
    private AppList appList;

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        prefs = new BallPrefs(this);
        LinearLayout page = Ui.page(this);
        page.addView(Ui.bar(this, "Settings", this::finish));

        LinearLayout header = Ui.column(this);
        Ui.pad(header, 0, 4, 0, 0);
        Ui.section(header, "Floating Ball");
        LinearLayout options = Ui.card(this);
        Ui.pad(options, 16, 4, 16, 4);
        addToggle(options, "Dodge soft keyboard automatically", prefs.keyboard(), BallPrefs.KEYBOARD);
        Ui.line(options, Ui.SEPARATOR);
        addToggle(options, "Dim and tuck into edge after 3s idle", prefs.idle(), BallPrefs.IDLE);
        Ui.line(options, Ui.SEPARATOR);
        addToggle(options, "Hide from Recents (avoid accidental swipe)", prefs.hideRecents(), BallPrefs.HIDE_RECENTS);
        Ui.add(header, options, 16, 0, 18);
        Ui.section(header, "Hide floating ball in these apps");

        TextView footer = Ui.centered(this, "Version " + BuildConfigLite.VERSION, 13, Ui.SUB);
        Ui.pad(footer, 20, 16, 20, 20);

        appList = new AppList(page, header, footer, AppCatalog.Mode.HIDE, prefs.hiddenApps(),
                (packageName, checked) -> {
                    prefs.setHidden(packageName, checked);
                    appList.setSelected(prefs.hiddenApps());
                });
    }

    @Override protected void onDestroy() {
        if (appList != null) appList.clear();
        super.onDestroy();
    }

    private void addToggle(LinearLayout options, String title, boolean checked, String key) {
        LinearLayout toggle = Ui.toggleRow(this, title, checked, 14.5f, Ui.INK, value -> prefs.set(key, value));
        Ui.pad(toggle, 0, 6, 0, 6);
        options.addView(toggle);
    }
}
