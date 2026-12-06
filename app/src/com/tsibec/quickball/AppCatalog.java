package com.tsibec.quickball;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class AppCatalog {
    enum Mode { LAUNCH, SHARE, HIDE }

    static final class App {
        final String packageName;
        final String name;
        final ResolveInfo activity;

        App(String packageName, String name, ResolveInfo activity) {
            this.packageName = packageName;
            this.name = name;
            this.activity = activity;
        }

        Drawable icon(PackageManager manager) {
            return activity == null ? manager.getDefaultActivityIcon() : activity.loadIcon(manager);
        }

        boolean matches(String filter) {
            return name.toLowerCase(Locale.ROOT).contains(filter)
                    || packageName.toLowerCase(Locale.ROOT).contains(filter);
        }
    }

    static Intent imageIntent() { return new Intent(Intent.ACTION_SEND).setType("image/webp"); }

    static List<App> load(Context context, Mode mode, Set<String> includedPackages) {
        PackageManager manager = context.getPackageManager();
        Intent intent = mode == Mode.SHARE ? imageIntent()
                : new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        int flags = mode == Mode.SHARE ? PackageManager.MATCH_DEFAULT_ONLY : 0;
        Map<String, App> apps = new LinkedHashMap<>();
        for (ResolveInfo info : manager.queryIntentActivities(intent, flags)) {
            String packageName = info.activityInfo.packageName;
            if (packageName.equals(context.getPackageName()) || apps.containsKey(packageName)) continue;
            String label = info.activityInfo.applicationInfo.loadLabel(manager).toString();
            apps.put(packageName, new App(packageName, label, info));
        }
        for (String packageName : includedPackages) {
            apps.putIfAbsent(packageName, new App(packageName, label(context, packageName), null));
        }
        List<App> result = new ArrayList<>(apps.values());
        Collator collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
        result.sort((a, b) -> collator.compare(a.name, b.name));
        return result;
    }

    static String label(Context context, String packageName) {
        PackageManager manager = context.getPackageManager();
        try {
            return manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }
}
