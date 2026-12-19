package com.thirtydegreesray.openhub.util;

/**
 * The "Collapsible section" button of the Markdown editor: a {@code <details>} block that
 * github.com shows closed, with only its summary line visible (handy for long logs).
 * <p>
 * The selected text goes inside the block; without a selection the block is empty and the
 * cursor waits inside it. The block is a paragraph of its own (empty line before and after),
 * and the body has empty lines around it so Markdown in it (code blocks, lists) still works.
 */
public final class MarkdownDetails {

    public static final String SUMMARY = "Details";
    static final String OPEN = "<details>\n<summary>" + SUMMARY + "</summary>\n\n";
    static final String CLOSE = "\n\n</details>";

    private MarkdownDetails() {
    }

    public static Attachments.Insertion insert(String text, int selectionStart, int selectionEnd) {
        String current = text == null ? "" : text;
        int length = current.length();
        int start;
        int end;
        if (selectionStart < 0 || selectionEnd < 0) {
            start = length;
            end = length;
        } else {
            start = Math.min(Math.min(selectionStart, selectionEnd), length);
            end = Math.min(Math.max(selectionStart, selectionEnd), length);
        }
        String before = current.substring(0, start);
        String body = trimBreaks(current.substring(start, end));
        if (body.trim().isEmpty()) body = "";
        String after = current.substring(end);

        StringBuilder middle = new StringBuilder();
        if (!before.isEmpty()) {
            if (!before.endsWith("\n")) middle.append("\n\n");
            else if (!before.endsWith("\n\n")) middle.append('\n');
        }
        middle.append(OPEN);
        int bodyAt = before.length() + middle.length();
        middle.append(body).append(CLOSE);
        int breaks = after.startsWith("\n\n") ? 2 : after.startsWith("\n") ? 1 : 0;
        for (int i = breaks; i < 2; i++) middle.append('\n');
        int cursor = body.isEmpty() ? bodyAt : before.length() + middle.length() + breaks;
        return new Attachments.Insertion(before + middle + after, cursor);
    }

    /** Line breaks at the ends of the selection: the block brings its own. */
    private static String trimBreaks(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && (s.charAt(a) == '\n' || s.charAt(a) == '\r')) a++;
        while (b > a && (s.charAt(b - 1) == '\n' || s.charAt(b - 1) == '\r')) b--;
        return s.substring(a, b);
    }
}
