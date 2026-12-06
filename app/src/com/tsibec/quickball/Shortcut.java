package com.tsibec.quickball;

import android.accessibilityservice.AccessibilityService;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class Shortcut {
    enum Type {
        SHOT("Screenshot"), GEMINI("Send to Gemini"), SHARE("Share Image"),
        APP("Open App"), URL("Open URL"), SYSTEM("System Action"), TORCH("Flashlight"), WAIT("Wait");

        final String label;
        Type(String label) { this.label = label; }
    }

    enum SystemAction {
        BACK("Back", AccessibilityService.GLOBAL_ACTION_BACK),
        HOME("Home", AccessibilityService.GLOBAL_ACTION_HOME),
        RECENTS("Recents", AccessibilityService.GLOBAL_ACTION_RECENTS),
        NOTIFICATIONS("Notifications", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
        QUICK_SETTINGS("Quick Settings", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
        LOCK("Lock Screen", AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN),
        SCREENSHOT("System Screenshot", AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);

        final String label;
        final int action;
        SystemAction(String label, int action) { this.label = label; this.action = action; }
    }

    enum Torch {
        TOGGLE("Toggle"), ON("Turn On"), OFF("Turn Off");

        final String label;
        Torch(String label) { this.label = label; }
    }

    enum ShotQuality {
        FAST("Fast", "Fast (1000px · Default)", 1000, 85),
        BALANCED("Balanced", "Balanced (1600px)", 1600, 85),
        HIGH("High", "High (Original)", 0, 92);

        final String label;
        final String detail;
        final int maxSide;
        final int quality;

        ShotQuality(String label, String detail, int maxSide, int quality) {
            this.label = label;
            this.detail = detail;
            this.maxSide = maxSide;
            this.quality = quality;
        }
    }

    static final class Step {
        final Type type;
        boolean hideBall = true;
        ShotQuality quality = ShotQuality.FAST;
        boolean autoSend;
        String text = "";
        String packageName = "";
        String url = "";
        SystemAction system = SystemAction.BACK;
        Torch torch = Torch.TOGGLE;
        double seconds = 1;

        Step(Type type) { this.type = type; }

        Step(JSONObject json) throws JSONException {
            this(readEnum(Type.class, json.getString("type")));
            hideBall = json.optBoolean("hideBall", true);
            if (json.has("quality")) quality = readEnum(ShotQuality.class, json.getString("quality"));
            autoSend = json.optBoolean("autoSend");
            text = json.optString("text");
            packageName = json.optString("packageName");
            url = json.optString("url");
            if (json.has("system")) system = readEnum(SystemAction.class, json.getString("system"));
            if (json.has("torch")) torch = readEnum(Torch.class, json.getString("torch"));
            seconds = json.optDouble("seconds", 1);
        }

        JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject().put("type", type.name());
            switch (type) {
                case SHOT: return json.put("hideBall", hideBall).put("quality", quality.name());
                case GEMINI: return json.put("text", text).put("autoSend", autoSend);
                case SHARE:
                case APP: return json.put("packageName", packageName);
                case URL: return json.put("url", url);
                case SYSTEM: return json.put("system", system.name());
                case TORCH: return json.put("torch", torch.name());
                case WAIT: return json.put("seconds", seconds);
                default: throw new AssertionError(type);
            }
        }

        String summary() {
            switch (type) {
                case SHOT: return type.label + "（" + quality.label + "）";
                case GEMINI: return type.label + (autoSend ? " (auto-send)" : " (manual send)");
                case SYSTEM: return system.label;
                case TORCH: return torch == Torch.TOGGLE ? "Toggle Flashlight" : torch.label + " Flashlight";
                case WAIT: return "Wait " + secondsLabel() + "s";
                default: return type.label;
            }
        }

        String secondsLabel() {
            return seconds == (int) seconds ? Integer.toString((int) seconds) : Double.toString(seconds);
        }
    }

    static final String[] COLOR_NAMES = {"Crimson", "Cerulean", "Sage", "Amber", "Plum", "Indigo"};
    static final int[] COLORS = {0xFFA8433A, 0xFF5F93AB, 0xFF7D9A6A, 0xFFC9A23F, 0xFF6A5577, 0xFF3F5A7A};
    private final String id;
    String name = "";
    int color = COLORS[1];
    boolean inPanel = true;
    boolean doubleTap;
    final List<Step> steps = new ArrayList<>();

    Shortcut() { this(UUID.randomUUID().toString()); }
    private Shortcut(String id) { this.id = id; }
    String id() { return id; }

    Shortcut(JSONObject json) throws JSONException {
        this(json.getString("id"));
        name = json.getString("name");
        int savedColor = json.optInt("color", color);
        for (int choice : COLORS) {
            if (choice == savedColor) color = choice;
        }
        inPanel = json.optBoolean("inPanel", true);
        doubleTap = json.optBoolean("doubleTap");
        JSONArray array = json.getJSONArray("steps");
        for (int i = 0; i < array.length(); i++) steps.add(new Step(array.getJSONObject(i)));
    }

    private static <E extends Enum<E>> E readEnum(Class<E> type, String value) throws JSONException {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new JSONException("Unrecognized shortcut option");
        }
    }

    JSONObject toJson() throws JSONException {
        JSONArray array = new JSONArray();
        for (Step step : steps) array.put(step.toJson());
        return new JSONObject().put("id", id).put("name", name).put("color", color)
                .put("steps", array).put("inPanel", inPanel).put("doubleTap", doubleTap);
    }

    String snapshot() {
        try {
            return toJson().toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    Shortcut copy() {
        try {
            return new Shortcut(toJson());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    String summary() {
        List<String> labels = new ArrayList<>();
        for (Step step : steps) labels.add(step.summary());
        return String.join(" → ", labels);
    }

    static List<Shortcut> presets() {
        List<Shortcut> shortcuts = new ArrayList<>();
        Step auto = new Step(Type.GEMINI);
        auto.text = "Summarize the key points from this screenshot";
        auto.autoSend = true;
        Shortcut ask = preset("Ask Gemini", 1, new Step(Type.SHOT), auto);
        ask.doubleTap = true;
        shortcuts.add(ask);
        shortcuts.add(preset("Send to Gemini", 2, new Step(Type.SHOT), new Step(Type.GEMINI)));
        shortcuts.add(preset("Flashlight", 3, new Step(Type.TORCH)));
        Step lock = new Step(Type.SYSTEM);
        lock.system = SystemAction.LOCK;
        shortcuts.add(preset("Lock Screen", 5, lock));
        Step notifications = new Step(Type.SYSTEM);
        notifications.system = SystemAction.NOTIFICATIONS;
        shortcuts.add(preset("Notifications", 4, notifications));
        return shortcuts;
    }

    private static Shortcut preset(String name, int paletteIndex, Step... steps) {
        Shortcut shortcut = new Shortcut();
        shortcut.name = name;
        shortcut.color = COLORS[paletteIndex];
        for (Step step : steps) shortcut.steps.add(step);
        return shortcut;
    }
}
