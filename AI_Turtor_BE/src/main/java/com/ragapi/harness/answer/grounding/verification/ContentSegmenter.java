package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.answer.grounding.verification.SegmentedContent.Block;
import com.ragapi.harness.answer.grounding.verification.SegmentedContent.Line;
import com.ragapi.harness.answer.grounding.verification.SegmentedContent.Prose;
import com.ragapi.harness.answer.grounding.verification.SegmentedContent.Structure;
import com.ragapi.harness.answer.grounding.verification.VerificationUnit.Kind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits tutor content into verification units without a model call. A sentence is a unit;
 * a fenced code block, a $$ formula block and a table row are one unit each, so they are kept
 * or removed whole. Ids run C1, C2, ... across everything one segmenter splits, so a lesson's
 * quiz and exercise can be checked together without clashing ids.
 */
public final class ContentSegmenter {

    /**
     * A sentence ends at . ! ? or … followed by space, unless a lower-case word follows: "HTML, JSON,
     * XML, … cho trình duyệt" is one sentence.
     */
    static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?…])\\s++(?!\\p{Ll})");
    /** "1.", "1.1.", "**2.3." or "(4.": a numbering label, never a sentence of its own. */
    private static final Pattern NUMBER_LABEL = Pattern.compile("[*_(\\[]*\\d{1,3}(?:\\.\\d{1,3})*\\.");
    /** Indentation, quote markers and a list marker followed by a space. */
    private static final Pattern LINE_PREFIX =
            Pattern.compile("^([ \\t]*(?:>[ \\t]*)*(?:(?:[-*+]|\\d{1,3}[.)])[ \\t]+)?)");
    private static final Pattern LIST_ITEM = Pattern.compile("^[ \\t]*(?:>[ \\t]*)*(?:[-*+]|\\d{1,3}[.)])[ \\t]+");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})(?:[ \\t]|$)");
    private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$");
    private static final Pattern TABLE_SEPARATOR =
            Pattern.compile("^\\s*\\|?\\s*:?-{3,}:?\\s*(?:\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$");
    /** "Q1." anywhere (Worker 2's layout) or "Câu 1:" at a line start. */
    private static final Pattern QUIZ_ITEM_START = Pattern.compile(
            "(?im)(?:^[ \\t]*(?:#{1,6}[ \\t]*)?\\*{0,2}[ \\t]*Câu[ \\t]*\\d+[ \\t]*[.:)])|(?<![\\p{L}\\p{N}])\\*{0,2}Q\\d+\\.");
    private static final String FORMULA_FENCE = "$$";

    private int lastId;

    /** identifyVerificationUnits for a lesson: sentences, code and formula blocks, table rows. */
    public SegmentedContent lesson(String markdown) {
        List<Line> lines = new ArrayList<>();
        if (markdown == null || markdown.isBlank()) {
            return new SegmentedContent(markdown, lines);
        }
        String[] raw = markdown.split("\\R", -1);
        int index = 0;
        while (index < raw.length) {
            String line = raw[index];
            String trimmed = line.strip();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                index = fencedBlock(raw, index, trimmed.substring(0, 3), Kind.CODE_BLOCK, lines);
            } else if (trimmed.startsWith(FORMULA_FENCE)) {
                index = formulaBlock(raw, index, lines);
            } else if (trimmed.startsWith("|")) {
                index = table(raw, index, lines);
            } else {
                lines.add(lineOf(line, trimmed));
                index++;
            }
        }
        return new SegmentedContent(markdown, lines);
    }

    /** One unit per quiz item (question, options, marked answer, explanation); the whole quiz when items are not marked. */
    public List<VerificationUnit> quizItems(String quiz) {
        List<VerificationUnit> items = new ArrayList<>();
        if (quiz == null || quiz.isBlank()) {
            return items;
        }
        String text = quiz.strip();
        List<Integer> starts = new ArrayList<>();
        Matcher start = QUIZ_ITEM_START.matcher(text);
        while (start.find()) {
            starts.add(start.start());
        }
        if (starts.isEmpty()) {
            items.add(unit(Kind.QUIZ_ITEM, text, null));
            return items;
        }
        // An introduction before the first item belongs to it.
        starts.set(0, 0);
        for (int index = 0; index < starts.size(); index++) {
            int end = index + 1 < starts.size() ? starts.get(index + 1) : text.length();
            String item = text.substring(starts.get(index), end).strip();
            if (!item.isEmpty()) {
                items.add(unit(Kind.QUIZ_ITEM, item, null));
            }
        }
        return items;
    }

    /** A written exercise is one unit: with a sentence cut out it no longer works. */
    public VerificationUnit exercise(String practice) {
        return unit(Kind.EXERCISE, practice == null ? "" : practice.strip(), null);
    }

    /** The worker's normalized list has one complete Markdown bullet per suggested topic. */
    public List<VerificationUnit> studyTopics(String topics) {
        return topics.lines().filter(line -> !line.isBlank())
                .map(line -> unit(Kind.STUDY_TOPIC, line, null)).toList();
    }

    private Line lineOf(String line, String trimmed) {
        if (trimmed.isEmpty()) {
            return new Structure(line, 0, List.of());
        }
        Matcher heading = HEADING.matcher(line);
        if (heading.find()) {
            return new Structure(line, heading.group(1).length(), List.of());
        }
        if (RULE.matcher(line).matches()) {
            return new Structure(line, 0, List.of());
        }
        Matcher prefixMatcher = LINE_PREFIX.matcher(line);
        String prefix = prefixMatcher.find() ? prefixMatcher.group(1) : "";
        String body = line.substring(prefix.length());
        if (body.isBlank()) {
            return new Structure(line, 0, List.of());
        }
        List<VerificationUnit> sentences = new ArrayList<>();
        for (String sentence : sentences(body)) {
            if (!sentence.isBlank()) {
                sentences.add(unit(Kind.STATEMENT, sentence, null));
            }
        }
        return new Prose(prefix, LIST_ITEM.matcher(line).find(), sentences);
    }

    /**
     * The sentences of one line. A sentence never ends inside inline code: "(`<%= ... %>`)" once
     * became two units, and removing one of them left "`<%= ..." with its code span cut open.
     * A numbering label is not a sentence: "**1.1. Yêu cầu từ trình duyệt**" once became the units
     * "**1.1." and "Yêu cầu từ trình duyệt**"; the label, a bare number, was removed and the
     * student saw a heading with its numbering gone and its bold cut open.
     */
    static List<String> sentences(String body) {
        String masked = maskInlineCode(body);
        List<String> sentences = new ArrayList<>();
        Matcher end = SENTENCE_END.matcher(masked);
        int start = 0;
        while (end.find()) {
            if (NUMBER_LABEL.matcher(body.substring(start, end.start()).strip()).matches()) {
                continue;
            }
            sentences.add(body.substring(start, end.start()));
            start = end.end();
        }
        sentences.add(body.substring(start));
        return sentences;
    }

    /**
     * The text with everything inside each inline code span replaced by letters, keeping its
     * length, so no sentence end is found there. A span opens with a run of backticks and closes at
     * the next run of the same length; an unclosed run is plain text.
     */
    private static String maskInlineCode(String text) {
        char[] masked = text.toCharArray();
        int index = 0;
        while (index < text.length()) {
            if (text.charAt(index) != '`') {
                index++;
                continue;
            }
            int length = backtickRun(text, index);
            int close = closingRun(text, index + length, length);
            if (close < 0) {
                index += length;
                continue;
            }
            Arrays.fill(masked, index + length, close, 'x');
            index = close + length;
        }
        return new String(masked);
    }

    private static int backtickRun(String text, int from) {
        int end = from;
        while (end < text.length() && text.charAt(end) == '`') {
            end++;
        }
        return end - from;
    }

    private static int closingRun(String text, int from, int length) {
        int index = from;
        while (index < text.length()) {
            if (text.charAt(index) == '`') {
                int run = backtickRun(text, index);
                if (run == length) {
                    return index;
                }
                index += run;
            } else {
                index++;
            }
        }
        return -1;
    }

    /** A fenced block up to its closing fence, or to the end when it is never closed. */
    private int fencedBlock(String[] raw, int open, String fence, Kind kind, List<Line> lines) {
        int index = open + 1;
        while (index < raw.length && !raw[index].strip().startsWith(fence)) {
            index++;
        }
        int end = Math.min(index, raw.length - 1);
        lines.add(new Block(unit(kind, String.join("\n", List.of(raw).subList(open, end + 1)), null)));
        return end + 1;
    }

    private int formulaBlock(String[] raw, int open, List<Line> lines) {
        String trimmed = raw[open].strip();
        boolean oneLine = trimmed.length() > FORMULA_FENCE.length() * 2 && trimmed.endsWith(FORMULA_FENCE);
        if (oneLine) {
            lines.add(new Block(unit(Kind.FORMULA, raw[open], null)));
            return open + 1;
        }
        int index = open + 1;
        while (index < raw.length && !raw[index].strip().endsWith(FORMULA_FENCE)) {
            index++;
        }
        int end = Math.min(index, raw.length - 1);
        lines.add(new Block(unit(Kind.FORMULA, String.join("\n", List.of(raw).subList(open, end + 1)), null)));
        return end + 1;
    }

    /** A header row and separator head the data rows; each data row is a unit read with its header. */
    private int table(String[] raw, int first, List<Line> lines) {
        int end = first;
        while (end < raw.length && raw[end].strip().startsWith("|")) {
            end++;
        }
        boolean headed = end - first >= 2 && TABLE_SEPARATOR.matcher(raw[first + 1]).matches();
        int rowsFrom = headed ? first + 2 : first;
        String header = headed ? raw[first].strip() : null;
        List<VerificationUnit> rows = new ArrayList<>();
        for (int index = rowsFrom; index < end; index++) {
            rows.add(unit(Kind.TABLE_ROW, raw[index], header));
        }
        List<String> rowIds = rows.stream().map(VerificationUnit::id).toList();
        if (headed) {
            lines.add(new Structure(raw[first], 0, rowIds));
            lines.add(new Structure(raw[first + 1], 0, rowIds));
        }
        rows.forEach(row -> lines.add(new Block(row)));
        return end;
    }

    private VerificationUnit unit(Kind kind, String text, String context) {
        lastId++;
        return new VerificationUnit("C" + lastId, kind, text, context);
    }
}
