package com.tsibec.quickball;

public final class UnitTest {
    private static void eq(Object actual, Object expected, String msg) {
        if (actual == null ? expected != null : !actual.equals(expected)) {
            throw new AssertionError(msg + ": expected=[" + expected + "] actual=[" + actual + "]");
        }
    }

    public static void main(String[] args) {
        // 1. GeminiSender.sendRank
        eq(GeminiSender.sendRank("\u53d1\u9001", null, null), 2, "sendRank zh send");
        eq(GeminiSender.sendRank("Send Message", null, null), 2, "sendRank en send message");
        eq(GeminiSender.sendRank(null, "\u63d0\u4ea4", null), 2, "sendRank text submit");
        eq(GeminiSender.sendRank(null, null, "com.google.android.apps.bard:id/assistant_robin_input_send_button_compose"), 1, "sendRank id fallback");
        eq(GeminiSender.sendRank("\u91cd\u65b0\u53d1\u9001", null, "id/send"), 0, "sendRank excludes resend zh");
        eq(GeminiSender.sendRank("\u53d1\u9001\u53cd\u9988", null, "id/send_feedback"), 0, "sendRank excludes feedback");
        eq(GeminiSender.sendRank("resend", null, "id/send"), 0, "sendRank excludes resend en");

        // 2. GeminiSender.safeDescription
        eq(GeminiSender.safeDescription("\u53d1\u9001"), "\u53d1\u9001", "safeDescription keeps allowed label");
        eq(GeminiSender.safeDescription("\u7528\u6237\u79c1\u5bc6\u5185\u5bb9"), "(length 6)", "safeDescription redacts private content");
        eq(GeminiSender.safeDescription(null), "", "safeDescription null");

        // 3. GeminiSender.trimText
        eq(GeminiSender.trimText(" \u3000\u4f60\u597d\n\t "), "\u4f60\u597d", "trimText trims ASCII and full-width spaces");
        eq(GeminiSender.trimText(null), "", "trimText null");

        System.out.println("OK: quickball UnitTest passed (3 groups)");
    }
}
