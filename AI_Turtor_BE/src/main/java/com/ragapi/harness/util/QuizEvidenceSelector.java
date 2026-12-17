package com.ragapi.harness.util;

import java.util.ArrayList;
import java.util.List;

/** Keeps the source or lesson passage relevant to a quiz inside a small checker prompt. */
public final class QuizEvidenceSelector {
    private static final int WINDOW_CHARS = 900;

    private QuizEvidenceSelector() {
    }

    public static String select(String text, String focus, int budget) {
        if (text == null || text.isBlank() || budget <= 0) return "";
        List<String> passages = new ArrayList<>();
        for (String paragraph : text.split("\\n\\s*\\n")) {
            String remaining = paragraph.strip();
            while (remaining.length() > WINDOW_CHARS) {
                int end = remaining.lastIndexOf(' ', WINDOW_CHARS);
                if (end < WINDOW_CHARS / 2) end = WINDOW_CHARS;
                passages.add(remaining.substring(0, end).strip());
                remaining = remaining.substring(end).strip();
            }
            if (!remaining.isBlank()) passages.add(remaining);
        }
        return CheckerMaterialSelector.select(passages, focus, "", budget);
    }
}
