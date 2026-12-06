package com.tsibec.quickball;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;

final class ShortcutStore {
    private final AtomicFile file;

    ShortcutStore(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "shortcuts.json"));
    }

    // All callers run on the main thread, including service gestures and editor saves.
    List<Shortcut> load() throws IOException {
        byte[] bytes;
        try {
            bytes = file.readFully();
        } catch (FileNotFoundException e) {
            if (file.getBaseFile().exists()) throw e;
            List<Shortcut> presets = Shortcut.presets();
            persist(presets);
            return presets;
        }

        try {
            JSONArray array = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            List<Shortcut> shortcuts = new ArrayList<>();
            boolean hasDoubleTap = false;
            for (int i = 0; i < array.length(); i++) {
                Shortcut shortcut = new Shortcut(array.getJSONObject(i));
                if (shortcut.doubleTap && hasDoubleTap) shortcut.doubleTap = false;
                hasDoubleTap |= shortcut.doubleTap;
                shortcuts.add(shortcut);
            }
            return shortcuts;
        } catch (JSONException e) {
            throw new IOException("Unable to read shortcuts", e);
        }
    }

    Shortcut find(String id) throws IOException {
        for (Shortcut shortcut : load()) {
            if (shortcut.id().equals(id)) return shortcut;
        }
        return null;
    }

    void save(Shortcut edited) throws IOException {
        List<Shortcut> shortcuts = load();
        int position = shortcuts.size();
        for (int i = 0; i < shortcuts.size(); i++) {
            Shortcut shortcut = shortcuts.get(i);
            if (shortcut.id().equals(edited.id())) position = i;
            if (edited.doubleTap) shortcut.doubleTap = false;
        }
        if (position == shortcuts.size()) shortcuts.add(edited);
        else shortcuts.set(position, edited);
        write(shortcuts);
    }

    void delete(String id) throws IOException {
        List<Shortcut> shortcuts = load();
        if (shortcuts.removeIf(shortcut -> shortcut.id().equals(id))) write(shortcuts);
    }

    void write(List<Shortcut> shortcuts) throws IOException {
        persist(shortcuts);
        BallService service = BallService.connected();
        if (service != null) service.reloadShortcuts();
    }

    private void persist(List<Shortcut> shortcuts) throws IOException {
        JSONArray array = new JSONArray();
        try {
            for (Shortcut shortcut : shortcuts) array.put(shortcut.toJson());
        } catch (JSONException e) {
            throw new IOException("Unable to save shortcuts", e);
        }

        FileOutputStream output = file.startWrite();
        try {
            output.write(array.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(output);
        } catch (IOException | RuntimeException e) {
            file.failWrite(output);
            throw e;
        }
    }

    static void showReadError(Context context) {
        Log.w("QB", "Failed to load shortcuts");
        Ui.toast(context, "Unable to load shortcuts; please reopen QuickBall");
    }
}
