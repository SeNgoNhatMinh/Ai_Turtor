package com.ragapi.harness.answer.orchestration;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deep-study topics of a planned turn, taken from the course's chapter catalog with no model call:
 * the chapter that best matches the turn's concept, then the chapters that follow it.
 */
final class DeepStudyCatalogTopics {

    /** The course's chapter titles in document order. */
    interface ChapterTitles {
        List<String> titles(String courseId);
    }

    static final DeepStudyCatalogTopics NONE = new DeepStudyCatalogTopics(courseId -> List.of());

    private static final int MAX_TOPICS = 3;
    private static final Set<String> STOP_WORDS = Set.of(
            "chuong", "chapter", "bai", "lesson", "phan", "part", "muc", "section", "cac", "cua", "va",
            "trong", "voi", "cho", "mot", "nhung", "nay", "the", "and", "for", "with", "into", "from",
            "gioi", "thieu", "introduction", "tong", "quan", "overview", "hieu", "ve", "hoc", "toi",
            "muon", "tim", "giai", "thich", "what", "how", "why", "la", "gi");

    private final ChapterTitles chapters;

    DeepStudyCatalogTopics(ChapterTitles chapters) {
        this.chapters = chapters;
    }

    /** Markdown bullets, or "" when the catalog has nothing that follows a matching chapter. */
    String topics(String courseId, String concept, String question) {
        List<String> titles;
        try {
            titles = chapters.titles(courseId);
        } catch (RuntimeException unavailable) {
            return "";
        }
        if (titles == null || titles.isEmpty()) {
            return "";
        }
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(titles.stream()
                .filter(title -> title != null && !title.isBlank())
                .map(String::strip)
                .toList()));
        Set<String> wanted = words((concept == null ? "" : concept) + " " + (question == null ? "" : question));
        int best = -1;
        int bestScore = 0;
        for (int index = 0; index < distinct.size(); index++) {
            Set<String> shared = words(distinct.get(index));
            shared.retainAll(wanted);
            if (shared.size() > bestScore) {
                best = index;
                bestScore = shared.size();
            }
        }
        if (best < 0) {
            return "";
        }
        StringBuilder bullets = new StringBuilder();
        for (int index = best + 1; index < distinct.size() && index <= best + MAX_TOPICS; index++) {
            if (!bullets.isEmpty()) {
                bullets.append('\n');
            }
            bullets.append("- ").append(distinct.get(index));
        }
        return bullets.toString();
    }

    static Set<String> words(String text) {
        String folded = Normalizer.normalize(text == null ? "" : text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
        Set<String> words = new LinkedHashSet<>();
        for (String word : folded.split("[^\\p{L}\\p{N}_]+")) {
            if (word.length() >= 3 && !STOP_WORDS.contains(word)) {
                words.add(word);
            }
        }
        return words;
    }
}
