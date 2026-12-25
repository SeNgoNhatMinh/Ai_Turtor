package com.ragapi.harness.practice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The "Bài tập có hướng dẫn" exercise of a lesson and its blanks, numbered exactly
 * as the student's screen numbers them.
 *
 * <p>This is a port of {@code extractGuidedPractice} in the frontend
 * ({@code features/student/chat/guidedPracticeFill.js}). The answer key is written
 * per blank number and the student's values come back per blank number, so both
 * sides must find the same section and count the same blanks. Change them together.
 */
public final class GuidedPracticeBlanks {

    private static final Pattern SECTION_HEADING = Pattern.compile(
            "(?iu)^(#{1,6})\\s+(?:\\d+\\.\\s*)?bài tập có hướng dẫn\\s*$");
    private static final Pattern SECTION_END = Pattern.compile(
            "(?iu)^(#{1,6})\\s+(?:\\d+\\.\\s*)?(?:lưu ý để học tốt hơn|kiến thức bổ sung|tự thực hành"
                    + "|kiểm tra hiểu|understanding check|quiz tự luyện|học chuyên sâu|nguồn tài liệu"
                    + "|bài tiếp theo|gợi ý học tập)\\b");
    private static final Pattern FENCE = Pattern.compile("```[^\\n]*\\n([\\s\\S]*?)```");
    /** Same alternatives as the frontend BLANK pattern. */
    static final Pattern BLANK = Pattern.compile(
            "(?i)_{3,}|【\\s*】|\\[\\s*(?:\\.{2,}|blank)\\s*\\]|\\bTODO\\b");
    private static final Pattern HINT = Pattern.compile("(?iu)\\(\\s*gợi ý\\s*:\\s*([^)]{1,160})\\)");

    private GuidedPracticeBlanks() {
    }

    /** One blank: its 1-based number and the exercise line that holds it, marked [[n]]. */
    public record Blank(int index, String line) {
        /** The "(gợi ý: …)" text written next to this blank, or "". */
        public String hint() {
            Matcher hint = HINT.matcher(line == null ? "" : line);
            return hint.find() ? hint.group(1).strip() : "";
        }
    }

    /**
     * @param section     the whole section, heading included
     * @param blankSource the text the student fills in
     * @param blanks      the blanks in screen order; empty for a free-answer exercise
     */
    public record Practice(String section, String blankSource, List<Blank> blanks) {
        public int blankCount() {
            return blanks.size();
        }

        /**
         * How many answers the student sends back. A free-answer exercise without
         * blanks still gets one answer box, as on the student's screen.
         */
        public int answerCount() {
            return Math.max(1, blanks.size());
        }

        /** The exercise with every blank replaced by its number: [[1]], [[2]] … */
        public String numberedExercise() {
            if (blanks.isEmpty()) return blankSource;
            Matcher blank = BLANK.matcher(blankSource);
            StringBuilder numbered = new StringBuilder();
            int index = 0;
            while (blank.find()) {
                index++;
                blank.appendReplacement(numbered, Matcher.quoteReplacement("[[" + index + "]]"));
            }
            blank.appendTail(numbered);
            return numbered.toString();
        }
    }

    public static Optional<Practice> extract(String markdown) {
        if (markdown == null || markdown.isBlank()) return Optional.empty();
        List<String> lines = Arrays.asList(markdown.split("\\r?\\n", -1));
        int start = -1;
        for (int index = 0; index < lines.size(); index++) {
            if (SECTION_HEADING.matcher(lines.get(index).strip()).matches()) {
                start = index;
                break;
            }
        }
        if (start < 0) return Optional.empty();
        int end = lines.size();
        for (int index = start + 1; index < lines.size(); index++) {
            if (SECTION_END.matcher(lines.get(index).strip()).find()) {
                end = index;
                break;
            }
        }
        String section = String.join("\n", lines.subList(start, end)).strip();
        String body = String.join("\n", lines.subList(start + 1, end)).strip();
        Matcher fence = FENCE.matcher(body);
        String code = fence.find() ? fence.group(1).replaceFirst("\\n$", "") : "";
        String blankSource = !code.isEmpty() && BLANK.matcher(code).find() ? code : "";
        if (blankSource.isEmpty()) blankSource = fillableBody(body);
        if (blankSource.isEmpty()) blankSource = code;
        if (blankSource.isEmpty()) blankSource = body;
        return Optional.of(new Practice(section, blankSource, blanks(blankSource)));
    }

    private static String fillableBody(String body) {
        return body.replace("\\n", "\n")
                .replaceAll("```[^\\n]*\\n?", "")
                .replace("```", "")
                .strip();
    }

    private static List<Blank> blanks(String source) {
        List<int[]> spans = new ArrayList<>();
        Matcher blank = BLANK.matcher(source);
        while (blank.find()) spans.add(new int[]{blank.start(), blank.end()});
        List<Blank> result = new ArrayList<>();
        for (int position = 0; position < spans.size(); position++) {
            int[] span = spans.get(position);
            int lineStart = source.lastIndexOf('\n', span[0] - 1) + 1;
            int lineEnd = source.indexOf('\n', span[1]);
            if (lineEnd < 0) lineEnd = source.length();
            String line = source.substring(lineStart, span[0]) + "[[" + (position + 1) + "]]"
                    + source.substring(span[1], lineEnd);
            result.add(new Blank(position + 1, BLANK.matcher(line).replaceAll("____").strip()));
        }
        return List.copyOf(result);
    }
}
