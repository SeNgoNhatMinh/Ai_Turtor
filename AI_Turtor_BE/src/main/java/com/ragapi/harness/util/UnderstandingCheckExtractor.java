package com.ragapi.harness.util;

import com.ragapi.dto.UnderstandingCheckPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts the legacy markdown understanding-check block into a typed API payload.
 * The answer text is intentionally kept for backward compatibility with saved chats.
 */
public final class UnderstandingCheckExtractor {

    private static final Pattern CHECK_HEADING = Pattern.compile(
            "(?ium)^#{1,6}\\s*(?:kiểm tra hiểu|understanding check|quiz tự luyện|"
                    + "câu(?:\\s+hỏi)?\\s+trắc nghiệm mới"
                    + "(?:\\s*\\((?:(?:được|đã)\\s+)?paraphrase\\))?|câu hỏi ôn tập)\\s*$");
    private static final Pattern NEXT_HEADING = Pattern.compile("(?m)^#{1,6}\\s+\\S");
    private static final Pattern OPTION = Pattern.compile(
            "(?iu)(?:^|\\s)(?:\\(([A-D])\\)|([A-D])\\.)\\s+");
    /** An option label at the start of a line: "A. text" or "(A) text". */
    private static final Pattern LINE_OPTION = Pattern.compile(
            "(?mu)^[ \\t]*(?:\\(([A-D])\\)|([A-D])\\.)[ \\t]+");
    /** Prompt placeholders a model copied literally, e.g. "<question>". */
    private static final Pattern PLACEHOLDER_TAG = Pattern.compile(
            "(?iu)</?[ \\t]*(?:question|câu hỏi|choice|option|answer|đáp án)[ \\t]*/?>");
    private static final Pattern QUESTION_PREFIX = Pattern.compile(
            "(?iu)^(?:câu hỏi|cau hoi|question)\\s*[:：]\\s*");
    private static final Pattern ANSWER = Pattern.compile(
            "(?iu)(?:^|\\s)(?:đáp án|dap an|(?:the\\s+)?(?:correct\\s+)?answer)"
                    + "(?:\\s+đúng)?\\s*(?:là|is|:|：|-)?\\s*([A-D])\\b");
    private static final Pattern ANSWER_PROMPT_MARKER = Pattern.compile(
            "(?iu)(?:^|\\s)\\s*[-*+]?\\s*chọn\\s+đáp\\s+án\\s+đúng"
                    + "\\s*[:：-]\\s*(?:[-*+]\\s*)?");
    private static final Pattern EXPLANATION = Pattern.compile(
            "(?iu)(?:^|\\s)(?:giải thích|giai thich|explanation|lý do|ly do)\\s*[:：]\\s*");
    private static final Pattern ANSWER_LINE = Pattern.compile(
            "(?ium)^\\s*(?:đáp án|dap an|(?:the\\s+)?(?:correct\\s+)?answer).*$\\R?");
    private static final Pattern EXPLANATION_LINE = Pattern.compile(
            "(?ium)^\\s*(?:giải thích|giai thich|explanation|lý do|ly do)\\s*[:：].*$\\R?");
    private static final Pattern DECORATION = Pattern.compile("[*_`]+");

    private UnderstandingCheckExtractor() {
    }

    private static final Pattern QUIZ_ITEM_START = Pattern.compile(
            "(?im)^\\s*\\*{0,2}Q\\d+\\.?\\*{0,2}(?=\\s|$)");

    /**
     * The first quiz item. Parsed through {@link #extractAll(String)} so a Q1/Q2/Q3
     * block never folds Q2 and Q3 (with their answers) into Q1's explanation.
     */
    public static UnderstandingCheckPayload extract(String answer) {
        List<UnderstandingCheckPayload> all = extractAll(answer);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * Every quiz item in the understanding-check section, in order. Worker 2
     * writes Q1/Q2/Q3 items for HIGH_SUPPORT and CHALLENGE; the singular
     * {@link #extract(String)} only ever returns the first one.
     */
    public static List<UnderstandingCheckPayload> extractAll(String answer) {
        String body = findBody(answer);
        if (body == null || body.isBlank()) {
            return List.of();
        }
        return parseItems(body);
    }

    private static List<UnderstandingCheckPayload> parseItems(String body) {
        List<String> chunks = new ArrayList<>();
        Matcher starts = QUIZ_ITEM_START.matcher(body);
        List<Integer> indexes = new ArrayList<>();
        while (starts.find()) {
            indexes.add(starts.start());
        }
        if (indexes.size() <= 1) {
            UnderstandingCheckPayload single = parseBody(body);
            return single == null ? List.of() : List.of(single);
        }
        for (int index = 0; index < indexes.size(); index++) {
            int start = indexes.get(index);
            int end = index + 1 < indexes.size() ? indexes.get(index + 1) : body.length();
            chunks.add(body.substring(start, end));
        }
        List<UnderstandingCheckPayload> result = new ArrayList<>();
        for (String chunk : chunks) {
            UnderstandingCheckPayload payload = parseBody(chunk);
            if (payload != null) {
                result.add(payload);
            }
        }
        if (result.isEmpty()) {
            UnderstandingCheckPayload single = parseBody(body);
            return single == null ? List.of() : List.of(single);
        }
        return result;
    }

    private static UnderstandingCheckPayload parseBody(String body) {
        String raw = PLACEHOLDER_TAG.matcher(DECORATION.matcher(body).replaceAll("")).replaceAll("").trim();
        Matcher answerMatcher = ANSWER.matcher(raw);
        boolean hasAnswer = answerMatcher.find();
        Matcher explanationMatcher = EXPLANATION.matcher(raw);
        boolean hasExplanation = explanationMatcher.find();
        Matcher answerPromptMatcher = ANSWER_PROMPT_MARKER.matcher(raw);
        boolean hasAnswerPrompt = answerPromptMatcher.find()
                && hasAtLeastTwoOptions(raw.substring(0, answerPromptMatcher.start()));

        int metadataStart = raw.length();
        if (hasAnswer) metadataStart = Math.min(metadataStart, answerMatcher.start());
        if (hasExplanation) metadataStart = Math.min(metadataStart, explanationMatcher.start());
        if (hasAnswerPrompt) metadataStart = Math.min(metadataStart, answerPromptMatcher.start());
        String visible = raw.substring(0, metadataStart)
                .replaceFirst("(?s)(?:^|\\n)\\s*[-+]\\s*$", "")
                .trim();

        // Options written one per line win; an inline "B." inside the question
        // ("...tài nguyên B. P2 yêu cầu...") is then part of the question.
        List<OptionMark> marks = sequentialTail(optionMarks(LINE_OPTION, visible));
        if (marks.size() < 2) {
            marks = sequentialTail(optionMarks(OPTION, visible));
        }
        if (marks.size() < 2) {
            return null;
        }

        String question = clean(visible.substring(0, marks.get(0).start()))
                .replaceFirst("(?i)^Q\\d+\\.?\\s*", "");
        question = QUESTION_PREFIX.matcher(question).replaceFirst("")
                .replaceAll("[?\\s]+$", "").trim();
        if (question.isBlank()) {
            return null;
        }

        List<UnderstandingCheckPayload.Option> options = new ArrayList<>();
        for (int index = 0; index < marks.size(); index++) {
            OptionMark mark = marks.get(index);
            int end = index + 1 < marks.size() ? marks.get(index + 1).start() : visible.length();
            String text = clean(visible.substring(mark.textStart(), end)).replaceAll("[;|]+$", "").trim();
            if (!text.isBlank()) {
                options.add(new UnderstandingCheckPayload.Option(mark.key(), text));
            }
        }
        if (options.size() < 2) {
            return null;
        }

        String correctKey = hasAnswer ? answerMatcher.group(1).toUpperCase(Locale.ROOT) : "";
        String explanation = "";
        if (hasExplanation) {
            int start = explanationMatcher.end();
            int end = hasAnswer && answerMatcher.start() > start ? answerMatcher.start() : raw.length();
            explanation = clean(raw.substring(start, end));
        }

        ShuffledOptions shuffled = shuffleCorrectAnswerPosition(question, options, correctKey);
        return new UnderstandingCheckPayload(
                question + "?",
                shuffled.options(),
                shuffled.correctKey(),
                explanation
        );
    }

    public static UnderstandingCheckPayload studentView(UnderstandingCheckPayload payload, boolean revealResult) {
        if (payload == null) return null;
        return new UnderstandingCheckPayload(
                payload.getQuestion(),
                payload.getOptions() == null ? List.of() : List.copyOf(payload.getOptions()),
                revealResult ? payload.getCorrectKey() : "",
                revealResult ? payload.getExplanation() : ""
        );
    }

    /**
     * The quiz section as the student sees it: every item in the exact order and with the exact
     * keys the server grades against ({@link #extractAll}), and never an answer key or explanation.
     * Clients render these options as they are; answers come back only through graded attempts.
     * Before this, the hidden copy kept the model's original order while grading used the shuffled
     * order, so a student who picked the right text could be marked wrong.
     */
    public static String stripHiddenAnswerMetadata(String answer) {
        if (answer == null || answer.isBlank()) return answer;
        answer = com.ragapi.harness.practice.PracticeAnswerKey.strip(answer);
        Matcher heading = CHECK_HEADING.matcher(answer);
        if (!heading.find()) return answer;
        int bodyStart = heading.end();
        String rest = answer.substring(bodyStart);
        Matcher next = NEXT_HEADING.matcher(rest);
        int bodyEnd = next.find() ? bodyStart + next.start() : answer.length();
        String body = answer.substring(bodyStart, bodyEnd);
        List<UnderstandingCheckPayload> items = parseItems(body);
        if (items.isEmpty()) {
            String stripped = EXPLANATION_LINE.matcher(ANSWER_LINE.matcher(body).replaceAll("")).replaceAll("");
            return answer.substring(0, bodyStart) + stripped + answer.substring(bodyEnd);
        }
        StringBuilder out = new StringBuilder(answer.substring(0, bodyStart).stripTrailing()).append("\n\n");
        for (int index = 0; index < items.size(); index++) {
            UnderstandingCheckPayload item = items.get(index);
            if (index > 0) out.append('\n');
            out.append('Q').append(index + 1).append(".\n").append(item.getQuestion()).append('\n');
            for (UnderstandingCheckPayload.Option option : item.getOptions()) {
                out.append(option.getKey()).append(". ").append(option.getText()).append('\n');
            }
        }
        String after = answer.substring(bodyEnd).stripLeading();
        return after.isEmpty() ? out.toString() : out.append('\n').append(after).toString();
    }

    private static List<OptionMark> optionMarks(Pattern pattern, String visible) {
        List<OptionMark> marks = new ArrayList<>();
        Matcher matcher = pattern.matcher(visible);
        while (matcher.find()) {
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            marks.add(new OptionMark(key.toUpperCase(Locale.ROOT), matcher.start(), matcher.end()));
        }
        return marks;
    }

    /**
     * The trailing run of labels that reads A, B, C, D in order. Labels before it belong to the
     * question text; a list that never forms such a run (duplicate or skipped keys) is no quiz.
     */
    private static List<OptionMark> sequentialTail(List<OptionMark> marks) {
        for (int start = marks.size() - 2; start >= 0; start--) {
            if (!"A".equals(marks.get(start).key())) continue;
            boolean sequential = true;
            for (int index = start; index < marks.size(); index++) {
                String expected = String.valueOf((char) ('A' + index - start));
                if (!expected.equals(marks.get(index).key())) {
                    sequential = false;
                    break;
                }
            }
            if (sequential) return marks.subList(start, marks.size());
        }
        return List.of();
    }

    /**
     * Keeps the presentation stable for a saved question while distributing the
     * correct choice across the available positions. A fresh random shuffle on
     * every read would invalidate an answer key that was already persisted.
     */
    private static ShuffledOptions shuffleCorrectAnswerPosition(
            String question,
            List<UnderstandingCheckPayload.Option> options,
            String correctKey
    ) {
        if (correctKey == null || correctKey.isBlank() || options.size() < 2) {
            return new ShuffledOptions(options, correctKey == null ? "" : correctKey);
        }

        UnderstandingCheckPayload.Option correctOption = options.stream()
                .filter(option -> correctKey.equalsIgnoreCase(option.getKey()))
                .findFirst()
                .orElse(null);
        if (correctOption == null) {
            return new ShuffledOptions(options, "");
        }

        String seedInput = question + "\u001f" + options.stream()
                .map(option -> option.getKey() + "\u001e" + option.getText())
                .reduce((left, right) -> left + "\u001f" + right)
                .orElse("");
        int targetIndex = Math.floorMod(seedInput.hashCode(), options.size());

        List<UnderstandingCheckPayload.Option> reordered = new ArrayList<>();
        for (UnderstandingCheckPayload.Option option : options) {
            if (!correctKey.equalsIgnoreCase(option.getKey())) {
                reordered.add(option);
            }
        }
        reordered.add(targetIndex, correctOption);

        List<UnderstandingCheckPayload.Option> relabeled = new ArrayList<>();
        String shuffledCorrectKey = "";
        for (int index = 0; index < reordered.size(); index++) {
            String nextKey = String.valueOf((char) ('A' + index));
            UnderstandingCheckPayload.Option option = reordered.get(index);
            relabeled.add(new UnderstandingCheckPayload.Option(nextKey, option.getText()));
            if (correctKey.equalsIgnoreCase(option.getKey())) {
                shuffledCorrectKey = nextKey;
            }
        }
        return new ShuffledOptions(relabeled, shuffledCorrectKey);
    }

    private static String findBody(String answer) {
        if (answer == null || answer.isBlank()) return null;
        Matcher heading = CHECK_HEADING.matcher(answer);
        if (!heading.find()) return null;
        int bodyStart = heading.end();
        String rest = answer.substring(bodyStart);
        Matcher next = NEXT_HEADING.matcher(rest);
        int bodyEnd = next.find() ? bodyStart + next.start() : answer.length();
        return answer.substring(bodyStart, bodyEnd);
    }

    private static String clean(String value) {
        return String.valueOf(value)
                .replaceAll("(?m)^\\s*[-*+]\\s+", "")
                .replaceAll("(?m)^\\s*-{3,}\\s*$", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static boolean hasAtLeastTwoOptions(String value) {
        Matcher matcher = OPTION.matcher(value);
        int count = 0;
        while (matcher.find()) {
            if (++count >= 2) return true;
        }
        return false;
    }

    private record OptionMark(String key, int start, int textStart) {
    }

    private record ShuffledOptions(List<UnderstandingCheckPayload.Option> options, String correctKey) {
    }
}
