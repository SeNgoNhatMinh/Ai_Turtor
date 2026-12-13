package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.turn.ObservedError;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.harness.turn.TutorAction;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The quality gate of a planned turn: does Worker 1's answer do what the turn's action asks? Only the
 * lesson-shaped actions (EXPLAIN, RETEACH, TEACH_LESSON) must teach before any question; a hint, a
 * check of the student's attempt, a diagnostic question and a recap each have their own shape.
 * Runs on the answer without its probe, before the grounding check and again on what the check keeps.
 */
final class ActionOutputValidator {

    /** {@code rule}: short id for telemetry; {@code reason}: what to fix, used in the repair request. */
    record Result(boolean ok, String rule, String reason) {
        static final Result OK = new Result(true, null, null);

        static Result fail(String rule, String reason) {
            return new Result(false, rule, reason);
        }
    }

    static final int HINT_MAX_CHARS = 900;
    static final int DIAGNOSIS_MAX_CHARS = 600;
    static final int RECAP_MAX_CHARS = 2_500;

    /** "Đáp án đúng là B", "answer: C", "phương án đúng là (A)" (accents folded). */
    private static final Pattern NAMES_ANSWER_KEY = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(?:dap an|phuong an|lua chon|answer|option)(?:\\s+(?:dung|chinh xac|correct))?"
                    + "\\s*(?:la|is|:)\\s*[\"(]?[a-d](?![\\p{L}\\p{N}])");
    /** "chọn B", "choose (C)" (accents folded). */
    private static final Pattern PICKS_OPTION = Pattern.compile(
            "(?iu)(?<![\\p{L}\\p{N}])(?:hay chon|nen chon|chon|choose|pick)\\s+(?:dap an\\s+|phuong an\\s+|option\\s+)?"
                    + "[\"(]?[a-d][\")]?(?![\\p{L}\\p{N}])");
    /** A quiz key line: "Đáp án:" / "Đáp án đúng:" / "Answer:" at a line start (accents folded). */
    private static final Pattern KEY_LINE = Pattern.compile(
            "(?imu)^\\s*[*_]*\\s*(?:dap an(?:\\s+dung)?|answer)\\s*[*_]*\\s*[:：]");
    private static final Pattern OPTION_LINE = Pattern.compile("(?m)^\\s*[*_]*\\(?[A-D][.)]\\s+\\S");
    private static final Pattern HEADING = Pattern.compile("(?m)^\\s{0,3}#{1,6}\\s+\\S");
    /** "**Kết quả:** Đúng một phần" and the like (accents folded). */
    private static final Pattern VERDICT = Pattern.compile(
            "(?iu)(?:ket qua|nhan xet|danh gia)\\s*[*_]*\\s*[:：]\\s*[*_]*\\s*"
                    + "(?:dung mot phan|chua dung|chua chinh xac|khong dung|dung|sai|chinh xac)(?![\\p{L}])");
    private static final Pattern ADDRESSES_ATTEMPT = Pattern.compile(
            "(?iu)ban\\s+(?:da\\s+)?(?:chon|tra loi|viet|lam|giai|dien)|cau tra loi cua ban|bai lam cua ban"
                    + "|cach lam cua ban|dap an cua ban|your (?:answer|attempt|solution)");
    private static final Set<String> COMMON_WORDS = Set.of(
            "minh", "toi", "cua", "nay", "kia", "duoc", "khong", "nhung", "trong", "theo", "phai", "lam",
            "dung", "sai", "bai", "cau", "tra", "loi", "kiem", "the", "nao", "voi", "cho", "nhu", "neu",
            "thi", "vay", "roi", "hay", "giup", "xem", "giai", "thich", "dap", "dung", "this", "that",
            "with", "what", "answer", "check", "please", "my", "is", "are", "from", "have");

    private final Predicate<String> teachableBody;
    private final Predicate<String> explanationFirst;

    /**
     * @param teachableBody    real teaching prose remains, not headings or a question list
     * @param explanationFirst an explanation comes before any question
     */
    ActionOutputValidator(Predicate<String> teachableBody, Predicate<String> explanationFirst) {
        this.teachableBody = teachableBody;
        this.explanationFirst = explanationFirst;
    }

    Result validate(TurnPlan plan, String answer, String studentMessage) {
        if (answer == null || answer.isBlank()) {
            return Result.fail("empty", "the answer is empty");
        }
        TutorAction action = plan == null || plan.action() == null ? TutorAction.EXPLAIN : plan.action();
        return switch (action) {
            case EXPLAIN, TEACH_LESSON -> teachesFirst(answer);
            case RETEACH -> reteach(answer, plan.observedError());
            case HINT -> hint(answer);
            case CHECK_ATTEMPT -> checkAttempt(answer, studentMessage);
            case ASK_DIAGNOSIS -> diagnosis(answer);
            case RECAP -> recap(answer);
        };
    }

    private Result teachesFirst(String answer) {
        if (!teachableBody.test(answer)) {
            return Result.fail("no-teaching-body", "the answer has no teaching paragraphs, only headings or questions");
        }
        if (!explanationFirst.test(answer)) {
            return Result.fail("teach-first", "the answer must explain the concept before asking any question");
        }
        return Result.OK;
    }

    private Result reteach(String answer, ObservedError error) {
        Result taught = teachesFirst(answer);
        if (!taught.ok() || error == null || !hasText(error.selectedKey()) && !hasText(error.selectedOption())) {
            return taught;
        }
        String diagnosis = fold(diagnosisPart(answer));
        boolean namesChosen = mentionsOption(diagnosis, error.selectedKey(), error.selectedOption());
        boolean namesCorrect = !hasText(error.correctKey()) && !hasText(error.correctOption())
                || mentionsOption(diagnosis, error.correctKey(), error.correctOption());
        if (!namesChosen || !namesCorrect) {
            return Result.fail("reteach-ignores-error", "start by naming the option the student chose ("
                    + describe(error.selectedKey(), error.selectedOption()) + ") against the correct one ("
                    + describe(error.correctKey(), error.correctOption())
                    + ") and say why the chosen one is wrong, before teaching again");
        }
        return Result.OK;
    }

    private Result hint(String answer) {
        String folded = fold(answer);
        if (NAMES_ANSWER_KEY.matcher(folded).find() || PICKS_OPTION.matcher(folded).find()
                || KEY_LINE.matcher(folded).find()) {
            return Result.fail("hint-reveals-answer", "a hint must not give the correct option or the final answer");
        }
        if (countMatches(OPTION_LINE, answer) >= 3) {
            return Result.fail("hint-writes-quiz", "a hint must not be a quiz with options");
        }
        if (prose(answer).length() > HINT_MAX_CHARS) {
            return Result.fail("hint-too-long", "a hint is at most four short sentences");
        }
        if (!lastLine(answer).endsWith("?")) {
            return Result.fail("hint-no-question", "end the hint with one short question that asks the student to try again");
        }
        return Result.OK;
    }

    private Result checkAttempt(String answer, String studentMessage) {
        String folded = fold(answer);
        String opening = folded.length() > 400 ? folded.substring(0, 400) : folded;
        if (!VERDICT.matcher(opening).find()) {
            return Result.fail("check-no-verdict",
                    "begin with the line \"**Kết quả:** Đúng\", \"Đúng một phần\" or \"Chưa đúng\"");
        }
        if (!refersToAttempt(folded, studentMessage)) {
            return Result.fail("check-ignores-attempt", "name the part of the student's own attempt you are judging");
        }
        boolean explains = false;
        for (String line : answer.split("\\R")) {
            String text = line.strip();
            if (text.length() >= 40 && !VERDICT.matcher(fold(text)).find() && !text.endsWith("?")) {
                explains = true;
                break;
            }
        }
        if (!explains) {
            return Result.fail("check-no-explanation", "explain from the material why the attempt is right or not");
        }
        return Result.OK;
    }

    private Result diagnosis(String answer) {
        if (HEADING.matcher(answer).find()) {
            return Result.fail("diagnosis-has-lesson", "ask one question only, with no headings and no lesson");
        }
        long questions = answer.chars().filter(ch -> ch == '?').count();
        if (questions != 1) {
            return Result.fail("diagnosis-not-one-question", "ask exactly one short question");
        }
        if (prose(answer).length() > DIAGNOSIS_MAX_CHARS) {
            return Result.fail("diagnosis-too-long", "the diagnostic question must be short");
        }
        return Result.OK;
    }

    private Result recap(String answer) {
        if (countMatches(OPTION_LINE, answer) >= 3 || KEY_LINE.matcher(fold(answer)).find()) {
            return Result.fail("recap-writes-quiz", "a recap summarizes; it has no quiz");
        }
        if (prose(answer).length() > RECAP_MAX_CHARS) {
            return Result.fail("recap-too-long", "keep the recap to a few short bullets");
        }
        if (prose(answer).length() < 40) {
            return Result.fail("recap-empty", "summarize what was covered in a few short bullets");
        }
        return Result.OK;
    }

    /** The part before the re-explanation: up to the second heading, else the first half of the text. */
    private static String diagnosisPart(String answer) {
        Matcher heading = HEADING.matcher(answer);
        int count = 0;
        while (heading.find()) {
            count++;
            if (count == 2) {
                return answer.substring(0, heading.start());
            }
        }
        int half = Math.max(600, answer.length() / 2);
        return answer.length() <= half ? answer : answer.substring(0, half);
    }

    private static boolean mentionsOption(String foldedText, String key, String optionText) {
        if (hasText(key)) {
            String letter = Pattern.quote(key.strip().toLowerCase(Locale.ROOT));
            Pattern named = Pattern.compile("(?iu)(?:(?<![\\p{L}\\p{N}])(?:phuong an|dap an|lua chon|option|chon|y|cau)"
                    + "\\s*[\"(]?" + letter + "[\")]?(?![\\p{L}\\p{N}]))|(?:[\"(]" + letter + "[.)\"])");
            if (named.matcher(foldedText).find()) {
                return true;
            }
        }
        if (hasText(optionText)) {
            Set<String> words = significantWords(optionText);
            if (!words.isEmpty()) {
                long found = words.stream().filter(foldedText::contains).count();
                return found * 10 >= words.size() * 6L;
            }
        }
        return false;
    }

    private static boolean refersToAttempt(String foldedAnswer, String studentMessage) {
        if (ADDRESSES_ATTEMPT.matcher(foldedAnswer).find()) {
            return true;
        }
        for (String word : significantWords(studentMessage)) {
            if (foldedAnswer.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> significantWords(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String word : fold(text).split("[^\\p{L}\\p{N}_]+")) {
            if (word.length() >= 4 && !COMMON_WORDS.contains(word)) {
                words.add(word);
            }
        }
        return words;
    }

    private static String describe(String key, String option) {
        if (hasText(key) && hasText(option)) {
            return key.strip() + ". " + option.strip();
        }
        return hasText(key) ? key.strip() : hasText(option) ? option.strip() : "?";
    }

    /** The text without markdown markers, for length limits. */
    private static String prose(String answer) {
        return answer.replaceAll("(?m)^\\s{0,3}#{1,6}\\s+", "").replaceAll("[*_`>]+", "").strip();
    }

    private static String lastLine(String answer) {
        String[] lines = answer.strip().split("\\R");
        for (int index = lines.length - 1; index >= 0; index--) {
            String line = lines[index].replaceAll("[*_`\\s]+$", "").strip();
            if (!line.isEmpty()) {
                return line.replaceAll("[\\p{So}\\p{Sk}\\s]+$", "");
            }
        }
        return "";
    }

    private static int countMatches(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    static String fold(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd');
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
