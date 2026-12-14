package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissingChapterNoteTest {

    private static final List<String> TITLES = List.of(
            "Chapter 3: Writing Your First Servlet",
            "Chapter 9: Improving Your Application Using Filters",
            "Chapter 27: Using Authorization Tags and Annotations");

    @Test
    void findsAChapterBeyondTheLastOne() {
        var missing = MissingChapterNote.forQuestion("Theo chương 40 của giáo trình, Servlet tối ưu thế nào?", TITLES);
        assertEquals(new MissingChapterNote.Missing(40, 27), missing.orElseThrow());
    }

    @Test
    void existingChapterOrNoChapterNeedsNoNote() {
        assertTrue(MissingChapterNote.forQuestion("Chương 9 nói gì về filter?", TITLES).isEmpty());
        assertTrue(MissingChapterNote.forQuestion("Servlet là gì?", TITLES).isEmpty());
        // A gap in the outline is not proof the chapter is missing.
        assertTrue(MissingChapterNote.forQuestion("chương 5 nói gì", TITLES).isEmpty());
    }

    @Test
    void unnumberedTitlesProveNothing() {
        assertTrue(MissingChapterNote.forQuestion("chương 40 nói gì", List.of("Servlet", "JSP")).isEmpty());
    }

    @Test
    void premiseCorrectionIsAddedOnce() {
        String lesson = "## 1. Session\nNội dung.";
        String corrected = StudentFacingMessages.withPremiseCorrection(lesson);
        assertTrue(corrected.startsWith("> " + StudentFacingMessages.PREMISE_NOT_IN_MATERIAL));
        String alreadyCorrected = "Tài liệu không khuyên như vậy. Nội dung.";
        assertEquals(alreadyCorrected, StudentFacingMessages.withPremiseCorrection(alreadyCorrected));
    }
}
