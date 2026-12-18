package com.ragapi.harness.util;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

    /** Give each quiz item its own evidence budget so one item cannot crowd out the others. */
    public static String selectForItems(String text, List<String> items, int budgetPerItem) {
        if (text == null || text.isBlank() || budgetPerItem <= 0) return "";
        if (items == null || items.isEmpty()) return select(text, "", budgetPerItem);
        Set<String> passages = new LinkedHashSet<>();
        for (String item : items) {
            String selected = select(text, item, budgetPerItem);
            List<String> candidates = List.of(selected.split("\\n\\s*\\n"));
            Set<String> focusWords = CheckerMaterialSelector.words(item);
            boolean hasRelevant = candidates.stream().anyMatch(passage ->
                    CheckerMaterialSelector.words(passage).stream().anyMatch(focusWords::contains));
            for (String passage : candidates) {
                if (passage.isBlank()) continue;
                if (hasRelevant && CheckerMaterialSelector.words(passage).stream()
                        .noneMatch(focusWords::contains)) continue;
                passages.add(passage.strip());
            }
        }
        return String.join("\n\n", passages);
    }
}
