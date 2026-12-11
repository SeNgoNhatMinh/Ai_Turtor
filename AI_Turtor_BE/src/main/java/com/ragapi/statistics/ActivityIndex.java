package com.ragapi.statistics;

import com.ragapi.dto.UnderstandingCheckAttempt;
import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.statistics.StatisticsModels.Totals;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Learning activity counted per student and course, from data the chat already stores:
 * <ul>
 *   <li>question = ai_messages row with role STUDENT (same rule as the adaptive review);</li>
 *   <li>answer = a recorded item of AiMessage.understandingCheckAttempts ("Kiểm tra hiểu"),
 *       or the legacy single fields; only the first answer of an item is stored;</li>
 *   <li>session ("lượt học") = harness_sessions row; level = level of the latest session;</li>
 *   <li>escalation = question sent to a teacher (question_escalations).</li>
 * </ul>
 */
final class ActivityIndex {

    static final List<String> LEVELS = List.of("HIGH_SUPPORT", "STANDARD", "CHALLENGE", "UNKNOWN");
    private static final String STUDENT_ROLE = "STUDENT";

    /** studentId -> courseId -> counter. */
    private final Map<String, Map<String, Counter>> counters = new HashMap<>();

    private ActivityIndex() {
    }

    static ActivityIndex load(StatisticsDataReader reader, Collection<String> courseIds, LocalDate from, LocalDate to) {
        return load(reader, courseIds, null, from, to);
    }

    /** courseIds == null: every course; studentId == null: every student. */
    static ActivityIndex load(StatisticsDataReader reader, Collection<String> courseIds, String studentId,
                              LocalDate from, LocalDate to) {
        ActivityIndex index = new ActivityIndex();
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);

        Map<String, AiConversation> conversations = new HashMap<>();
        for (AiConversation conversation : reader.conversations(courseIds, studentId)) {
            if (conversation.getId() != null && !isBlank(conversation.getUserId()) && !isBlank(conversation.getCourseId())) {
                conversations.put(conversation.getId(), conversation);
            }
        }
        if (!conversations.isEmpty()) {
            for (AiMessage message : reader.messages(conversations.keySet())) {
                AiConversation conversation = conversations.get(message.getConversationId());
                if (conversation == null) continue;
                Counter counter = index.counter(conversation.getUserId(), conversation.getCourseId());
                if (STUDENT_ROLE.equalsIgnoreCase(trim(message.getRole()))) {
                    if (inRange(message.getCreatedAt(), start, end)) counter.question(message.getCreatedAt());
                    continue;
                }
                for (Answer answer : answers(message)) {
                    if (inRange(answer.at(), start, end)) counter.answer(answer.correct(), answer.at());
                }
            }
        }
        for (TutorSession session : reader.sessions(courseIds, studentId)) {
            if (isBlank(session.getStudentId()) || isBlank(session.getCourseId())) continue;
            LocalDateTime startedAt = session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
            if (inRange(startedAt, start, end)) {
                index.counter(session.getStudentId(), session.getCourseId()).session(session);
            }
        }
        for (QuestionEscalation escalation : reader.escalations(courseIds, studentId)) {
            if (isBlank(escalation.getUserId()) || isBlank(escalation.getCourseId())) continue;
            if (inRange(escalation.getCreatedAt(), start, end)) {
                index.counter(escalation.getUserId(), escalation.getCourseId()).escalation(escalation.getCreatedAt());
            }
        }
        index.counters.values().forEach(byCourse -> byCourse.values().removeIf(Counter::isEmpty));
        index.counters.values().removeIf(Map::isEmpty);
        return index;
    }

    Counter counter(String studentId, String courseId) {
        return counters.computeIfAbsent(studentId, key -> new HashMap<>())
                .computeIfAbsent(courseId, key -> new Counter());
    }

    /** Counter of one student in one course, or an empty one. */
    Counter get(String studentId, String courseId) {
        Counter counter = counters.getOrDefault(studentId, Map.of()).get(courseId);
        return counter == null ? new Counter() : counter;
    }

    /** courseId -> counter for one student. */
    Map<String, Counter> coursesOf(String studentId) {
        return counters.getOrDefault(studentId, Map.of());
    }

    Set<String> students() {
        return counters.keySet();
    }

    /** Recorded answers of one assistant message; the legacy single fields when no item list exists. */
    static List<Answer> answers(AiMessage message) {
        List<Answer> result = new ArrayList<>();
        List<UnderstandingCheckAttempt> attempts = message.getUnderstandingCheckAttempts();
        if (attempts != null && !attempts.isEmpty()) {
            for (UnderstandingCheckAttempt attempt : attempts) {
                if (attempt != null && attempt.getCorrect() != null && !isBlank(attempt.getSelectedKey())) {
                    result.add(new Answer(attempt.getCorrect(),
                            attempt.getAnsweredAt() != null ? attempt.getAnsweredAt() : message.getCreatedAt()));
                }
            }
            return result;
        }
        if (message.getUnderstandingCorrect() != null && !isBlank(message.getUnderstandingSelectedKey())) {
            result.add(new Answer(message.getUnderstandingCorrect(),
                    message.getUnderstandingAnsweredAt() != null
                            ? message.getUnderstandingAnsweredAt() : message.getCreatedAt()));
        }
        return result;
    }

    static Double rate(long correct, long answered) {
        return answered == 0 ? null : Math.round(correct * 1000.0 / answered) / 10.0;
    }

    static String level(String value) {
        String normalized = trim(value).toUpperCase(Locale.ROOT);
        return LEVELS.contains(normalized) ? normalized : "UNKNOWN";
    }

    static boolean inRange(LocalDateTime time, LocalDateTime start, LocalDateTime end) {
        if (start == null && end == null) return true;
        if (time == null) return false;
        return (start == null || !time.isBefore(start)) && (end == null || !time.isAfter(end));
    }

    static boolean isAfter(LocalDateTime candidate, LocalDateTime current) {
        return candidate != null && (current == null || candidate.isAfter(current));
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    record Answer(boolean correct, LocalDateTime at) {
    }

    /** Activity of one student in one course. */
    static final class Counter {
        long questions;
        long answered;
        long correct;
        long sessions;
        long escalations;
        LocalDateTime lastActivityAt;
        TutorSession latestSession;

        void question(LocalDateTime at) {
            questions++;
            touch(at);
        }

        void answer(boolean isCorrect, LocalDateTime at) {
            answered++;
            if (isCorrect) correct++;
            touch(at);
        }

        void session(TutorSession session) {
            sessions++;
            LocalDateTime time = latestTime(session);
            touch(time);
            if (latestSession == null || isAfter(time, latestTime(latestSession))) latestSession = session;
        }

        void escalation(LocalDateTime at) {
            escalations++;
            touch(at);
        }

        void touch(LocalDateTime at) {
            if (isAfter(at, lastActivityAt)) lastActivityAt = at;
        }

        boolean isEmpty() {
            return questions == 0 && answered == 0 && sessions == 0 && escalations == 0;
        }

        String level() {
            return latestSession == null ? null : ActivityIndex.level(latestSession.getSupportLevel());
        }

        LocalDateTime levelTime() {
            return latestSession == null ? null : latestTime(latestSession);
        }

        private static LocalDateTime latestTime(TutorSession session) {
            return session.getUpdatedAt() != null ? session.getUpdatedAt() : session.getStartedAt();
        }
    }

    /** Adds counters of many (student, course) pairs; each student counted once. */
    static final class TotalsBuilder {
        private final Set<String> students = new HashSet<>();
        private final Set<String> asked = new HashSet<>();
        private final Set<String> answeredStudents = new HashSet<>();
        private final Map<String, Counter> latestLevel = new HashMap<>();
        private long questions;
        private long answered;
        private long correct;
        private long sessions;
        private long escalations;
        private LocalDateTime last;

        /** A student in scope, even with no activity (counted in studentCount). */
        TotalsBuilder student(String studentId) {
            students.add(studentId);
            return this;
        }

        TotalsBuilder add(String studentId, Counter counter) {
            students.add(studentId);
            questions += counter.questions;
            answered += counter.answered;
            correct += counter.correct;
            sessions += counter.sessions;
            escalations += counter.escalations;
            if (counter.questions > 0) asked.add(studentId);
            if (counter.answered > 0) answeredStudents.add(studentId);
            if (isAfter(counter.lastActivityAt, last)) last = counter.lastActivityAt;
            if (counter.latestSession != null) {
                latestLevel.merge(studentId, counter,
                        (current, next) -> isAfter(next.levelTime(), current.levelTime()) ? next : current);
            }
            return this;
        }

        Totals build() {
            Map<String, Long> levels = new LinkedHashMap<>();
            LEVELS.forEach(level -> levels.put(level, 0L));
            latestLevel.values().forEach(counter -> levels.merge(counter.level(), 1L, Long::sum));
            return new Totals(students.size(), asked.size(), questions, answeredStudents.size(), answered, correct,
                    answered - correct, rate(correct, answered), sessions, escalations, levels, last);
        }
    }
}
