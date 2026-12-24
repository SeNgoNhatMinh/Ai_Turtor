package com.ragapi.harness.practice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The answer key of a guided practice, written from the lesson right after the
 * lesson itself, and kept away from the student.
 *
 * <p>Between generation and persistence the key travels at the end of the answer
 * as one Markdown comment line ({@code [//]: # (practice-answer-key:v1:…)}), the
 * same way quiz keys travel inside the answer. Saving moves it out of the message
 * content into its own field; every student-facing projection strips it as well.
 */
public final class PracticeAnswerKey {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TAG = "practice-answer-key:v1:";
    private static final Pattern MARKER = Pattern.compile(
            "(?m)^[ \\t]*\\[//\\]: # \\(" + Pattern.quote(TAG) + "([A-Za-z0-9_-]*)\\)[ \\t]*$\\n?");
    private static final int MAX_LESSON_CHARS = 7_000;

    private PracticeAnswerKey() {
    }

    /**
     * One blank of the key.
     *
     * @param expected the answer the lesson teaches
     * @param accept   other answers that are just as correct
     * @param point    the idea a correct answer must carry, used to judge free wording
     */
    public record Item(int index, String expected, List<String> accept, String point) {
        public Item {
            expected = expected == null ? "" : expected.strip();
            accept = accept == null ? List.of() : accept.stream()
                    .filter(value -> value != null && !value.isBlank())
                    .map(String::strip)
                    .distinct()
                    .limit(6)
                    .toList();
            point = point == null ? "" : point.strip();
        }
    }

    // ---- transport -------------------------------------------------------------

    /** The answer with its key appended as a hidden Markdown comment; unchanged when there is no key. */
    public static String append(String answer, List<Item> items) {
        if (answer == null || items == null || items.isEmpty()) return answer;
        return strip(answer).stripTrailing() + "\n\n" + marker(items) + "\n";
    }

    static String marker(List<Item> items) {
        return "[//]: # (" + TAG + encode(items) + ")";
    }

    /** The text without any key marker. */
    public static String strip(String text) {
        if (text == null || !text.contains(TAG)) return text;
        return MARKER.matcher(text).replaceAll("").replaceAll("\\n{3,}", "\n\n").stripTrailing();
    }

    /** The encoded payload of the last key marker in the text, or null. */
    public static String payload(String text) {
        if (text == null || !text.contains(TAG)) return null;
        Matcher marker = MARKER.matcher(text);
        String last = null;
        while (marker.find()) last = marker.group(1);
        return last == null || last.isBlank() ? null : last;
    }

    /** A marker line for an encoded payload read back from storage. */
    public static String markerForPayload(String payload) {
        return payload == null || payload.isBlank() ? "" : "[//]: # (" + TAG + payload.strip() + ")";
    }

    public static List<Item> read(String text) {
        return decode(payload(text));
    }

    static String encode(List<Item> items) {
        ArrayNode array = JSON.createArrayNode();
        for (Item item : items) {
            ObjectNode node = array.addObject();
            node.put("i", item.index());
            node.put("a", item.expected());
            ArrayNode accept = node.putArray("alt");
            item.accept().forEach(accept::add);
            node.put("p", item.point());
        }
        byte[] bytes = array.toString().getBytes(StandardCharsets.UTF_8);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static List<Item> decode(String payload) {
        if (payload == null || payload.isBlank()) return List.of();
        try {
            JsonNode array = JSON.readTree(new String(Base64.getUrlDecoder().decode(payload.strip()),
                    StandardCharsets.UTF_8));
            if (!array.isArray()) return List.of();
            List<Item> items = new ArrayList<>();
            for (JsonNode node : array) {
                List<String> accept = new ArrayList<>();
                node.path("alt").forEach(value -> accept.add(value.asText("")));
                items.add(new Item(node.path("i").asInt(-1), node.path("a").asText(""), accept,
                        node.path("p").asText("")));
            }
            return valid(items, items.size()) ? List.copyOf(items) : List.of();
        } catch (RuntimeException | java.io.IOException invalid) {
            return List.of();
        }
    }

    // ---- writing the key -------------------------------------------------------

    /**
     * Asks for the key of the exercise the student will see, from the lesson the
     * student will read. The lesson is the reference: grading later compares the
     * student's answers with this key, not with whatever a new retrieval returns.
     */
    public static String derivationPrompt(GuidedPracticeBlanks.Practice practice, String lesson) {
        int count = practice.answerCount();
        String exercise = practice.blanks().isEmpty()
                ? practice.blankSource() + "\n[[1]] = the student's whole answer to this exercise"
                : practice.numberedExercise();
        return """
                You wrote the LESSON and its guided EXERCISE for a student. Now write the ANSWER KEY
                of that exercise. The exercise has exactly %d answer slot(s), numbered [[1]]..[[%d]].
                For each slot give:
                - "expected": the answer THIS LESSON teaches: a word, a phrase, a code fragment or one
                  short sentence that fits the slot;
                - "accept": up to 4 other answers that are equally correct (synonyms, the Vietnamese or
                  English term, equivalent code);
                - "point": in Vietnamese, the one idea any correct answer must contain.
                Use only what the LESSON states or shows. For an open slot such as "Ý chính của … là [[1]]",
                "expected" is the lesson's own main statement, shortened. Do not invent a stricter answer
                than the lesson teaches.
                Return ONLY JSON, no Markdown:
                {"answers":[{"index":1,"expected":"...","accept":["..."],"point":"..."}]}
                Include every index 1..%d exactly once.

                EXERCISE:
                %s

                LESSON:
                %s
                """.formatted(count, count, count, exercise, cut(lessonWithoutExercise(lesson, practice)));
    }

    /** The key in the model's reply, or an empty list when it is not complete and well formed. */
    public static List<Item> parse(String raw, int count) {
        if (raw == null || raw.isBlank() || count < 1) return List.of();
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end < start) return List.of();
        try {
            JsonNode answers = JSON.readTree(raw.substring(start, end + 1)).path("answers");
            if (!answers.isArray()) return List.of();
            List<Item> items = new ArrayList<>();
            for (JsonNode node : answers) {
                List<String> accept = new ArrayList<>();
                node.path("accept").forEach(value -> accept.add(value.asText("")));
                items.add(new Item(node.path("index").asInt(-1), node.path("expected").asText(""), accept,
                        node.path("point").asText("")));
            }
            items.sort(java.util.Comparator.comparingInt(Item::index));
            return valid(items, count) ? List.copyOf(items) : List.of();
        } catch (RuntimeException | java.io.IOException invalid) {
            return List.of();
        }
    }

    private static boolean valid(List<Item> items, int count) {
        if (items.size() != count || count < 1) return false;
        Set<Integer> seen = new HashSet<>();
        for (Item item : items) {
            if (item.index() < 1 || item.index() > count || !seen.add(item.index())) return false;
            if (item.expected().isBlank() || item.expected().length() > 600) return false;
        }
        return true;
    }

    private static String lessonWithoutExercise(String lesson, GuidedPracticeBlanks.Practice practice) {
        String text = lesson == null ? "" : strip(lesson);
        int at = practice == null ? -1 : text.indexOf(practice.section());
        return at > 0 ? text.substring(0, at).strip() : text;
    }

    private static String cut(String text) {
        return text.length() <= MAX_LESSON_CHARS ? text : text.substring(0, MAX_LESSON_CHARS);
    }
}
