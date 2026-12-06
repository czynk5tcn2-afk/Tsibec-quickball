package com.tsibec.quickball;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.regex.Pattern;

public final class ShotProvider extends ContentProvider {
    private static final Uri BASE_URI = Uri.parse("content://com.tsibec.quickball.shots");
    private static final Pattern SHOT_NAME = Pattern.compile("shot-[0-9]+\\.webp\\.png");
    private static final String LAST_SHOT = "lastShotName";

    static File folder(Context context) { return new File(context.getCacheDir(), "shots"); }

    private static long stamp(String name) {
        if (!SHOT_NAME.matcher(name).matches()) return -1;
        try {
            return Long.parseLong(name.substring(5, name.length() - 9));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static File latestFile(File folder, String indexedName) {
        long latestStamp = stamp(indexedName);
        File latest = latestStamp < 0 ? null : new File(folder, indexedName);
        if (latest != null && !latest.isFile()) {
            latest = null;
            latestStamp = -1;
        }
        // Recover a completed rename even if the index was not saved yet.
        File[] images = folder.listFiles();
        if (images == null) return latest;
        for (File image : images) {
            long candidate = stamp(image.getName());
            if (candidate > latestStamp && image.isFile()) {
                latest = image;
                latestStamp = candidate;
            }
        }
        return latest;
    }

    private static String indexedName(Context context) {
        return new BallPrefs(context).values.getString(LAST_SHOT, "");
    }

    static File nextFile(Context context) {
        File folder = folder(context);
        String indexed = indexedName(context);
        long lastStamp = stamp(indexed);
        File latest = latestFile(folder, indexed);
        if (latest != null) lastStamp = Math.max(lastStamp, stamp(latest.getName()));
        long nextStamp = Math.max(System.currentTimeMillis(), lastStamp + 1);
        return new File(folder, "shot-" + nextStamp + ".webp.png");
    }

    static void keepLatest(Context context, File image) {
        new BallPrefs(context).values.edit().putString(LAST_SHOT, image.getName()).apply();
        File[] previous = folder(context).listFiles();
        if (previous == null) return;
        for (File file : previous) {
            if (!image.equals(file) && file.isFile() && !file.delete()) {
                Log.w("QB", "Failed to delete old screenshot");
            }
        }
    }

    static Uri latestUri(Context context) {
        File image = latestFile(folder(context), indexedName(context));
        return image == null ? null : Uri.withAppendedPath(BASE_URI, image.getName());
    }

    private File resolve(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null || stamp(name) < 0 || !Uri.withAppendedPath(BASE_URI, name).equals(uri)) return null;
        File image = new File(folder(getContext()), name);
        return image.isFile() ? image : null;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return resolve(uri) == null ? null : "image/webp"; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Screenshots are read-only");
        File image = resolve(uri);
        if (image == null) throw new FileNotFoundException("Screenshot not found");
        return ParcelFileDescriptor.open(image, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        File image = resolve(uri);
        if (image != null) {
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = image.getName();
                if (OpenableColumns.SIZE.equals(columns[i])) row[i] = image.length();
            }
            cursor.addRow(row);
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
