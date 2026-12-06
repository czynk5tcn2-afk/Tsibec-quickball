package com.tsibec.quickball;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

final class GeminiSender {
    private static final String BARD = "com.google.android.apps.bard";
    private static final String GOOGLE = "com.google.android.googlequicksearchbox";
    private static final String[] LABELS = {"\u53d1\u9001", "\u53d1\u9001\u6d88\u606f", "send", "send message", "\u63d0\u4ea4"};
    private static final String[] EXCLUDED_LABEL_PARTS = {
            "\u91cd\u65b0\u53d1\u9001", "\u53d1\u9001\u7ed9", "\u53d1\u9001\u53cd\u9988", "\u505c\u6b62\u53d1\u9001", "\u91cd\u53d1", "\u5df2\u53d1\u9001", "\u53d1\u9001\u5931\u8d25", "\u53d1\u9001\u6210\u529f",
            "resend", "send feedback", "send to", "stop sending", "message sent"
    };
    private static final String[] EXCLUDED_ID_PARTS = {"resend", "send_feedback", "send_to", "stop_send"};
    private static final String SEND_ID_PART = "send";
    private static final int EDITOR_ANCESTOR_LIMIT = 8;
    private static final long TIMEOUT_MS = 12_000;
    private static final String OTHER_TEXT = "Gemini input already has text; please tap Send manually";
    private final BallService service;
    private final Handler handler;
    private final Runnable timeout = this::onTimeout;
    private final Runnable inspectAfterText = this::inspect;
    private Set<String> windowPackages = Collections.emptySet();
    private String prompt;
    private Consumer<String> completion;
    private long startedAt;
    private long deadline;
    private boolean targetEventSeen;
    private boolean wrotePrompt;

    GeminiSender(BallService service, Handler handler) {
        this.service = service;
        this.handler = handler;
    }

    static ComponentName findShareActivity(Context context) {
        PackageManager manager = context.getPackageManager();
        for (String candidate : new String[]{BARD, GOOGLE}) {
            Intent share = AppCatalog.imageIntent().setPackage(candidate);
            for (ResolveInfo info : manager.queryIntentActivities(share, PackageManager.MATCH_DEFAULT_ONLY)) {
                if (GOOGLE.equals(candidate) && !info.loadLabel(manager).toString()
                        .toLowerCase(Locale.ROOT).contains("gemini")) continue;
                return new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
            }
        }
        return null;
    }

    boolean waiting() { return completion != null; }

    void prepare(String sharePackage, String prompt, Consumer<String> completion) {
        windowPackages = new HashSet<>();
        windowPackages.add(sharePackage);
        if (BARD.equals(sharePackage)) windowPackages.add(GOOGLE);
        else if (GOOGLE.equals(sharePackage)) windowPackages.add(BARD);
        this.prompt = trimText(prompt);
        this.completion = completion;
        targetEventSeen = false;
        wrotePrompt = false;
        service.updateEventTypes();
        startedAt = SystemClock.uptimeMillis();
    }

    void shared() {
        deadline = SystemClock.uptimeMillis() + TIMEOUT_MS;
        handler.postAtTime(timeout, deadline);
    }

    private boolean inShareWindow() {
        return waiting() && SystemClock.uptimeMillis() < deadline;
    }

    private boolean isTarget(CharSequence packageName) {
        return packageName != null && windowPackages.contains(packageName.toString());
    }

    void acceptEvent(AccessibilityEvent event) {
        if (inShareWindow() && event.getEventTime() >= startedAt && isTarget(event.getPackageName())) {
            targetEventSeen = true;
        }
    }

    void inspect() {
        if (!inShareWindow() || !targetEventSeen) return;
        AccessibilityNodeInfo root = service.activeApplicationRoot();
        if (root == null) return;
        if (!isTarget(root.getPackageName())) {
            root.recycle();
            return;
        }

        List<AccessibilityNodeInfo> nodes = collect(root);
        try {
            AccessibilityNodeInfo editor = findEditor(nodes);
            if (editor == null || !editor.refresh() || !inShareWindow()) return;
            String current = editorText(editor);
            if (current.equals(prompt)) {
                if (clickSend(nodes, editor)) finish(null);
            } else if (!current.isEmpty()) {
                finish(OTHER_TEXT);
            } else if (!wrotePrompt) {
                Bundle arguments = new Bundle();
                arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt);
                wrotePrompt = editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
                if (wrotePrompt) handler.postDelayed(inspectAfterText, 100);
            }
        } finally {
            release(nodes);
        }
    }

    private boolean clickSend(List<AccessibilityNodeInfo> nodes, AccessibilityNodeInfo editor) {
        Rect editorBounds = new Rect();
        editor.getBoundsInScreen(editorBounds);
        List<AccessibilityNodeInfo> ancestors = new ArrayList<>();
        AccessibilityNodeInfo cursor = editor;
        for (int depth = 0; depth < EDITOR_ANCESTOR_LIMIT; depth++) {
            cursor = cursor.getParent();
            if (cursor == null) break;
            ancestors.add(cursor);
        }
        try {
            int bestRank = 0;
            List<AccessibilityNodeInfo> matches = new ArrayList<>();
            for (AccessibilityNodeInfo node : nodes) {
                if (!node.isVisibleToUser() || node.isEditable()) continue;
                int rank = sendRank(node);
                if (rank == 0 || rank < bestRank || !nearEditor(node, editorBounds, ancestors)) continue;
                if (rank > bestRank) {
                    bestRank = rank;
                    matches.clear();
                }
                matches.add(node);
            }
            for (AccessibilityNodeInfo node : matches) {
                if (!inShareWindow()) return false;
                if (click(node, editor, editorBounds, ancestors)) return true;
            }
            return false;
        } finally {
            release(ancestors);
        }
    }

    private static boolean nearEditor(AccessibilityNodeInfo node, Rect editorBounds,
                                      List<AccessibilityNodeInfo> editorAncestors) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!bounds.isEmpty() && !editorBounds.isEmpty()
                && bounds.top < editorBounds.bottom && bounds.bottom > editorBounds.top) return true;

        AccessibilityNodeInfo cursor = node;
        for (int depth = 0; depth < EDITOR_ANCESTOR_LIMIT; depth++) {
            AccessibilityNodeInfo parent = cursor.getParent();
            if (cursor != node) cursor.recycle();
            if (parent == null) return false;
            boolean common = editorAncestors.contains(parent);
            if (common || depth + 1 == EDITOR_ANCESTOR_LIMIT) {
                parent.recycle();
                return common;
            }
            cursor = parent;
        }
        return false;
    }

    private static AccessibilityNodeInfo findEditor(List<AccessibilityNodeInfo> nodes) {
        AccessibilityNodeInfo first = null;
        for (AccessibilityNodeInfo node : nodes) {
            if (!node.isVisibleToUser() || !node.isEnabled() || !node.isEditable() || node.isPassword()) continue;
            if (node.isFocused()) return node;
            if (first == null) first = node;
        }
        return first;
    }

    private static int sendRank(AccessibilityNodeInfo node) {
        return sendRank(node.getContentDescription(), node.getText(), node.getViewIdResourceName());
    }

    static int sendRank(CharSequence contentDesc, CharSequence nodeText, String viewIdResourceName) {
        String desc = normalized(contentDesc);
        String text = normalized(nodeText);
        String id = normalized(viewIdResourceName);
        int idSeparator = id.lastIndexOf('/');
        if (idSeparator >= 0) id = id.substring(idSeparator + 1);
        if (containsAny(desc, EXCLUDED_LABEL_PARTS) || containsAny(text, EXCLUDED_LABEL_PARTS)
                || containsAny(id, EXCLUDED_ID_PARTS)) return 0;
        for (String label : LABELS) {
            if (desc.equals(label) || text.equals(label)) return 2;
        }
        return id.contains(SEND_ID_PART) ? 1 : 0;
    }

    private boolean click(AccessibilityNodeInfo node, AccessibilityNodeInfo editor, Rect editorBounds,
                          List<AccessibilityNodeInfo> editorAncestors) {
        AccessibilityNodeInfo candidate = node;
        while (candidate != null) {
            if (candidate != node && editorAncestors.contains(candidate)) {
                candidate.recycle();
                break;
            }
            boolean usable = candidate.isEnabled() && candidate.isVisibleToUser() && !candidate.isEditable();
            if (!usable || candidate.isClickable()) {
                boolean clicked = usable && (candidate == node || nearEditor(candidate, editorBounds, editorAncestors))
                        && confirmEditorText(editor) && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (candidate != node) candidate.recycle();
                if (clicked) return true;
                break;
            }
            AccessibilityNodeInfo parent = candidate.getParent();
            if (candidate != node) candidate.recycle();
            candidate = parent;
        }
        if (node.isClickable()) return false;
        AccessibilityNodeInfo child = findClickableDescendant(node);
        if (child == null) return false;
        try {
            return confirmEditorText(editor) && child.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } finally {
            child.recycle();
        }
    }

    private static AccessibilityNodeInfo findClickableDescendant(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> queue = new ArrayList<>();
        for (int i = 0; i < root.getChildCount(); i++) {
            AccessibilityNodeInfo child = root.getChild(i);
            if (child != null) queue.add(child);
        }
        AccessibilityNodeInfo match = null;
        for (int i = 0; i < queue.size(); i++) {
            AccessibilityNodeInfo node = queue.get(i);
            if (node.isEnabled() && node.isVisibleToUser() && !node.isEditable() && node.isClickable()) {
                match = node;
                break;
            }
            for (int j = 0; j < node.getChildCount(); j++) {
                AccessibilityNodeInfo child = node.getChild(j);
                if (child != null) queue.add(child);
            }
        }
        for (AccessibilityNodeInfo node : queue) {
            if (node != match) node.recycle();
        }
        return match;
    }

    private boolean confirmEditorText(AccessibilityNodeInfo editor) {
        if (!editor.refresh() || !inShareWindow()) return false;
        String current = editorText(editor);
        if (current.equals(prompt)) return true;
        if (!current.isEmpty()) finish(OTHER_TEXT);
        return false;
    }

    private static String editorText(AccessibilityNodeInfo editor) {
        return editor.isShowingHintText() ? "" : trimText(editor.getText());
    }

    private void onTimeout() {
        if (!waiting()) return;
        try {
            service.visitApplicationRoots(windowPackages, GeminiSender::dumpClickable);
        } finally {
            finish("Send button not found; please tap Send manually");
        }
    }

    private static void dumpClickable(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> nodes = collect(root);
        try {
            Rect bounds = new Rect();
            for (AccessibilityNodeInfo node : nodes) {
                if (!node.isClickable()) continue;
                node.getBoundsInScreen(bounds);
                CharSequence text = node.getText();
                String desc = safeDescription(node.getContentDescription());
                Log.d("QB", "Gemini clickable class=" + node.getClassName() + " id=" + node.getViewIdResourceName()
                        + " desc=" + desc + " textLength=" + (text == null ? 0 : text.length())
                        + " bounds=" + bounds.toShortString() + " enabled=" + node.isEnabled());
            }
        } finally {
            release(nodes);
        }
    }

    static String safeDescription(CharSequence content) {
        if (content == null || content.length() == 0) return "";
        String description = normalized(content);
        for (String label : LABELS) {
            if (label.equals(description)) return content.toString();
        }
        // Gemini can put user content in a description, including on clickable nodes.
        return "(length " + content.length() + ")";
    }

    private static String normalized(CharSequence value) {
        return value == null ? "" : value.toString().trim().toLowerCase(Locale.ROOT);
    }

    static String trimText(CharSequence value) {
        if (value == null) return "";
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.charAt(start))) start++;
        while (end > start && isSpace(value.charAt(end - 1))) end--;
        return value.subSequence(start, end).toString();
    }

    private static boolean isSpace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }

    private static boolean containsAny(String text, String[] parts) {
        for (String part : parts) {
            if (text.contains(part)) return true;
        }
        return false;
    }

    private static List<AccessibilityNodeInfo> collect(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        nodes.add(root);
        for (int i = 0; i < nodes.size(); i++) {
            AccessibilityNodeInfo node = nodes.get(i);
            for (int j = 0; j < node.getChildCount(); j++) {
                AccessibilityNodeInfo child = node.getChild(j);
                if (child != null) nodes.add(child);
            }
        }
        return nodes;
    }

    private static void release(List<AccessibilityNodeInfo> nodes) {
        for (AccessibilityNodeInfo node : nodes) node.recycle();
    }

    Consumer<String> stop() {
        Consumer<String> callback = completion;
        if (callback == null) return null;
        completion = null;
        windowPackages = Collections.emptySet();
        prompt = null;
        deadline = 0;
        handler.removeCallbacks(timeout);
        handler.removeCallbacks(inspectAfterText);
        service.updateEventTypes();
        return callback;
    }

    private void finish(String error) {
        Consumer<String> callback = stop();
        if (callback != null) callback.accept(error);
    }
}
