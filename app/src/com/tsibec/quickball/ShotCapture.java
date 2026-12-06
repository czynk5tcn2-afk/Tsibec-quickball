package com.tsibec.quickball;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.view.Display;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ShotCapture {
    interface Result { void onResult(Bitmap thumbnail, String error); }

    private static final Object IMAGE_WRITE_LOCK = new Object();
    private final BallService service;
    private final Handler main;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean closed;

    ShotCapture(BallService service, Handler main) {
        this.service = service;
        this.main = main;
    }

    void take(boolean hideBall, Shortcut.ShotQuality quality, Result result) {
        boolean hadFeedback = service.clearScreenshotFeedback();
        if (hideBall) service.setCapturing(true);
        Runnable request = () -> request(quality, result);
        if (hideBall || hadFeedback) main.postDelayed(request, 32);
        else request.run();
    }

    private void request(Shortcut.ShotQuality quality, Result result) {
        if (closed) return;
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                    if (closed) {
                        screenshot.getHardwareBuffer().close();
                    } else {
                        worker.execute(() -> save(screenshot, quality, result));
                    }
                }

                @Override public void onFailure(int errorCode) {
                    Log.i("QB", "Screenshot failed code=" + errorCode);
                    complete(result, null, describe(errorCode));
                }
            });
        } catch (RuntimeException e) {
            complete(result, null, "Unable to capture screenshot; check Accessibility permission");
        }
    }

    private void save(AccessibilityService.ScreenshotResult screenshot, Shortcut.ShotQuality quality, Result result) {
        Bitmap hardware = null;
        Bitmap software = null;
        Bitmap scaled = null;
        Bitmap thumbnail = null;
        String error = null;
        try (HardwareBuffer buffer = screenshot.getHardwareBuffer()) {
            if (closed) return;
            hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
            if (hardware == null) throw new IOException("Invalid screenshot buffer");
            software = hardware.copy(Bitmap.Config.ARGB_8888, false);
            if (software == null) throw new IOException("Unable to copy screenshot");
            int width = software.getWidth();
            int height = software.getHeight();
            int maxSide = Math.max(width, height);
            Bitmap output = software;
            if (quality.maxSide > 0 && maxSide > quality.maxSide) {
                float down = (float) quality.maxSide / maxSide;
                scaled = Bitmap.createScaledBitmap(software, Math.max(1, Math.round(width * down)),
                        Math.max(1, Math.round(height * down)), true);
                output = scaled;
            }
            float scale = 64f / Math.max(output.getWidth(), output.getHeight());
            thumbnail = Bitmap.createScaledBitmap(output, Math.max(1, Math.round(output.getWidth() * scale)),
                    Math.max(1, Math.round(output.getHeight() * scale)), true);
            writeWebp(output, quality.quality);
        } catch (IOException | RuntimeException | ErrnoException e) {
            Log.w("QB", "Failed to save screenshot");
            error = "Failed to save screenshot";
        } finally {
            if (hardware != null) hardware.recycle();
            if (scaled != null && scaled != thumbnail) scaled.recycle();
            if (software != null && software != thumbnail) software.recycle();
        }
        Bitmap preview = thumbnail;
        String failure = error;
        if (!main.post(() -> complete(result, preview, failure)) && preview != null) preview.recycle();
    }

    private void writeWebp(Bitmap bitmap, int quality) throws IOException, ErrnoException {
        File folder = ShotProvider.folder(service);
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) {
            throw new IOException("Unable to create screenshot directory");
        }
        File pending = File.createTempFile("shot-", ".tmp", folder);
        try {
            try (FileOutputStream output = new FileOutputStream(pending)) {
                if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, output)) {
                    throw new IOException("WebP encoding failed");
                }
            }
            synchronized (IMAGE_WRITE_LOCK) {
                if (closed) return;
                File image = ShotProvider.nextFile(service);
                Os.rename(pending.getPath(), image.getPath());
                ShotProvider.keepLatest(service, image);
                Log.i("QB", "Screenshot saved " + bitmap.getWidth() + "x" + bitmap.getHeight() + " " + image.length() + "B");
            }
        } finally {
            pending.delete();
        }
    }

    private void complete(Result result, Bitmap thumbnail, String error) {
        if (closed || error != null) {
            if (thumbnail != null) thumbnail.recycle();
            thumbnail = null;
        }
        if (closed) return;
        service.setCapturing(false);
        result.onResult(thumbnail, error);
    }

    private static String describe(int errorCode) {
        switch (errorCode) {
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS:
                return "Please enable QuickBall Accessibility service first";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT:
                return "Capturing too fast; please try again";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW:
                return "Screenshots are blocked on this screen";
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY:
            case AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_WINDOW:
                return "Current screen cannot be captured";
            default: return "Screenshot failed; current screen may restrict capture";
        }
    }

    void close() {
        synchronized (IMAGE_WRITE_LOCK) { closed = true; }
        worker.shutdown();
    }
}
