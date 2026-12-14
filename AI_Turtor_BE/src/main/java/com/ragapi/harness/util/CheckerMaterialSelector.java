package com.ragapi.harness.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Picks the material a grounding checker reads. The retrieved material is often longer than the
 * checker's prompt budget, and its opening part may hold none of the passages the answer used
 * (PRJ301 "Servlet là gì?" was judged "not covered" from the wrong part). Passages are ranked by
 * how many of the answer's words they contain, the best ones are kept within the budget, and they
 * are returned in their original order.
 */
public final class CheckerMaterialSelector {

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_]{4,}");
    private static final int PASSAGE_CHARS = 1_800;

    private CheckerMaterialSelector() {
    }

    public static String select(List<String> passages, String answer, String question, int budget) {
        return String.join("\n\n", selectPassages(passages, answer, question, budget));
    }

    /** The chosen passages, each cut to at most 1,800 characters, in their original order. */
    public static List<String> selectPassages(List<String> passages, String answer, String question, int budget) {
        if (passages == null || passages.isEmpty()) return List.of();
        Set<String> wanted = words(answer + "\n" + (question == null ? "" : question));
        record Ranked(int index, String text, long score) {
        }
        List<Ranked> ranked = new ArrayList<>();
        for (int index = 0; index < passages.size(); index++) {
            String passage = passages.get(index);
            if (passage == null || passage.isBlank()) continue;
            String text = passage.strip();
            if (text.length() > PASSAGE_CHARS) text = text.substring(0, PASSAGE_CHARS);
            Set<String> found = words(text);
            long score = found.stream().filter(wanted::contains).count();
            ranked.add(new Ranked(index, text, score));
        }
        ranked.sort(Comparator.comparingLong(Ranked::score).reversed().thenComparingInt(Ranked::index));
        List<Ranked> chosen = new ArrayList<>();
        int used = 0;
        for (Ranked passage : ranked) {
            int cost = passage.text().length() + 2;
            if (used + cost > budget) continue;
            chosen.add(passage);
            used += cost;
        }
        chosen.sort(Comparator.comparingInt(Ranked::index));
        return chosen.stream().map(Ranked::text).toList();
    }

    static Set<String> words(String text) {
        Set<String> words = new HashSet<>();
        if (text == null) return words;
        Matcher matcher = WORD.matcher(Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
        while (matcher.find()) words.add(matcher.group());
        return words;
    }
}
