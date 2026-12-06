package com.tsibec.quickball;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import java.util.Collections;

public final class AppPickerActivity extends Activity {
    static final String SHARE = "share";
    static final String PACKAGE = "packageName";
    private AppList appList;

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        boolean share = getIntent().getBooleanExtra(SHARE, false);
        String current = getIntent().getStringExtra(PACKAGE);
        LinearLayout page = Ui.page(this);
        page.addView(Ui.bar(this, share ? "Choose Share Target" : "Choose App to Open", this::finish));
        View footer = new View(this);
        footer.setMinimumHeight(Ui.dp(this, 16));
        appList = new AppList(page, null, footer, share ? AppCatalog.Mode.SHARE : AppCatalog.Mode.LAUNCH,
                current == null ? Collections.emptySet() : Collections.singleton(current),
                (packageName, checked) -> {
                    setResult(RESULT_OK, new Intent().putExtra(PACKAGE, packageName));
                    finish();
                });
    }

    @Override protected void onDestroy() {
        if (appList != null) appList.clear();
        super.onDestroy();
    }
}
