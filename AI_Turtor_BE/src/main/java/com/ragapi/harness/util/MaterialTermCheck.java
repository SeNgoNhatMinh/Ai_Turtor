package com.ragapi.harness.util;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A non-LLM cross-check for the grounding verdict. The LLM checker reads only part of a long
 * material; this check looks at the WHOLE retrieved material. It compares the specific names
 * in a text (Spring Boot, printer_id, HTTP/2, JSP...) with the material: a sentence whose names
 * all appear in the material is not removed as "unsupported", and an answer made mostly of
 * material names is not escalated as "not covered".
 */
public final class MaterialTermCheck {

    /** Names, identifiers, acronyms, versions: a token with a capital letter, a digit or an underscore. */
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z_][A-Za-z0-9_+#.-]*[A-Za-z0-9_+#]|[A-Za-z]");
    private static final int MIN_TERMS_FOR_COVERAGE = 8;
    private static final double COVERED_SHARE = 0.85;

    private MaterialTermCheck() {
    }

    /** The specific names of a text; the first word of each line or sentence is skipped (capitalised prose). */
    static Set<String> terms(String text) {
        Set<String> terms = new LinkedHashSet<>();
        if (text == null) return terms;
        for (String sentence : text.split("(?<=[.!?:])\\s+|\\R")) {
            Matcher matcher = TOKEN.matcher(sentence);
            boolean first = true;
            while (matcher.find()) {
                String token = matcher.group();
                boolean leading = first && sentence.substring(0, matcher.start()).replaceAll("[\\s\\-*#>|`0-9.)]", "").isEmpty();
                first = false;
                if (leading || token.length() < 3) continue;
                if (token.chars().anyMatch(c -> Character.isUpperCase(c) || Character.isDigit(c) || c == '_')) {
                    terms.add(token.toLowerCase(Locale.ROOT));
                }
            }
        }
        return terms;
    }

    /** True when the sentence names something and every name appears in the material. */
    public static boolean namesOnlyMaterialTerms(String sentence, String material) {
        Set<String> names = terms(sentence);
        if (names.isEmpty() || material == null) return false;
        String haystack = material.toLowerCase(Locale.ROOT);
        return names.stream().allMatch(haystack::contains);
    }

    /** True when the answer names enough things and nearly all of them come from the material. */
    public static boolean mostlyMaterialTerms(String answer, String material) {
        Set<String> names = terms(answer);
        if (names.size() < MIN_TERMS_FOR_COVERAGE || material == null) return false;
        String haystack = material.toLowerCase(Locale.ROOT);
        long found = names.stream().filter(haystack::contains).count();
        return found >= COVERED_SHARE * names.size();
    }

    /** The LLM-flagged sentences that still look unsupported after the whole-material check. */
    public static List<String> stillUnsupported(List<String> flagged, String material) {
        if (flagged == null) return List.of();
        return flagged.stream().filter(sentence -> !namesOnlyMaterialTerms(sentence, material)).toList();
    }
}
