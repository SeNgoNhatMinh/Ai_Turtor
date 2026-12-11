package com.ragapi.harness.scope;

import com.ragapi.harness.entity.OffTopicQuestion;
import com.ragapi.harness.repository.OffTopicQuestionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the questions the harness refused as outside the course, for the teacher to review.
 * Saving never breaks the student's turn: a failure is only logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OffTopicQuestionService {
    public static final String SOURCE_SCOPE_GATE = "SCOPE_GATE";
    public static final String SOURCE_INTENT_CLASSIFIER = "INTENT_CLASSIFIER";

    private static final Set<String> REVIEW_STATUSES = Set.of(
            OffTopicQuestion.STATUS_NEW,
            OffTopicQuestion.STATUS_CONFIRMED_OFF_TOPIC,
            OffTopicQuestion.STATUS_IN_COURSE,
            OffTopicQuestion.STATUS_IGNORED);
    private static final int MAX_TEXT = 4000;

    private final OffTopicQuestionRepository repository;

    public record Turn(String studentId, String courseId, String classId, String conversationId,
                       String assistantMessageId, String question, String reply, String reason, String source) {
    }

    public OffTopicQuestion record(Turn turn) {
        if (turn == null || isBlank(turn.courseId()) || isBlank(turn.question())) {
            return null;
        }
        try {
            return repository.save(OffTopicQuestion.builder()
                    .id(UUID.randomUUID().toString())
                    .studentId(trim(turn.studentId()))
                    .courseId(turn.courseId().trim())
                    .classId(trim(turn.classId()))
                    .conversationId(trim(turn.conversationId()))
                    .assistantMessageId(trim(turn.assistantMessageId()))
                    .question(clip(turn.question()))
                    .reply(clip(turn.reply()))
                    .reason(clip(turn.reason()))
                    .source(isBlank(turn.source()) ? SOURCE_SCOPE_GATE : turn.source())
                    .status(OffTopicQuestion.STATUS_NEW)
                    .createdAt(LocalDateTime.now())
                    .build());
        } catch (RuntimeException error) {
            log.warn("Could not save the off-topic question for course {}: {}", turn.courseId(), error.getMessage());
            return null;
        }
    }

    public List<OffTopicQuestion> list(String courseId, String status) {
        if (isBlank(courseId)) {
            throw new IllegalArgumentException("courseId is required");
        }
        String wanted = normalizeStatus(status, true);
        return wanted == null
                ? repository.findByCourseIdOrderByCreatedAtDesc(courseId.trim())
                : repository.findByCourseIdAndStatusOrderByCreatedAtDesc(courseId.trim(), wanted);
    }

    public OffTopicQuestion get(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new java.util.NoSuchElementException("Off-topic question not found"));
    }

    /**
     * Records the teacher's decision. IN_COURSE needs an answer, because that answer is the
     * course data the export hands on.
     */
    public OffTopicQuestion review(String id, String reviewerId, String status, String note, String answer) {
        OffTopicQuestion item = get(id);
        String decided = normalizeStatus(status, false);
        if (OffTopicQuestion.STATUS_IN_COURSE.equals(decided) && isBlank(answer)) {
            throw new IllegalArgumentException("An answer is required when the question belongs to the course");
        }
        item.setStatus(decided);
        item.setTeacherNote(isBlank(note) ? null : clip(note));
        item.setTeacherAnswer(OffTopicQuestion.STATUS_IN_COURSE.equals(decided) ? clip(answer) : null);
        item.setReviewedBy(trim(reviewerId));
        item.setReviewedAt(LocalDateTime.now());
        return repository.save(item);
    }

    /** Questions the teacher placed back in the course, with their answers: data for the tutor. */
    public List<OffTopicQuestion> answeredInCourse(String courseId) {
        return list(courseId, OffTopicQuestion.STATUS_IN_COURSE).stream()
                .filter(item -> !isBlank(item.getTeacherAnswer()))
                .toList();
    }

    /** CSV with one row per teacher answer (question, answer, note, reviewed at). */
    public String exportCsv(String courseId) {
        StringBuilder csv = new StringBuilder("question,answer,teacher_note,reviewed_at\n");
        for (OffTopicQuestion item : answeredInCourse(courseId)) {
            csv.append(cell(item.getQuestion())).append(',')
                    .append(cell(item.getTeacherAnswer())).append(',')
                    .append(cell(item.getTeacherNote())).append(',')
                    .append(cell(item.getReviewedAt() == null ? "" : item.getReviewedAt().toString()))
                    .append('\n');
        }
        return csv.toString();
    }

    static String cell(String value) {
        String text = value == null ? "" : value;
        // Student text must not run as a spreadsheet formula when the file is opened.
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static String normalizeStatus(String status, boolean allowEmpty) {
        if (isBlank(status)) {
            if (allowEmpty) return null;
            throw new IllegalArgumentException("status is required");
        }
        String value = status.trim().toUpperCase(java.util.Locale.ROOT);
        if (!REVIEW_STATUSES.contains(value)) {
            throw new IllegalArgumentException("Unknown status: " + status);
        }
        return value;
    }

    private static String clip(String value) {
        if (value == null) return null;
        String text = value.strip();
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT);
    }

    private static String trim(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
