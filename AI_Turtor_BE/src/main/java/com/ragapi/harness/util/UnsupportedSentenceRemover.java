package com.ragapi.harness.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Removes the sentences a grounding check found unsupported by the course material.
 * The checker quotes the start of each sentence (its first words). A sentence of the answer is
 * removed when it begins with that quote, compared without markdown, case or spacing, so a bold
 * term or a list marker does not hide it. Code blocks and headings are left alone, and a quote too
 * short to be specific removes nothing.
 */
public final class UnsupportedSentenceRemover {

    private static final int MIN_QUOTE_CHARS = 12;
    /**
     * A sentence ends at . ! ? or … followed by space, unless a lower-case word follows: "HTML, JSON,
     * XML, … cho trình duyệt" is one sentence. Splitting it once removed the start of a flagged
     * sentence and left "cho trình duyệt." behind.
     */
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?…])\\s++(?!\\p{Ll})");
    private static final Pattern LINE_PREFIX = Pattern.compile("^([ \\t]*(?:>[ \\t]*)*(?:[-*+]|\\d+[.)])?[ \\t]*)");
    private static final Pattern MARKUP = Pattern.compile("\\*\\*|__|`|~~|(?<![\\p{L}\\p{N}])[*_](?=\\S)|(?<=\\S)[*_](?![\\p{L}\\p{N}])");

    private UnsupportedSentenceRemover() {
    }

    public record Result(String markdown, int removed) {
    }

    public static Result remove(String markdown, List<String> quotes) {
        if (markdown == null || markdown.isBlank() || quotes == null || quotes.isEmpty()) {
            return new Result(markdown, 0);
        }
        List<String> keys = new ArrayList<>();
        for (String quote : quotes) {
            String key = plain(quote);
            // A quote of a whole sentence ends with its punctuation; the sentence start is what matters.
            key = key.replaceAll("[.!?…:;,]+$", "").strip();
            if (key.length() >= MIN_QUOTE_CHARS) keys.add(key);
        }
        if (keys.isEmpty()) return new Result(markdown, 0);

        int removed = 0;
        boolean inCode = false;
        List<String> kept = new ArrayList<>();
        for (String line : markdown.split("\\R", -1)) {
            String trimmed = line.stripLeading();
            if (trimmed.startsWith("```")) {
                inCode = !inCode;
                kept.add(line);
                continue;
            }
            if (inCode || trimmed.startsWith("#") || trimmed.startsWith("|") || trimmed.isEmpty()) {
                kept.add(line);
                continue;
            }
            var prefixMatcher = LINE_PREFIX.matcher(line);
            String prefix = prefixMatcher.find() ? prefixMatcher.group(1) : "";
            String body = line.substring(prefix.length());
            List<String> sentences = new ArrayList<>(List.of(SENTENCE_END.split(body)));
            int before = sentences.size();
            sentences.removeIf(sentence -> {
                String text = plain(sentence);
                return keys.stream().anyMatch(text::startsWith);
            });
            if (sentences.size() == before) {
                kept.add(line);
                continue;
            }
            removed += before - sentences.size();
            if (!sentences.isEmpty()) {
                kept.add(prefix + String.join(" ", sentences));
            }
        }
        String cleaned = String.join("\n", kept).replaceAll("\\n{3,}", "\n\n").strip();
        return new Result(cleaned, removed);
    }

    /** Text without markdown, accents kept, NFC, lower case, single spaces. */
    static String plain(String value) {
        if (value == null) return "";
        String text = Normalizer.normalize(value, Normalizer.Form.NFC);
        text = MARKUP.matcher(text).replaceAll("");
        text = text.replaceAll("[\\u00A0\\u2007\\u202F]", " ").replace('‑', '-');
        return text.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }
}
