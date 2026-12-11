package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService.GroundingStatus;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService.GroundingVerdict;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.util.CheckerMaterialSelector;
import com.ragapi.harness.util.MaterialTermCheck;
import com.ragapi.harness.util.UnsupportedSentenceRemover;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Checks what the student will read against the retrieved course material, and fails closed:
 * content that could not be checked is not delivered. The lesson is checked first, before a
 * guided exercise is written; Worker 2's quiz and a separately written exercise are checked
 * together afterwards. Content longer than one check reads is checked in parts.
 */
@Slf4j
final class GroundingReview {

    enum Outcome {
        /** Deliver {@link Lesson#markdown()}: covered, with unsupported sentences removed. */
        DELIVER,
        /** The material does not teach what was asked. */
        NOT_COVERED,
        /** Removing the unsupported sentences left no lesson to teach. */
        NO_TEACHABLE_BODY,
        /** The check gave no usable verdict, even after its retry. */
        CHECK_FAILED
    }

    record Lesson(Outcome outcome, String markdown, int removed) {
    }

    /** The supplementary parts that passed the check; a part that did not pass is null. */
    record Supplement(String practice, String quiz) {
    }

    private record Checked(GroundingStatus status, List<String> flagged) {
    }

    private final CourseAnswerGenerationService generationService;
    private final AiWorkerTraceService traceService;

    GroundingReview(CourseAnswerGenerationService generationService, AiWorkerTraceService traceService) {
        this.generationService = generationService;
        this.traceService = traceService;
    }

    Lesson reviewLesson(String lesson, CourseAnswerPreparation prepared, Predicate<String> teachable) {
        Checked checked = check(lesson, prepared, "grounding-check", "Kiểm tra câu trả lời bám tài liệu");
        if (checked.status() == GroundingStatus.FAILED) {
            return new Lesson(Outcome.CHECK_FAILED, lesson, 0);
        }
        if (checked.status() == GroundingStatus.NOT_COVERED) {
            return new Lesson(Outcome.NOT_COVERED, lesson, 0);
        }
        var cleaned = UnsupportedSentenceRemover.remove(lesson, checked.flagged());
        if (cleaned.removed() < checked.flagged().size()) {
            log.warn("Grounding check flagged {} sentence(s); {} could not be located in the answer",
                    checked.flagged().size(), checked.flagged().size() - cleaned.removed());
        }
        if (cleaned.removed() > 0 && !teachable.test(cleaned.markdown())) {
            return new Lesson(Outcome.NO_TEACHABLE_BODY, cleaned.markdown(), cleaned.removed());
        }
        return new Lesson(Outcome.DELIVER, cleaned.markdown(), cleaned.removed());
    }

    /**
     * A part with a flagged sentence is dropped whole: a quiz or exercise with a sentence cut out
     * no longer works. A flag that matches neither part, or a check without a usable verdict,
     * drops both. The caller then uses the exercise template built from the checked lesson.
     */
    Supplement reviewSupplement(String practice, String quiz, CourseAnswerPreparation prepared) {
        boolean hasPractice = hasText(practice);
        boolean hasQuiz = hasText(quiz);
        if (!hasPractice && !hasQuiz) {
            return new Supplement(practice, quiz);
        }
        String content = ((hasPractice ? practice.strip() : "")
                + (hasPractice && hasQuiz ? "\n\n" : "")
                + (hasQuiz ? "## Kiểm tra hiểu\n\n" + quiz.strip() : "")).strip();
        Checked checked = check(content, prepared, "grounding-check-supplement",
                "Kiểm tra quiz và bài tập bám tài liệu");
        if (checked.status() != GroundingStatus.COVERED) {
            log.warn("Quiz/exercise grounding check ended {}; dropping both", checked.status());
            return new Supplement(null, null);
        }
        boolean dropPractice = false;
        boolean dropQuiz = false;
        for (String quote : checked.flagged()) {
            boolean inPractice = hasPractice
                    && UnsupportedSentenceRemover.remove(practice, List.of(quote)).removed() > 0;
            boolean inQuiz = hasQuiz && UnsupportedSentenceRemover.remove(quiz, List.of(quote)).removed() > 0;
            if (!inPractice && !inQuiz) {
                dropPractice = hasPractice;
                dropQuiz = hasQuiz;
                break;
            }
            dropPractice |= inPractice;
            dropQuiz |= inQuiz;
        }
        if (dropPractice || dropQuiz) {
            log.warn("Grounding check dropped unsupported content: quiz={}, writtenPractice={}", dropQuiz, dropPractice);
        }
        return new Supplement(dropPractice ? null : practice, dropQuiz ? null : quiz);
    }

    /** Coverage comes from the first part; a part without a usable verdict fails the whole check. */
    private Checked check(String content, CourseAnswerPreparation prepared, String traceKey, String traceLabel) {
        List<String> parts = parts(content, CourseAnswerGenerationService.VERIFY_ANSWER_CHARS);
        List<String> flagged = new ArrayList<>();
        for (int index = 0; index < parts.size(); index++) {
            String part = parts.get(index);
            String key = index == 0 ? traceKey : traceKey + "-" + (index + 1);
            String material = checkerMaterial(prepared, part);
            traceService.recordOutput(traceService.currentTraceId(), key + "-material",
                    "Tài liệu dùng để kiểm tra (" + (prepared.chunks() == null ? 0 : prepared.chunks().size())
                            + " đoạn truy xuất)", "VERIFY_GROUNDING", material, null);
            GroundingVerdict verdict = generationService.verifyGrounding(part, prepared.question(), material);
            if (verdict == null || verdict.checkFailed()) {
                traceService.recordOutput(traceService.currentTraceId(), key, traceLabel, "VERIFY_GROUNDING",
                        "FAILED: " + (verdict == null ? "no verdict" : verdict.raw()), null);
                log.warn("Grounding check gave no usable verdict after its retry; nothing unchecked is delivered");
                return new Checked(GroundingStatus.FAILED, List.of());
            }
            traceService.recordOutput(traceService.currentTraceId(), key, traceLabel, "VERIFY_GROUNDING",
                    verdict.raw(), null);
            if (index == 0 && !verdict.covered()) {
                return new Checked(GroundingStatus.NOT_COVERED, List.of());
            }
            flagged.addAll(MaterialTermCheck.stillUnsupported(verdict.unsupported(), material, prepared.context()));
        }
        return new Checked(GroundingStatus.COVERED, flagged);
    }

    /** Splits at blank lines into parts of at most {@code max} characters; a longer paragraph is cut. */
    static List<String> parts(String content, int max) {
        List<String> parts = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return parts;
        }
        StringBuilder current = new StringBuilder();
        for (String paragraph : content.strip().split("\\n\\s*\\n")) {
            String block = paragraph.strip();
            while (block.length() > max) {
                if (!current.isEmpty()) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
                int cut = block.lastIndexOf('\n', max);
                cut = cut > max / 2 ? cut : max;
                parts.add(block.substring(0, cut).strip());
                block = block.substring(cut).strip();
            }
            if (block.isEmpty()) {
                continue;
            }
            if (!current.isEmpty() && current.length() + 2 + block.length() > max) {
                parts.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(block);
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }
        return parts;
    }

    /**
     * The material the grounding checker reads: the whole context Worker 1 was given when it fits
     * the checker's budget. Only a longer context is reduced to the retrieved passages (or its
     * paragraphs) that share the most words with the content. Selecting passages for a context that
     * fits once gave the checker JSPX passages for a Servlet lesson, and it found the lesson "not covered".
     */
    static String checkerMaterial(CourseAnswerPreparation prepared, String content) {
        String context = prepared.context();
        if (context != null && !context.isBlank()
                && context.strip().length() <= CourseAnswerGenerationService.VERIFY_CONTEXT_CHARS) {
            return context.strip();
        }
        List<String> passages = prepared.chunks() == null ? List.of() : prepared.chunks().stream()
                .map(RetrievedCourseChunk::content)
                .filter(text -> text != null && !text.isBlank())
                .distinct()
                .toList();
        if (passages.isEmpty() && prepared.context() != null) {
            passages = List.of(prepared.context().split("\\n\\s*\\n"));
        }
        String selected = CheckerMaterialSelector.select(passages, content, prepared.question(),
                CourseAnswerGenerationService.VERIFY_CONTEXT_CHARS);
        return selected.isBlank() ? prepared.context() : selected;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
