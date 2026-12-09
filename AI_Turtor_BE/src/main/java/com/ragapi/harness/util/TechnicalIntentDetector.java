package com.ragapi.harness.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Structural check for pasted source code: tags, braces, statements, code-like lines.
 * It looks at the shape of the text only; whether a free-text message asks for code help
 * is decided by the course context layer.
 */
public final class TechnicalIntentDetector {

    private static final Pattern MARKUP_TAG = Pattern.compile(
            "<\\s*/?\\s*[a-zA-Z][\\w.-]*(?::[\\w.-]+)?"
    );
    private static final Pattern CLASSIC_JSP = Pattern.compile("<%[=!@-]?");

    private static final String[] CODE_TOKENS = {
            "public class", "public static void", "system.out", "out.println", " return ",
            "@restcontroller", "@service", "@entity", "repository.findbyid", "function ",
            " const ", " let ", " var ",
            "select ", "insert into", "update ", "delete from", "try {", "catch ("
    };

    private TechnicalIntentDetector() {
    }

    public static String normalize(String value) {
        String lower = (value == null ? "" : value).toLowerCase(Locale.ROOT);
        String normalized = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    public static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public static boolean containsCodeSyntax(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (looksLikePastedSource(text)) {
            return true;
        }
        for (String token : CODE_TOKENS) {
            if (text.contains(token)) {
                return true;
            }
        }
        return (text.contains("{") && text.contains("}")) || text.contains("();");
    }

    /** A block of markup or source, not a single tag named in a concept question. */
    private static boolean looksLikePastedSource(String text) {
        if (CLASSIC_JSP.matcher(text).find()) {
            return true;
        }
        int tags = countMarkupTags(text);
        if (text.contains("<!--") && tags >= 2) {
            return true;
        }
        if (tags >= 3) {
            return true;
        }
        if (tags >= 2 && (text.contains("xmlns:") || text.contains("jsp:"))) {
            return true;
        }
        return countCodeLikeLines(text) >= 3;
    }

    private static int countMarkupTags(String text) {
        Matcher matcher = MARKUP_TAG.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static int countCodeLikeLines(String text) {
        int count = 0;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.length() < 2) {
                continue;
            }
            if (trimmed.startsWith("<") || trimmed.startsWith("</") || trimmed.startsWith("<%")
                    || trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("* ")
                    || trimmed.endsWith(";") || trimmed.endsWith("{") || trimmed.endsWith("}")
                    || trimmed.contains("out.println") || trimmed.contains("();")) {
                count++;
            }
        }
        return count;
    }
}
