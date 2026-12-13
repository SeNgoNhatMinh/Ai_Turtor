package com.ragapi.harness.turn;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks for the structure a teaching strategy asks for in the delivered answer. It observes
 * shape only (numbered steps, an example, a table), never whether the teaching was good; a
 * strategy without a structural signature returns null rather than a guess.
 */
public final class StrategyAdherenceDetector {

    /** A numbered step that is not a heading: "1. …", "2) …", "Bước 3", "Step 4". */
    private static final Pattern STEP_LINE = Pattern.compile(
            "(?m)^(?!\\s*#)\\s*(?:[-*]\\s+)?(?:\\*\\*)?(?:\\d{1,2}[.)]\\s+\\S|(?:bước|buoc|step)\\s*\\d{1,2})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TABLE_SEPARATOR = Pattern.compile("(?m)^\\s*\\|?\\s*:?-{3,}:?\\s*(?:\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$");
    private static final String CODE_FENCE = "```";
    private static final List<String> EXAMPLE_MARKERS = List.of(
            "vi du", "minh hoa", "so do", "example", "for instance", "diagram", "chang han");
    private static final List<String> GENERAL_MARKERS = List.of(
            "dinh nghia", "khai niem", "tong quat", "quy tac", "nguyen tac", "noi chung", "definition",
            "in general", "rule");
    private static final List<String> COMPARISON_MARKERS = List.of(
            "so sanh", "khac nhau", "phan biet", "khac voi", "giong nhau", "vs", "versus", "comparison",
            "compared", "difference");
    private static final List<String> WALKTHROUGH_MARKERS = List.of(
            "dong", "line", "khoi", "block", "cau lenh", "statement");

    private StrategyAdherenceDetector() {
    }

    /** True or false for a strategy with a structural signature; null for any other strategy or no answer. */
    public static Boolean observe(String strategyCode, String answer) {
        if (strategyCode == null || answer == null || answer.isBlank()) {
            return null;
        }
        String folded = TurnText.fold(answer);
        return switch (strategyCode.trim().toUpperCase(Locale.ROOT)) {
            case "STEP_BY_STEP" -> countSteps(answer) >= 2;
            case "VISUAL_EXAMPLES" -> answer.contains(CODE_FENCE) || hasTable(answer)
                    || TurnText.hasAny(folded, EXAMPLE_MARKERS);
            case "CONCEPT_COMPARISON" -> hasTable(answer) || TurnText.hasAny(folded, COMPARISON_MARKERS);
            case "CONCRETE_TO_ABSTRACT" -> exampleComesFirst(answer, folded);
            case "CODE_WALKTHROUGH" -> answer.contains(CODE_FENCE) && TurnText.hasAny(folded, WALKTHROUGH_MARKERS);
            default -> null;
        };
    }

    static int countSteps(String answer) {
        Matcher steps = STEP_LINE.matcher(answer);
        int count = 0;
        while (steps.find()) {
            count++;
        }
        return count;
    }

    static boolean hasTable(String answer) {
        return TABLE_SEPARATOR.matcher(answer).find();
    }

    /** The first example (marker or code block) comes before the first general statement, or early when there is none. */
    static boolean exampleComesFirst(String answer, String folded) {
        double example = Math.min(
                relativePosition(folded, EXAMPLE_MARKERS),
                answer.contains(CODE_FENCE) ? (double) answer.indexOf(CODE_FENCE) / answer.length() : 2.0);
        if (example > 1.0) {
            return false;
        }
        double general = relativePosition(folded, GENERAL_MARKERS);
        return general > 1.0 ? example <= 0.4 : example < general;
    }

    /** Position of the first marker as a fraction of the text, or 2.0 when none occurs. */
    private static double relativePosition(String folded, List<String> markers) {
        String padded = " " + folded + " ";
        int first = Integer.MAX_VALUE;
        for (String marker : markers) {
            int index = padded.indexOf(" " + marker + " ");
            if (index >= 0) {
                first = Math.min(first, index);
            }
        }
        return first == Integer.MAX_VALUE ? 2.0 : (double) first / Math.max(1, padded.length());
    }
}
