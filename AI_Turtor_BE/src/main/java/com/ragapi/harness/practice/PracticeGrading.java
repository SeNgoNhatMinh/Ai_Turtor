package com.ragapi.harness.practice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Grades a submitted guided practice against the answer key written with its lesson.
 *
 * <p>Empty or placeholder answers and answers that match the key are decided here,
 * without a model. Only the remaining answers go to one short judging prompt that
 * sees the key, never a fresh retrieval, and judges meaning rather than wording.
 * The verdicts are final: the tutor then explains them, it does not regrade.
 */
public final class PracticeGrading {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern VALUES_BLOCK = Pattern.compile(
            "(?ms)^\\s*Giá trị từng chỗ đã điền:\\s*\\n(.*?)(?=\\n\\s*\\n|\\z)");
    private static final Pattern VALUE_LINE = Pattern.compile("(?m)^\\s*-\\s*Chỗ\\s+(\\d{1,2})\\s*:\\s?(.*)$");
    private static final Pattern EXPECTED_COUNT = Pattern.compile("(?imu)^\\s*Số chỗ cần chấm:\\s*(\\d+)\\s*$");
    /** "aaa", "nnnn": one letter typed again and again. Digits stay answers ("111" is binary). */
    private static final Pattern REPEATED_LETTER = Pattern.compile("([a-z])\\1{2,}");
    /**
     * "I don't know" and keyboard filler, which the review prompt calls "Chưa điền".
     * Words that can be real answers ("null", "pass", "none", "không") are not here.
     */
    private static final Set<String> PLACEHOLDERS = Set.of(
            "abc", "abcd", "asd", "asdf", "qwe", "qwerty", "xyz", "idk",
            "khong biet", "ko biet", "k biet", "kh biet", "khong ro", "chua biet", "khong hieu",
            "deo biet", "dell biet", "chiu", "bo qua");

    private PracticeGrading() {
    }

    public enum Status { CORRECT, INCORRECT, EMPTY }

    public record Grade(int index, Status status, String reason) {
        public String label() {
            return switch (status) {
                case CORRECT -> "Đúng";
                case INCORRECT -> "Chưa đúng";
                case EMPTY -> "Chưa điền";
            };
        }
    }

    // ---- reading the submission ------------------------------------------------

    /** The value of each blank in a finished-work review, keyed by blank number. */
    public static Map<Integer, String> studentValues(String reviewQuestion) {
        Map<Integer, String> values = new LinkedHashMap<>();
        if (reviewQuestion == null) return values;
        Matcher block = VALUES_BLOCK.matcher(reviewQuestion);
        if (!block.find()) return values;
        Matcher line = VALUE_LINE.matcher(block.group(1));
        while (line.find()) {
            values.putIfAbsent(Integer.parseInt(line.group(1)), line.group(2).strip());
        }
        return values;
    }

    /** "Số chỗ cần chấm: N" of the review, or -1 when the submission does not say. */
    public static int expectedCount(String reviewQuestion) {
        if (reviewQuestion == null) return -1;
        Matcher count = EXPECTED_COUNT.matcher(reviewQuestion);
        if (!count.find()) return -1;
        try {
            return Integer.parseInt(count.group(1));
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    // ---- grading ---------------------------------------------------------------

    /**
     * Decides every blank that needs no judgement: empty or placeholder values and
     * values that match the key. Blanks that still need a judgement are absent.
     */
    public static Map<Integer, Grade> decideWithoutModel(
            List<PracticeAnswerKey.Item> key, Map<Integer, String> values, GuidedPracticeBlanks.Practice practice) {
        Map<Integer, Grade> grades = new LinkedHashMap<>();
        for (PracticeAnswerKey.Item item : key) {
            String value = values.getOrDefault(item.index(), "");
            if (isPlaceholder(value)) {
                grades.put(item.index(), new Grade(item.index(), Status.EMPTY, emptyHint(practice, item.index())));
            } else if (matchesKey(value, item)) {
                grades.put(item.index(), new Grade(item.index(), Status.CORRECT, "Khớp với đáp án của bài."));
            }
        }
        return grades;
    }

    static boolean isPlaceholder(String value) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) return true;
        String plain = fold(text);
        if (plain.isEmpty()) return true;  // only punctuation, dots or symbols
        if (PLACEHOLDERS.contains(plain)) return true;
        String compact = plain.replace(" ", "");
        return compact.length() <= 6 && REPEATED_LETTER.matcher(compact).matches();
    }

    static boolean matchesKey(String value, PracticeAnswerKey.Item item) {
        String student = compact(value);
        if (student.isEmpty()) return false;
        if (student.equals(compact(item.expected()))) return true;
        for (String accepted : item.accept()) {
            if (student.equals(compact(accepted))) return true;
        }
        return false;
    }

    /**
     * Judges the blanks {@link #decideWithoutModel} left open. Meaning counts, not
     * wording: a synonym, the other language, extra correct detail or equivalent code
     * is correct.
     */
    public static String judgePrompt(List<PracticeAnswerKey.Item> key, Map<Integer, String> values,
                                     GuidedPracticeBlanks.Practice practice, List<Integer> pending) {
        StringBuilder items = new StringBuilder();
        for (PracticeAnswerKey.Item item : key) {
            if (!pending.contains(item.index())) continue;
            items.append("- index ").append(item.index()).append('\n')
                    .append("  blank in the exercise: ").append(blankLine(practice, item.index())).append('\n')
                    .append("  expected (from the lesson): ").append(item.expected()).append('\n');
            if (!item.accept().isEmpty()) {
                items.append("  also correct: ").append(String.join(" | ", item.accept())).append('\n');
            }
            if (!item.point().isBlank()) {
                items.append("  key idea: ").append(item.point()).append('\n');
            }
            items.append("  student's answer: ").append(cut(values.getOrDefault(item.index(), ""), 300)).append('\n');
        }
        return """
                Grade a student's fill-in answers against the ANSWER KEY written together with the
                exercise, from the lesson the student just studied.
                For each item decide:
                - CORRECT: the answer means the same as the expected answer, one of the "also correct"
                  answers or the key idea: other wording, a synonym, Vietnamese instead of English (or the
                  reverse), extra correct detail, a small typo, or equivalent code all count.
                - INCORRECT: it contradicts the key, names a different concept, or misses the key idea.
                Judge meaning, never wording. Do not use outside knowledge to fail an answer the key
                supports. If an on-topic answer agrees with the key idea, choose CORRECT.
                Return ONLY JSON, no Markdown:
                {"grades":[{"index":1,"status":"CORRECT|INCORRECT","reason":"one short Vietnamese sentence"}]}
                For INCORRECT, the reason says what the lesson's answer is. Include every listed index once.

                ITEMS:
                %s""".formatted(items.toString().stripTrailing());
    }

    /** The judged grades, or an empty map when the reply is not complete. */
    public static Map<Integer, Grade> parseJudgement(String raw, List<Integer> pending) {
        Map<Integer, Grade> grades = new LinkedHashMap<>();
        if (raw == null || pending == null || pending.isEmpty()) return grades;
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end < start) return grades;
        try {
            JsonNode list = JSON.readTree(raw.substring(start, end + 1)).path("grades");
            if (!list.isArray()) return Map.of();
            for (JsonNode node : list) {
                int index = node.path("index").asInt(-1);
                if (!pending.contains(index) || grades.containsKey(index)) continue;
                String status = node.path("status").asText("").strip().toUpperCase(Locale.ROOT);
                Status verdict = switch (status) {
                    case "CORRECT" -> Status.CORRECT;
                    case "INCORRECT" -> Status.INCORRECT;
                    default -> null;
                };
                if (verdict == null) return Map.of();
                String reason = node.path("reason").asText("").replaceAll("[\\r\\n]+", " ").strip();
                grades.put(index, new Grade(index, verdict, cut(reason, 220)));
            }
        } catch (RuntimeException | java.io.IOException invalid) {
            return Map.of();
        }
        return grades.keySet().containsAll(pending) ? grades : Map.of();
    }

    /** The grading section every review starts with, in the format the review checks parse. */
    public static String gradingSection(List<Grade> grades) {
        StringBuilder section = new StringBuilder("## 1. Chỗ điền\n");
        for (Grade grade : grades) {
            section.append("- Chỗ ").append(grade.index()).append(": ").append(grade.label()).append('.');
            if (grade.reason() != null && !grade.reason().isBlank()) {
                section.append(' ').append(grade.reason().strip());
            }
            section.append('\n');
        }
        return section.toString().stripTrailing();
    }

    public static boolean allCorrect(List<Grade> grades) {
        return grades != null && !grades.isEmpty() && grades.stream().allMatch(grade -> grade.status() == Status.CORRECT);
    }

    /**
     * Facts for the tutor that explains a graded submission: each verdict is final,
     * a wrong blank comes with the lesson's answer, an empty one only with its hint.
     */
    public static String fixedGradesForTutor(List<Grade> grades, List<PracticeAnswerKey.Item> key,
                                             GuidedPracticeBlanks.Practice practice) {
        Map<Integer, PracticeAnswerKey.Item> byIndex = new LinkedHashMap<>();
        key.forEach(item -> byIndex.put(item.index(), item));
        StringBuilder text = new StringBuilder();
        for (Grade grade : grades) {
            text.append("- Chỗ ").append(grade.index()).append(": ").append(grade.label());
            PracticeAnswerKey.Item item = byIndex.get(grade.index());
            if (grade.status() == Status.INCORRECT && item != null) {
                text.append(" — đáp án theo bài: ").append(item.expected());
            } else if (grade.status() == Status.EMPTY) {
                String hint = practice == null ? "" : blankHint(practice, grade.index());
                if (!hint.isBlank()) text.append(" — gợi ý: ").append(hint);
            }
            text.append('\n');
        }
        return text.toString().stripTrailing();
    }

    // ---- helpers ---------------------------------------------------------------

    private static String emptyHint(GuidedPracticeBlanks.Practice practice, int index) {
        String hint = practice == null ? "" : blankHint(practice, index);
        return hint.isBlank()
                ? "Chỗ này chưa có câu trả lời; xem lại phần giải thích trong bài rồi thử điền."
                : "Chỗ này chưa có câu trả lời. Gợi ý: " + hint + ".";
    }

    private static String blankHint(GuidedPracticeBlanks.Practice practice, int index) {
        return practice.blanks().stream()
                .filter(blank -> blank.index() == index)
                .map(GuidedPracticeBlanks.Blank::hint)
                .findFirst()
                .orElse("");
    }

    private static String blankLine(GuidedPracticeBlanks.Practice practice, int index) {
        if (practice == null || practice.blanks().isEmpty()) return "(free answer to the whole exercise)";
        return practice.blanks().stream()
                .filter(blank -> blank.index() == index)
                .map(GuidedPracticeBlanks.Blank::line)
                .findFirst()
                .orElse("[[" + index + "]]");
    }

    /** Lower case, no Vietnamese tone marks, letters and digits separated by single spaces. */
    static String fold(String value) {
        String text = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
        return text.replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /** {@link #fold} without spaces: "doFilter()" and "do filter" compare equal. */
    static String compact(String value) {
        return fold(value).replace(" ", "");
    }

    private static String cut(String text, int max) {
        String value = text == null ? "" : text.strip();
        return value.length() <= max ? value : value.substring(0, max);
    }
}
