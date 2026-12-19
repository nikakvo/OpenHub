package com.thirtydegreesray.openhub.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MarkdownDetailsTest {

    private static final String OPEN = "<details>\n<summary>Details</summary>\n\n```\n";
    private static final String EMPTY_BLOCK = OPEN + "\n```\n\n</details>";

    @Test
    public void emptyTextGetsAnEmptyBlockWithTheCursorInTheCodeBlock() {
        Attachments.Insertion r = MarkdownDetails.insert("", 0, 0);
        assertEquals(EMPTY_BLOCK + "\n\n", r.text);
        assertEquals(OPEN.length(), r.cursor);
    }

    @Test
    public void selectedTextGoesIntoTheCodeBlockAndTheCursorAfterTheBlock() {
        String text = "Log:\nline 1\nline 2\n";
        int start = text.indexOf("line 1");
        Attachments.Insertion r = MarkdownDetails.insert(text, start, text.length());
        String expected = "Log:\n\n" + OPEN + "line 1\nline 2\n```\n\n</details>\n\n";
        assertEquals(expected, r.text);
        assertEquals(expected.length(), r.cursor);
    }

    @Test
    public void selectionWithItsOwnCodeFenceIsNotFencedAgain() {
        String text = "```\nx\n```";
        Attachments.Insertion r = MarkdownDetails.insert(text, 0, text.length());
        assertEquals("<details>\n<summary>Details</summary>\n\n```\nx\n```\n\n</details>\n\n", r.text);
    }

    @Test
    public void blockIsAParagraphOfItsOwnInTheMiddleOfAText() {
        Attachments.Insertion r = MarkdownDetails.insert("before after", 6, 7);
        assertEquals("before\n\n" + EMPTY_BLOCK + "\n\nafter", r.text);
        assertEquals("before\n\n".length() + OPEN.length(), r.cursor);
    }

    @Test
    public void existingEmptyLinesAreNotDoubled() {
        Attachments.Insertion r = MarkdownDetails.insert("a\n\nb", 3, 3);
        assertEquals("a\n\n" + EMPTY_BLOCK + "\n\nb", r.text);
    }

    @Test
    public void backwardsSelectionAndOutOfRangeValuesAreSafe() {
        Attachments.Insertion r = MarkdownDetails.insert("abc", 3, 0);
        assertEquals(OPEN + "abc\n```\n\n</details>\n\n", r.text);
        Attachments.Insertion none = MarkdownDetails.insert(null, -1, -1);
        assertEquals(EMPTY_BLOCK + "\n\n", none.text);
        Attachments.Insertion far = MarkdownDetails.insert("x", 50, 60);
        assertEquals("x\n\n" + EMPTY_BLOCK + "\n\n", far.text);
    }
}
