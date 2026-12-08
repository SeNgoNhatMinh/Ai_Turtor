package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.harness.util.TutorAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;

/**
 * Worker 1 writes the lesson. Worker 2 writes the quiz. Worker 3 writes deep-study titles.
 * The stage service decides whether those pieces are delivered.
 */
@Slf4j
@RequiredArgsConstructor
class CourseAnswerWorkerPipeline {

    private static final int REQUIRED_FOLLOW_UP_ATTEMPTS = 3;
    /** Cloud providers still fail over on their own short timeout. Local Ollama may use the rest of this wait. */
    private static final Duration LOCAL_FALLBACK_WAIT = Duration.ofHours(6);
    private static final Pattern QUIZ_ANSWER_KEY = Pattern.compile("(?im)^Đáp án(?: đúng)?\\s*:\\s*[A-D]\\b");
    private static final Pattern QUIZ_ITEM_START = Pattern.compile("(?im)^(?:Q\\d+\\.|Câu hỏi\\s*:)");

    private final CourseAnswerGenerationService generationService;
    private final AiWorkerTraceService traceService;
    private final AiWorkerOrchestrator workerOrchestrator;

    record Outputs(String answer, String quiz, String deepStudy) {}

    Outputs run(CourseAnswerPreparation prepared, String answerPrompt, CourseAnswerRequest request) {
        String traceId = MDC.get("aiTraceId");
        String context = prepared.context() == null ? "" : prepared.context();
        String question = prepared.question() == null ? "" : prepared.question();
        boolean remediation = prepared.understandingRemediation();
        boolean workReview = CourseAnswerRequestPolicyService.isFinishedWorkReview(question);
        SupportLevelPrompt supportLevel = resolveSupportLevel(request);
        // A review re-checks every wrong quiz item, even past the level's usual quiz size.
        int wrongQuizItems = workReview ? CourseAnswerRequestPolicyService.reviewQuizMistakeCount(question) : 0;
        int minQuizItems = remediation ? 1 : Math.max(supportLevel.minQuizItems(), wrongQuizItems);
        int maxQuizItems = remediation ? 1 : Math.max(supportLevel.maxQuizItems(), wrongQuizItems);
        String quizCountInstruction = wrongQuizItems > supportLevel.minQuizItems()
                ? reviewQuizCountInstruction(minQuizItems, maxQuizItems)
                : supportLevel.quizCountInstruction();
        // A review quizzes the concept the student asked about, not the grading instructions.
        String quizTopic = workReview ? CourseAnswerRequestPolicyService.reviewConcept(question) : question;
        String quizPrompt = remediation
                ? """
                You are Worker 2: an independent re-check quiz author after a wrong student answer.
                Create ONE easier multiple-choice question about the SAME concept in STUDENT QUESTION.
                Paraphrase the question and every choice. Do not copy the previous item.
                Do not re-teach the lesson and do not diagnose the prior wrong choice.
                Keep 'Giải thích' to one short sentence; do not repeat Worker 1's re-teach.
                Use only COURSE MATERIAL CONTEXT. Vietnamese unless the student used another language.
                Return ONLY this block (no heading):

                Câu hỏi: <paraphrased easier question>
                A. <choice>
                B. <choice>
                C. <choice>
                Đáp án: <A or B or C>
                Giải thích: <one short sentence>

                STUDENT QUESTION:
                %s

                COURSE MATERIAL CONTEXT:
                %s
                """.formatted(question, limitWorkerContext(context))
                : """
                You are Worker 2: an independent quiz author for a university course.
                Generate a useful quiz for the student's question based only on COURSE MATERIAL CONTEXT.
                Do not answer the question as a tutor and do not review another worker's answer.
                Active support level: %s.
                %s
                Each question must have exactly 4 options (A-D), one correct answer,
                and a concise explanation for the answer. Vary difficulty from basic to applied when writing more than one item.
                ALWAYS write every question, option, and explanation in Vietnamese, even when the course material is in English. Translate technical terms naturally.
                Do not invent facts outside context.
                %s
                For a single-question quiz, still use the Q1 format.

                STUDENT QUESTION:
                %s

                COURSE MATERIAL CONTEXT:
                %s
                """.formatted(
                        supportLevel.name(),
                        quizCountInstruction,
                        QUIZ_ITEM_FORMAT,
                        quizTopic,
                        limitWorkerContext(context));
        // Quiz explanations and deep-study titles reach the student too.
        String reviewMistakes = workReview ? CourseAnswerRequestPolicyService.reviewQuizMistakes(question) : "";
        String voicedQuizPrompt = (workReview ? """
                You are Worker 2: a re-check quiz author after a graded quiz on CONCEPT.
                For EACH item under WRONG QUIZ ITEMS, write one multiple-choice question that tests the SAME knowledge,
                fully paraphrased: new wording, new example, reordered options. Never copy the old question or options.
                If WRONG QUIZ ITEMS is (none), every item was right: write new questions one step harder on CONCEPT
                (apply it to a new situation). Then add new questions on CONCEPT until the count below is met.
                %s
                Use only COURSE MATERIAL CONTEXT. Write in Vietnamese.
                %s

                CONCEPT:
                %s

                WRONG QUIZ ITEMS:
                %s

                COURSE MATERIAL CONTEXT:
                %s
                """.formatted(quizCountInstruction, QUIZ_ITEM_FORMAT, quizTopic,
                        hasText(reviewMistakes) ? reviewMistakes : "(none)", limitWorkerContext(context)) : quizPrompt)
                + TutorAddress.RULE;
        String deepStudyPrompt = """
                You are Worker 3: a deep-study topic suggester for a university AI Tutor.
                Independently propose short clickable titles for further study about the student's question.
                Do NOT write an essay, explanation, example, table, code, or challenge.
                Do NOT generate a quiz and do NOT rewrite another worker's answer.
                Output ONLY 3 to 5 Markdown bullets. Each bullet is one short topic title (max ~12 words)
                that a student can click to learn next. Ground titles in COURSE MATERIAL CONTEXT;
                omit a title if the context cannot support it. No intro, no closing, no headings.
                ALWAYS write every title in Vietnamese, even when the course material is in English.
                Translate technical terms naturally; do not leave entire titles in English.

                Example shape:
                - So sánh nested conditionals với chained conditionals
                - Khi nào nên tránh lồng điều kiện quá sâu
                - Refactor nested if thành hàm riêng
                - Vòng đời của Servlet: init, service, destroy
                - So sánh doGet và doPost khi xử lý form HTML

                STUDENT QUESTION:
                %s

                COURSE MATERIAL CONTEXT:
                %s
                """.formatted(question, limitWorkerContext(context)) + TutorAddress.RULE;

        String worker1Prompt = answerPrompt
                + (workReview
                ? """

                WORKER-1 SCOPE (sửa bài):
                - The concept to review is the one in the "Concept học sinh đã hỏi:" line of STUDENT QUESTION.
                - Grade the filled blanks and the wrong quiz choices, and point each mistake back to THAT concept.
                - Then re-explain only the misunderstood part of that concept. Do NOT re-teach the quiz topics
                  or summarize the chapter from COURSE MATERIAL CONTEXT; the material only confirms what is correct.
                - Do not open a new chapter and do not paste the full program.
                - Do NOT include "## Kiểm tra hiểu", "## Quiz tự luyện", "## Học chuyên sâu", or any A/B/C quiz;
                  Worker 2 appends the re-check quiz.
                - ALWAYS end with "## Bài tập có hướng dẫn" so the student practices this concept again:
                  * every blank that was Chưa đúng or Chưa điền comes back PARAPHRASED (same knowledge, new wording,
                    new example values), never copied;
                  * when every blank was Đúng, write new lines one step harder on the SAME concept (apply it).
                  Fill-in lines with ____ blanks only; size and hints follow REVIEW PRACTICE LEVEL below.
                - If an excerpt misses a method, say that in one sentence and still mark the blank.
                """
                : remediation
                ? """

                WORKER-1 SCOPE (remediation / giảng lại):
                - Include "## 1. Chẩn đoán lỗi sai" using the chosen option named in STUDENT QUESTION.
                - Then re-teach once under "## 2. Giảng lại dễ hiểu". The paragraphs and one visual aid
                  stay in that same section. Do not add an empty heading or a second heading for the explanation.
                - Every other bold section title continues that same count.
                - Do NOT include "## Kiểm tra hiểu", "## Quiz tự luyện", or any A/B/C quiz.
                - Do NOT include "## Học chuyên sâu". Worker 3 owns clickable deep-study titles.
                - Do not repeat the same explanation twice.
                """
                : """

                WORKER-1 SCOPE (three-worker pipeline):
                - Write only the grounded answer (explanation / example / sources as required).
                - TEACH FIRST, ALWAYS: even when the student asks for practice, exercises,
                  a knowledge check or a quiz ("bài tập", "kiểm tra kiến thức", "ôn tập"…),
                  first explain the concept in clear teaching paragraphs (with a small
                  example when supported). Worker 2 appends the quiz AFTER your explanation.
                  An answer made only of questions or exercises is invalid.
                - Do NOT include "## Kiểm tra hiểu", "Understanding Check", or any multiple-choice quiz.
                - Do NOT include "## Quiz tự luyện". Worker 2 owns all quiz content.
                - Do NOT include "## Học chuyên sâu". Worker 3 owns clickable deep-study titles.
                - "## Bài tập có hướng dẫn" is REQUIRED at every support level (see RESPONSE FORMAT).
                  The student must fill it in together with the quiz before any review.
                - Number every bold section title in this answer: "## 1. ...", "## 2. ...", with no gaps.
                  This applies to every heading you write, not only explanation-style sections.
                - If STUDENT-SPECIFIC EXPLANATION STYLE is present, render each selected style as its
                  own numbered section: "## 1. Giải thích khái niệm", "## 2. Ví dụ thực tế", and so on.
                  Apply the style to THIS question.
                  Do not reopen an older topic named in the style. Do not write an A/B/C quiz here.
                """)
                + (workReview ? "\nREVIEW PRACTICE LEVEL:\n" + supportLevel.guidedPracticeInstruction() + "\n" : "");
        Map<String, Supplier<String>> lessonWorker = new LinkedHashMap<>();
        lessonWorker.put("worker-1", () -> generationService.generateWorker1GroundedAnswer(
                worker1Prompt, question, request.teachingMode(), context, request.learnerMemoryContext(), false));
        Map<String, AiWorkerResult<String>> lessonResults =
                workerOrchestrator.executeParallel(lessonWorker, LOCAL_FALLBACK_WAIT);
        String answer = successfulOutput(lessonResults.get("worker-1"));
        recordWorkerOutput(traceId, "worker-1", "Worker 1 · Answer Generator", "GENERATE_ANSWER",
                answer, lessonResults.get("worker-1"));
        if (workReview) {
            if (!hasText(answer)) {
                log.warn("Worker 1 failed to generate the work review");
                return new Outputs(StudentFacingMessages.GENERATION_UNAVAILABLE, "", "");
            }
            // Every review round re-checks the concept with a quiz, at every support level.
            Map<String, AiWorkerResult<String>> reviewQuiz = workerOrchestrator.executeParallel(
                    Map.of("worker-2", () -> produceQuiz(
                            () -> generationService.generateWorkerUtilityAnswer(voicedQuizPrompt),
                            minQuizItems, maxQuizItems)),
                    LOCAL_FALLBACK_WAIT);
            String quiz = successfulOutput(reviewQuiz.get("worker-2"));
            recordWorkerOutput(traceId, "worker-2", "Worker 2 · Quiz Generator", "GENERATE_QUIZ",
                    quiz, reviewQuiz.get("worker-2"));
            return new Outputs(answer, quiz, "");
        }
        if (!hasText(answer)) {
            log.warn("Worker 1 failed to generate the main answer");
            answer = StudentFacingMessages.GENERATION_UNAVAILABLE;
        }
        Map<String, Supplier<String>> followUpWorkers = new LinkedHashMap<>();
        followUpWorkers.put("worker-2", () -> produceQuiz(
                () -> generationService.generateWorkerUtilityAnswer(voicedQuizPrompt),
                minQuizItems, maxQuizItems));
        followUpWorkers.put("worker-3", () -> produceUntilUsable(
                "worker-3",
                () -> generationService.generateWorkerUtilityAnswer(deepStudyPrompt),
                text -> hasText(normalizeDeepStudyTitles(text))));
        Map<String, AiWorkerResult<String>> results =
                workerOrchestrator.executeParallel(followUpWorkers, LOCAL_FALLBACK_WAIT);
        String quiz = successfulOutput(results.get("worker-2"));
        String deepStudy = successfulOutput(results.get("worker-3"));
        recordWorkerOutput(traceId, "worker-2", "Worker 2 · Quiz Generator", "GENERATE_QUIZ", quiz, results.get("worker-2"));
        recordWorkerOutput(traceId, "worker-3", "Worker 3 · Deep Study Titles", "GENERATE_DEEP_STUDY", deepStudy, results.get("worker-3"));
        if (!hasText(quiz)) {
            log.warn("Worker 2 did not produce a quiz; main answer will still be returned");
        }
        if (!hasText(normalizeDeepStudyTitles(deepStudy))) {
            log.warn("Worker 3 did not produce deep-study titles; main answer will still be returned");
        }
        return new Outputs(answer, quiz, deepStudy);
    }

    static SupportLevelPrompt resolveSupportLevel(CourseAnswerRequest request) {
        if (request == null) {
            return SupportLevelPrompt.STANDARD;
        }
        return SupportLevelPrompt.resolve(
                request.teachingPlan(),
                request.teachingPlan() == null ? null : request.teachingPlan().supportLevel(),
                request.pedagogicalContext()
        );
    }

    private void recordWorkerOutput(String traceId, String workerId, String workerName, String stage,
                                    String output, AiWorkerResult<String> result) {
        if (!hasText(output) || result == null || result.status() != AiWorkerResult.Status.SUCCESS) return;
        traceService.recordOutput(traceId, workerId, workerName, stage, output, result.durationMs());
    }

    private String successfulOutput(AiWorkerResult<String> result) {
        return result != null && result.status() == AiWorkerResult.Status.SUCCESS ? result.value() : null;
    }

    private String produceUntilUsable(String workerId, Supplier<String> generate, Predicate<String> usable) {
        for (int attempt = 1; attempt <= REQUIRED_FOLLOW_UP_ATTEMPTS; attempt++) {
            String produced;
            try {
                produced = generate.get();
            } catch (RuntimeException error) {
                log.warn("{} attempt {} failed: {}", workerId, attempt, error.getMessage());
                continue;
            }
            if (usable.test(produced)) {
                if (attempt > 1) {
                    log.info("{} produced the required output on attempt {}", workerId, attempt);
                }
                return produced;
            }
            log.warn("{} attempt {} did not produce the required output", workerId, attempt);
        }
        log.warn("{} did not produce the required output after {} attempts", workerId, REQUIRED_FOLLOW_UP_ATTEMPTS);
        return "";
    }

    /**
     * Worker 2: retries until the quiz has at least {@code minItems} questions. When no attempt
     * reaches that, the attempt with the most questions is kept rather than dropping the quiz.
     * Questions past {@code maxItems} are cut off.
     */
    static String produceQuiz(Supplier<String> generate, int minItems, int maxItems) {
        String best = "";
        int bestItems = 0;
        for (int attempt = 1; attempt <= REQUIRED_FOLLOW_UP_ATTEMPTS; attempt++) {
            String produced;
            try {
                produced = generate.get();
            } catch (RuntimeException error) {
                log.warn("worker-2 attempt {} failed: {}", attempt, error.getMessage());
                continue;
            }
            if (!isUsableQuiz(produced)) {
                log.warn("worker-2 attempt {} did not produce the required output", attempt);
                continue;
            }
            int items = countQuizItems(produced);
            if (items >= minItems) {
                if (attempt > 1) {
                    log.info("worker-2 produced the required output on attempt {}", attempt);
                }
                return limitQuizItems(produced, maxItems);
            }
            log.warn("worker-2 attempt {} wrote {} quiz questions; {} are required", attempt, items, minItems);
            if (items > bestItems) {
                best = produced;
                bestItems = items;
            }
        }
        if (bestItems > 0) {
            log.warn("worker-2 keeps its best quiz: {} of {} required questions", bestItems, minItems);
            return limitQuizItems(best, maxItems);
        }
        log.warn("worker-2 did not produce the required output after {} attempts", REQUIRED_FOLLOW_UP_ATTEMPTS);
        return "";
    }

    static String reviewQuizCountInstruction(int minItems, int maxItems) {
        return minItems >= maxItems
                ? "Write exactly %d multiple-choice questions: one for each wrong quiz item.".formatted(minItems)
                : ("Write %d to %d multiple-choice questions (no fewer than %d): "
                        + "one for each wrong quiz item, then new ones.").formatted(minItems, maxItems, minItems);
    }

    /** Questions in a Worker 2 quiz, counted by their answer-key lines. */
    static int countQuizItems(String quiz) {
        Matcher keys = QUIZ_ANSWER_KEY.matcher(normalizeWorkerQuizMarkdown(quiz));
        int count = 0;
        while (keys.find()) {
            count++;
        }
        return count;
    }

    /** Keeps the first {@code maxItems} questions; the quiz is returned as-is when it is not longer. */
    static String limitQuizItems(String quiz, int maxItems) {
        if (maxItems < 1 || countQuizItems(quiz) <= maxItems) {
            return quiz;
        }
        String text = normalizeWorkerQuizMarkdown(quiz);
        Matcher starts = QUIZ_ITEM_START.matcher(text);
        int seen = 0;
        while (starts.find()) {
            seen++;
            if (seen == maxItems + 1) {
                return text.substring(0, starts.start()).trim();
            }
        }
        return quiz;
    }

    static boolean isUsableQuiz(String quiz) {
        String text = normalizeWorkerQuizMarkdown(quiz);
        if (!hasText(text)) {
            return false;
        }
        int options = 0;
        for (String letter : List.of("A", "B", "C")) {
            if (Pattern.compile("(?m)^" + letter + "\\.\\s+\\S").matcher(text).find()) {
                options++;
            }
        }
        return options >= 3 && QUIZ_ANSWER_KEY.matcher(text).find();
    }

    private String limitWorkerContext(String context) {
        if (context == null || context.isBlank()) return "(No course context was retrieved.)";
        int max = 8_000;
        return context.length() <= max ? context : context.substring(0, max);
    }

    static String normalizeWorkerQuizMarkdown(String quiz) {
        if (quiz == null || quiz.isBlank()) {
            return "";
        }
        String text = quiz.trim()
                .replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        text = text.replaceAll("(?im)^\\s*câu hỏi trắc nghiệm\\s*[*:.：-]*\\s*", "");
        text = text.replaceAll("(?im)\\s*\\*{0,2}(Q\\d+)\\.\\*?\\s*", "\n\n$1.\n");
        text = text.replaceAll("(?im)\\s*\\*{0,2}Đáp án đúng\\*{0,2}\\s*[:：*]\\s*", "\nĐáp án đúng: ");
        text = text.replaceAll("(?im)\\s*\\*{0,2}Đáp án\\*{0,2}\\s*[:：*]\\s*", "\nĐáp án: ");
        text = text.replaceAll("(?im)\\s*\\*{0,2}Giải thích\\*{0,2}\\s*[:：*]\\s*", "\nGiải thích: ");
        StringBuilder lines = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (lines.length() > 0) lines.append('\n');
            lines.append(splitInlineOptions(line));
        }
        return lines.toString().replaceAll("\\n{3,}", "\n\n").trim();
    }

    /**
     * Quiz item layout described line by line. No "<question>"-style placeholder:
     * small local models copied that tag into the question text.
     */
    static final String QUIZ_ITEM_FORMAT = """
            Write each item as plain text lines, in this order (no bold, no tags, no brackets):
            - a line with only "Q1." (then "Q2.", "Q3." for the next items);
            - one line with the full question sentence;
            - one line per option, starting with "A. ", "B. ", "C. ", "D. "; never two options on one line;
            - a line "Đáp án đúng: " followed by the single correct letter;
            - a line "Giải thích: " followed by one short sentence.
            Inside a question or option, name processes and resources P1, P2, R1, R2,
            never with a lone capital letter A-D followed by a period.""";

    private static final Pattern INLINE_OPTION = Pattern.compile("(?<=\\s)([A-D])\\.\\s+");
    private static final Pattern ANSWER_OR_EXPLANATION_LINE =
            Pattern.compile("(?iu)^\\s*(?:đáp án|giải thích)\\b");

    /**
     * Puts inline options ("... ? A. x B. y C. z") on their own lines. Only the longest run of
     * labels reading A, B, C, D in order is split, so a letter inside the question sentence
     * ("tài nguyên B. P2 ...") or at the end of an option ("rồi đến B.") stays where it is.
     */
    static String splitInlineOptions(String line) {
        if (line.isBlank() || ANSWER_OR_EXPLANATION_LINE.matcher(line).find()) {
            return line;
        }
        List<Integer> starts = new ArrayList<>();
        List<Character> keys = new ArrayList<>();
        Matcher matcher = INLINE_OPTION.matcher(line);
        while (matcher.find()) {
            starts.add(matcher.start());
            keys.add(matcher.group(1).charAt(0));
        }
        int bestStart = -1;
        int bestLength = 0;
        for (int start = 0; start < keys.size(); start++) {
            if (keys.get(start) != 'A') continue;
            int length = 1;
            while (start + length < keys.size() && keys.get(start + length) == (char) ('A' + length)) {
                length++;
            }
            if (length >= 2 && length >= bestLength) {
                bestStart = start;
                bestLength = length;
            }
        }
        if (bestStart < 0) {
            return line;
        }
        StringBuilder out = new StringBuilder(line.substring(0, starts.get(bestStart)).stripTrailing());
        int last = bestStart + bestLength - 1;
        for (int index = bestStart; index <= last; index++) {
            int end = index < last ? starts.get(index + 1) : line.length();
            out.append('\n').append(line.substring(starts.get(index), end).stripTrailing());
        }
        return out.toString();
    }

    static String normalizeDeepStudyTitles(String deepStudy) {
        if (!hasText(deepStudy)) {
            return "";
        }
        StringBuilder titles = new StringBuilder();
        int count = 0;
        for (String rawLine : deepStudy.split("\\R")) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            Matcher bullet = Pattern.compile("^[-*+]\\s+(.+)$").matcher(line);
            Matcher numbered = Pattern.compile("^\\d+[.)]\\s+(.+)$").matcher(line);
            String title = null;
            if (bullet.matches()) {
                title = bullet.group(1).trim();
            } else if (numbered.matches()) {
                title = numbered.group(1).trim();
            }
            if (!hasText(title)) {
                continue;
            }
            title = title.replaceAll("[*_`]+", "").replaceAll("\\s+", " ").trim();
            if (title.length() < 8 || title.length() > 120) {
                continue;
            }
            if (titles.length() > 0) {
                titles.append('\n');
            }
            titles.append("- ").append(title);
            count += 1;
            if (count >= 5) {
                break;
            }
        }
        return titles.toString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
