package com.tsibec.quickball;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public final class BallService extends AccessibilityService {
    private static final String SYSTEM_UI = "com.android.systemui";
    private static BallService instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable windowWork = this::processEvents;
    private BallPrefs prefs;
    private BallOverlay overlay;
    private GeminiSender gemini;
    private ShortcutRunner runner;
    private Set<String> hidden;
    private String foreground;
    private String statePackage;
    private boolean eventPending;
    private boolean capturing;

    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged = (values, key) -> {
        if (BallPrefs.VISIBLE.equals(key)) {
            updateEventTypes();
            refreshWindows();
            BallTileService.requestRefresh(this);
        } else if (BallPrefs.HIDDEN_APPS.equals(key)) {
            hidden = prefs.hiddenApps();
            updateEventTypes();
            refreshWindows();
        } else if (BallPrefs.KEYBOARD.equals(key)) {
            refreshWindows();
        } else if (BallPrefs.IDLE.equals(key)) {
            overlay.idleSettingChanged();
        }
    };

    static BallService connected() { return instance; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        if (instance == this) return;
        prefs = new BallPrefs(this);
        hidden = prefs.hiddenApps();
        overlay = new BallOverlay(this, prefs, main);
        gemini = new GeminiSender(this, main);
        runner = new ShortcutRunner(this, main, gemini);
        reloadShortcuts();
        prefs.values.registerOnSharedPreferenceChangeListener(settingsChanged);
        instance = this;
        updateEventTypes();
        refreshWindows();
        BallTileService.requestRefresh(this);
    }

    void reloadShortcuts() {
        if (overlay == null) return;
        try {
            overlay.setShortcuts(new ShortcutStore(this).load());
        } catch (IOException e) {
            ShortcutStore.showReadError(this);
        }
    }

    void run(Shortcut shortcut) {
        if (runner != null) runner.run(shortcut);
    }

    void openHome() {
        try {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (RuntimeException e) {
            Ui.toast(this, "Unable to open QuickBall home");
        }
    }

    void updateEventTypes() {
        if (gemini == null || hidden == null) return;
        int types = listensToWindows() ? AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0;
        if (prefs.visible() && !hidden.isEmpty()) types |= AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        if (gemini.waiting()) types |= AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        if (types == 0) {
            main.removeCallbacks(windowWork);
            eventPending = false;
            statePackage = null;
        }
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.eventTypes != types) {
            info.eventTypes = types;
            setServiceInfo(info);
        }
    }

    private boolean listensToWindows() {
        return prefs.visible() || gemini.waiting();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (instance != this || !listensToWindows()) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        if (prefs.visible() && !hidden.isEmpty() && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence source = event.getPackageName();
            if (source != null && !ignoreForeground(source.toString())) statePackage = source.toString();
        }
        gemini.acceptEvent(event);
        scheduleEvents();
    }

    private void scheduleEvents() {
        if (eventPending || !listensToWindows()) return;
        eventPending = true;
        main.postDelayed(windowWork, gemini.waiting() ? 30 : 100);
    }

    private void processEvents() {
        eventPending = false;
        if (instance != this || !listensToWindows()) return;
        refreshWindows();
        gemini.inspect();
    }

    private void refreshWindows() {
        if (!prefs.visible()) {
            foreground = null;
            statePackage = null;
            refreshVisibility();
            return;
        }
        Rect keyboard = new Rect();
        if (prefs.keyboard() || !hidden.isEmpty()) {
            List<AccessibilityWindowInfo> windows = getWindows();
            try {
                if (prefs.keyboard()) {
                    for (AccessibilityWindowInfo window : windows) {
                        if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                            window.getBoundsInScreen(keyboard);
                            if (!keyboard.isEmpty()) break;
                        }
                    }
                }
                if (!hidden.isEmpty()) {
                    AccessibilityWindowInfo application = focusedApplication(windows, false);
                    AccessibilityNodeInfo root = application == null ? null : application.getRoot();
                    if (root == null) {
                        if (statePackage != null) foreground = statePackage;
                    } else {
                        try {
                            CharSequence value = root.getPackageName();
                            if (value != null) foreground = value.toString();
                            else if (statePackage != null) foreground = statePackage;
                        } finally {
                            root.recycle();
                        }
                    }
                } else {
                    foreground = null;
                }
            } finally {
                releaseWindows(windows);
            }
        } else {
            foreground = null;
        }
        statePackage = null;
        overlay.setKeyboard(keyboard);
        refreshVisibility();
    }

    private boolean ignoreForeground(String packageName) {
        if (getPackageName().equals(packageName) || SYSTEM_UI.equals(packageName)) return true;
        String setting = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        ComponentName ime = setting == null ? null : ComponentName.unflattenFromString(setting);
        return ime != null && ime.getPackageName().equals(packageName);
    }

    private static AccessibilityWindowInfo focusedApplication(List<AccessibilityWindowInfo> windows, boolean forClick) {
        AccessibilityWindowInfo focused = null;
        AccessibilityWindowInfo active = null;
        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                if (window.isFocused()) focused = window;
                if (window.isActive()) active = window;
            } else if (forClick && window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && window.isFocused()) {
                return null;
            }
        }
        return focused == null ? active : focused;
    }

    AccessibilityNodeInfo activeApplicationRoot() {
        List<AccessibilityWindowInfo> windows = getWindows();
        try {
            if (windows.isEmpty()) return getRootInActiveWindow();
            AccessibilityWindowInfo application = focusedApplication(windows, true);
            return application == null ? null : application.getRoot();
        } finally {
            releaseWindows(windows);
        }
    }

    void visitApplicationRoots(Set<String> packages, Consumer<AccessibilityNodeInfo> visitor) {
        List<AccessibilityWindowInfo> windows = getWindows();
        try {
            if (windows.isEmpty()) {
                visitRoot(getRootInActiveWindow(), packages, visitor);
                return;
            }
            for (AccessibilityWindowInfo window : windows) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                visitRoot(window.getRoot(), packages, visitor);
            }
        } finally {
            releaseWindows(windows);
        }
    }

    private static void visitRoot(AccessibilityNodeInfo root, Set<String> packages,
                                  Consumer<AccessibilityNodeInfo> visitor) {
        if (root == null) return;
        CharSequence value = root.getPackageName();
        if (value != null && packages.contains(value.toString())) visitor.accept(root);
        else root.recycle();
    }

    private static void releaseWindows(List<AccessibilityWindowInfo> windows) {
        for (AccessibilityWindowInfo window : windows) window.recycle();
    }

    private void refreshVisibility() {
        overlay.setVisible(prefs.visible() && !capturing && !hidden.contains(foreground));
    }

    void setCapturing(boolean capturing) {
        this.capturing = capturing;
        refreshVisibility();
    }

    boolean clearScreenshotFeedback() { return overlay.clearFeedback(); }

    void showScreenshotFeedback(Bitmap preview, boolean toGemini) {
        overlay.showFeedback(preview, toGemini);
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (instance == this) {
            overlay.refreshGeometry();
            scheduleEvents();
        }
    }

    @Override public void onInterrupt() {
        Log.d("QB", "Accessibility feedback interrupted");
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (instance != this) return;
        instance = null;
        prefs.values.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        runner.close();
        overlay.close();
        main.removeCallbacksAndMessages(null);
        runner = null;
        overlay = null;
        gemini = null;
        eventPending = false;
        capturing = false;
        foreground = null;
        statePackage = null;
        BallTileService.requestRefresh(this);
    }
}
