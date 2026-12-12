package com.ragapi.harness.answer.grounding.verification;

import java.util.regex.Pattern;

/**
 * One piece of tutor content the grounding check judges on its own: a sentence, a fenced code
 * block, a formula block, a table row, a quiz item or a whole exercise. The id (C1, C2, ...) is
 * assigned by the application, never by the model, so a verdict names exactly what it judged.
 *
 * @param text    the exact text the student would read
 * @param context text shown to the checker to read the unit, never delivered with it
 *                (the header row of a table row); null when the unit reads on its own
 */
public record VerificationUnit(String id, Kind kind, String text, String context) {

    /**
     * A number, inline code, or an identifier written like code: CamelCase (MovieExec), a dotted
     * name (javax.servlet, web.xml), or a name with _ or # (printer_id, cert#).
     */
    private static final Pattern SPECIFIC_VALUE =
            Pattern.compile("\\p{N}|`|\\p{Ll}\\p{Lu}|\\p{L}\\.\\p{L}|[\\p{L}\\p{N}][_#]|[_#][\\p{L}\\p{N}]");
    /** Headings and list numbers ("2.", "**1.1.") are layout, not values. */
    private static final Pattern LAYOUT = Pattern.compile(
            "(?m)^[ \\t]*(?:#{1,6}[ \\t].*$|[*_]*\\d{1,3}(?:\\.\\d{1,3})*[.)][ \\t]+)");

    public enum Kind {
        STATEMENT(null, true),
        CODE_BLOCK("code", false),
        FORMULA("formula", false),
        TABLE_ROW("table row", false),
        QUIZ_ITEM("quiz item", false),
        STUDY_TOPIC("study topic", false),
        EXERCISE("exercise", true);

        private final String tag;
        private final boolean mayStateNoFact;

        Kind(String tag, boolean mayStateNoFact) {
            this.tag = tag;
            this.mayStateNoFact = mayStateNoFact;
        }

        /**
         * A sentence or an exercise instruction can state no fact ("Hãy thử viết..."). Code, a
         * formula, a table row and a quiz item always state something, so "no claim" is not
         * accepted for them.
         */
        public boolean mayStateNoFact() {
            return mayStateNoFact;
        }
    }

    /**
     * True when the unit names a number or a code-like identifier. Such a unit states something
     * specific, so a checker's "no claim" for it is not accepted: it must be supported.
     */
    public boolean namesSpecificValue() {
        return SPECIFIC_VALUE.matcher(LAYOUT.matcher(text).replaceAll("")).find();
    }

    /** The unit as the checker reads it: "[C3] (code) ...". */
    public String render() {
        StringBuilder rendered = new StringBuilder("[").append(id).append("] ");
        if (kind.tag != null) {
            rendered.append('(').append(kind.tag);
            if (context != null) {
                rendered.append("; header ").append(context);
            }
            rendered.append(") ");
        }
        if (text.indexOf('\n') >= 0) {
            rendered.append('\n');
        }
        return rendered.append(text).toString();
    }
}
