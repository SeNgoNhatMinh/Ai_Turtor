package com.ragapi.harness.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Removes the sentences a grounding check found unsupported by the course material.
 * Only exact matches (whitespace-insensitive, within one line) are removed, so a paraphrased or
 * misquoted sentence from the checker never cuts a wrong part of the answer. Code blocks and
 * headings are left alone.
 */
public final class UnsupportedSentenceRemover {

    private static final int MIN_SENTENCE_CHARS = 12;
    private static final Pattern EMPTY_ITEM = Pattern.compile("^[ \\t]*(?:[-*+]|\\d+[.)])?[ \\t]*(?:\\*\\*[ \\t]*\\*\\*)?[ \\t]*$");
    private static final Pattern EMPTY_TABLE_ROW = Pattern.compile("^[ \\t]*\\|(?:[ \\t]*\\|)+[ \\t]*$");

    private UnsupportedSentenceRemover() {
    }

    public record Result(String markdown, int removed) {
    }

    public static Result remove(String markdown, List<String> sentences) {
        if (markdown == null || markdown.isBlank() || sentences == null || sentences.isEmpty()) {
            return new Result(markdown, 0);
        }
        List<Pattern> patterns = new ArrayList<>();
        for (String sentence : sentences) {
            if (sentence != null && sentence.strip().length() >= MIN_SENTENCE_CHARS) {
                patterns.add(Pattern.compile(whitespaceInsensitive(sentence.strip())));
            }
        }
        int removed = 0;
        boolean inCode = false;
        List<String> kept = new ArrayList<>();
        for (String line : markdown.split("\\R", -1)) {
            if (line.stripLeading().startsWith("```")) {
                inCode = !inCode;
                kept.add(line);
                continue;
            }
            if (inCode || line.stripLeading().startsWith("#")) {
                kept.add(line);
                continue;
            }
            String edited = line;
            for (Pattern pattern : patterns) {
                var matcher = pattern.matcher(edited);
                if (matcher.find()) {
                    edited = matcher.replaceAll("");
                    removed++;
                }
            }
            if (!edited.equals(line) && (EMPTY_ITEM.matcher(edited).matches() || EMPTY_TABLE_ROW.matcher(edited).matches())) {
                continue;
            }
            kept.add(edited.equals(line) ? line : edited.stripTrailing());
        }
        String cleaned = String.join("\n", kept).replaceAll("\\n{3,}", "\n\n").strip();
        return new Result(cleaned, removed);
    }

    private static String whitespaceInsensitive(String sentence) {
        StringBuilder regex = new StringBuilder();
        for (String word : sentence.split("\\s+")) {
            if (word.isEmpty()) continue;
            if (!regex.isEmpty()) regex.append("[ \\t]+");
            regex.append(Pattern.quote(word));
        }
        return regex.append("[ \\t]*").toString();
    }
}
