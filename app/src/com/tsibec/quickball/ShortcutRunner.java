package com.tsibec.quickball;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Handler;
import android.util.Log;

final class ShortcutRunner {
    private final BallService service;
    private final Handler main;
    private final GeminiSender gemini;
    private final ShotCapture shots;
    private final CameraManager camera;
    private String torchId;
    private Boolean torchOn;
    private boolean torchRegistered;
    private Shortcut running;
    private int index;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean enabled) {
            if (id.equals(torchId)) torchOn = enabled;
        }

        @Override public void onTorchModeUnavailable(String id) {
            if (id.equals(torchId)) torchOn = null;
        }
    };

    ShortcutRunner(BallService service, Handler main, GeminiSender gemini) {
        this.service = service;
        this.main = main;
        this.gemini = gemini;
        shots = new ShotCapture(service, main);
        camera = service.getSystemService(CameraManager.class);
        watchTorch();
    }

    void run(Shortcut shortcut) {
        if (running != null) {
            Ui.toast(service, "Another shortcut is already running");
            return;
        }
        if (shortcut.steps.isEmpty()) {
            Ui.toast(service, "This shortcut has no steps");
            return;
        }
        running = shortcut.copy();
        index = 0;
        main.post(this::next);
    }

    private void next() {
        if (running == null) return;
        if (index == running.steps.size()) {
            running = null;
            return;
        }
        Shortcut.Step step = running.steps.get(index++);
        switch (step.type) {
            case SHOT:
                boolean toGemini = index < running.steps.size() && running.steps.get(index).type == Shortcut.Type.GEMINI;
                shots.take(step.hideBall, step.quality, (preview, error) -> {
                    if (error == null) service.showScreenshotFeedback(preview, toGemini);
                    done(error);
                });
                break;
            case GEMINI: sendToGemini(step); break;
            case SHARE: done(share(step.packageName)); break;
            case APP: done(openApp(step.packageName)); break;
            case URL: done(openUrl(step.url)); break;
            case SYSTEM:
                done(service.performGlobalAction(step.system.action) ? null : "System action unavailable: " + step.system.label);
                break;
            case TORCH: done(torch(step.torch)); break;
            case WAIT:
                if (!(step.seconds >= .5 && step.seconds <= 10)) done("Wait duration must be 0.5-10 seconds");
                else main.postDelayed(() -> done(null), Math.round(step.seconds * 1000));
                break;
        }
    }

    private void done(String error) {
        if (running == null) return;
        if (error != null) {
            running = null;
            Ui.toast(service, error);
        } else {
            main.post(this::next);
        }
    }

    private void sendToGemini(Shortcut.Step step) {
        Uri image = ShotProvider.latestUri(service);
        if (image == null) {
            done("No screenshot captured yet; add a Screenshot step first");
            return;
        }
        ComponentName target = GeminiSender.findShareActivity(service);
        if (target == null) {
            done("Gemini app not found; please install it first");
            return;
        }
        Intent intent = imageShare(image).setPackage(target.getPackageName()).setComponent(target);
        if (!step.text.isEmpty()) intent.putExtra(Intent.EXTRA_TEXT, step.text);
        if (step.autoSend) gemini.prepare(target.getPackageName(), step.text, this::done);
        String error = launch(intent, "Unable to open Gemini share target");
        if (error != null) {
            gemini.stop();
            done(error);
        } else if (step.autoSend) {
            gemini.shared();
        } else {
            done(null);
        }
    }

    private Intent imageShare(Uri image) {
        Intent intent = AppCatalog.imageIntent().putExtra(Intent.EXTRA_STREAM, image)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.setClipData(ClipData.newRawUri("Screenshot", image));
        return intent;
    }

    private String share(String packageName) {
        Uri image = ShotProvider.latestUri(service);
        if (image == null) return "No screenshot captured yet; add a Screenshot step first";
        Intent share = imageShare(image);
        if (!packageName.isEmpty()) return launch(share.setPackage(packageName), "This app cannot receive images");
        return launch(Intent.createChooser(share, "Share Screenshot"), "No app found to receive the image");
    }

    private String openApp(String packageName) {
        if (packageName.isEmpty()) return "Please select an app to open";
        Intent intent = service.getPackageManager().getLaunchIntentForPackage(packageName);
        return intent == null ? "App not found" : launch(intent, "Unable to open app");
    }

    private String openUrl(String value) {
        Uri uri;
        try {
            uri = requireUrl(value);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        return launch(new Intent(Intent.ACTION_VIEW, uri), "Unable to open URL; check installed browser");
    }

    static Uri requireUrl(String value) {
        Uri uri = Uri.parse(value.trim()).normalizeScheme();
        String scheme = uri.getScheme();
        if (scheme == null || scheme.isEmpty() || "file".equals(scheme)) {
            throw new IllegalArgumentException("Only http and https URLs are supported");
        }
        if (("http".equals(scheme) || "https".equals(scheme))
                && (uri.getHost() == null || uri.getHost().isEmpty())) {
            throw new IllegalArgumentException("Invalid URL format");
        }
        return uri;
    }

    private String launch(Intent intent, String failure) {
        try {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return null;
        } catch (RuntimeException e) {
            return failure;
        }
    }

    private void watchTorch() {
        if (camera == null) return;
        try {
            for (String id : camera.getCameraIdList()) {
                CameraCharacteristics info = camera.getCameraCharacteristics(id);
                if (!Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) continue;
                if (torchId == null) torchId = id;
                if (Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING))) {
                    torchId = id;
                    break;
                }
            }
            if (torchId != null) {
                camera.registerTorchCallback(torchCallback, main);
                torchRegistered = true;
            }
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
            Log.w("QB", "Unable to read flashlight state");
        }
    }

    private String torch(Shortcut.Torch mode) {
        if (torchId == null) return "No flashlight available";
        if (mode == Shortcut.Torch.TOGGLE && torchOn == null) return "Flashlight unavailable (camera may be in use)";
        boolean enable = mode == Shortcut.Torch.ON || (mode == Shortcut.Torch.TOGGLE && !torchOn);
        try {
            camera.setTorchMode(torchId, enable);
            torchOn = enable;
            return null;
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
            return "Flashlight unavailable (camera may be in use)";
        }
    }

    void close() {
        running = null;
        gemini.stop();
        shots.close();
        if (torchRegistered) camera.unregisterTorchCallback(torchCallback);
    }
}
