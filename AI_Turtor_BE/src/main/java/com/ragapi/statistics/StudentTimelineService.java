package com.ragapi.statistics;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.Course;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.StatisticsModels.Range;
import com.ragapi.statistics.StudentTimeline.CourseTimeline;
import com.ragapi.statistics.StudentTimeline.EscalationPoint;
import com.ragapi.statistics.StudentTimeline.QuestionDay;
import com.ragapi.statistics.StudentTimeline.QuizPoint;
import com.ragapi.statistics.StudentTimeline.SessionPoint;
import com.ragapi.statistics.StudentTimeline.Timeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isAfter;
import static com.ragapi.statistics.ActivityIndex.isBlank;

/**
 * "Diễn biến của sinh viên": the sessions (with their support level), quizzes, questions per day and
 * questions sent to a teacher of one student, course by course. Read-only; Admin only (controller).
 */
@Service
@RequiredArgsConstructor
public class StudentTimelineService {

    private static final List<String> LEVEL_ORDER = LearningInsightsService.LEVEL_ORDER;

    private final StatisticsDataReader reader;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;

    public Timeline timeline(String studentId, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        String id = isBlank(studentId) ? null : studentId.trim();
        User user = id == null ? null : userRepository.findById(id).orElse(null);
        if (user == null) {
            throw new NoSuchElementException("Không tìm thấy sinh viên: " + studentId);
        }
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Map<String, Builder> courses = new TreeMap<>();

        for (TutorSession session : reader.sessions(null, id)) {
            LocalDateTime at = session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
            if (isBlank(session.getCourseId()) || at == null || !inRange(at, start, end)) continue;
            courses.computeIfAbsent(session.getCourseId(), key -> new Builder())
                    .sessions.add(new SessionPoint(at, ActivityIndex.level(session.getSupportLevel())));
        }
        for (QuizSession quiz : reader.quizzesOf(id)) {
            if (!PracticeStatisticsService.isPractice(quiz) || !PracticeStatisticsService.isSubmitted(quiz)) continue;
            LocalDateTime at = PracticeStatisticsService.submittedAt(quiz);
            if (at == null || !inRange(at, start, end)) continue;
            courses.computeIfAbsent(quiz.getCourseId(), key -> new Builder())
                    .quizzes.add(new QuizPoint(at, PracticeStatisticsService.percentOf(quiz)));
        }
        Map<String, String> courseOfConversation = new HashMap<>();
        for (AiConversation conversation : reader.conversations(null, id)) {
            if (conversation.getId() != null && !isBlank(conversation.getCourseId())) {
                courseOfConversation.put(conversation.getId(), conversation.getCourseId());
            }
        }
        if (!courseOfConversation.isEmpty()) {
            for (AiMessage message : reader.messages(courseOfConversation.keySet())) {
                String courseId = courseOfConversation.get(message.getConversationId());
                if (courseId == null || message.getCreatedAt() == null || !inRange(message.getCreatedAt(), start, end)) continue;
                if (!"STUDENT".equalsIgnoreCase(message.getRole() == null ? "" : message.getRole().trim())) continue;
                Builder builder = courses.computeIfAbsent(courseId, key -> new Builder());
                builder.questionDays.merge(message.getCreatedAt().toLocalDate(), 1L, Long::sum);
                builder.touch(message.getCreatedAt());
            }
        }
        for (QuestionEscalation escalation : reader.escalations(null, id)) {
            if (isBlank(escalation.getCourseId()) || escalation.getCreatedAt() == null
                    || !inRange(escalation.getCreatedAt(), start, end)) continue;
            courses.computeIfAbsent(escalation.getCourseId(), key -> new Builder()).escalations.add(new EscalationPoint(
                    escalation.getCreatedAt(), escalation.getStatus(), escalation.getAssignedMentorName()));
        }

        Map<String, String> names = new HashMap<>();
        for (Course course : courseRepository.findAll()) {
            if (!isBlank(course.getCourseId())) names.put(course.getCourseId(), course.getCourseName());
        }
        List<CourseTimeline> result = new ArrayList<>();
        courses.forEach((courseId, builder) -> result.add(builder.build(courseId, names.get(courseId))));
        // The course the student worked on last comes first.
        result.sort(Comparator.comparing(CourseTimeline::lastActivityAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CourseTimeline::courseId));
        return new Timeline(new Range(from, to), user.getId(), result);
    }

    private static final class Builder {
        final List<SessionPoint> sessions = new ArrayList<>();
        final List<QuizPoint> quizzes = new ArrayList<>();
        final Map<LocalDate, Long> questionDays = new TreeMap<>();
        final List<EscalationPoint> escalations = new ArrayList<>();
        LocalDateTime last;

        void touch(LocalDateTime at) {
            if (isAfter(at, last)) last = at;
        }

        CourseTimeline build(String courseId, String courseName) {
            sessions.sort(Comparator.comparing(SessionPoint::at));
            quizzes.sort(Comparator.comparing(QuizPoint::at));
            escalations.sort(Comparator.comparing(EscalationPoint::at));
            sessions.forEach(point -> touch(point.at()));
            quizzes.forEach(point -> touch(point.at()));
            escalations.forEach(point -> touch(point.at()));

            List<String> known = sessions.stream().map(SessionPoint::supportLevel).filter(LEVEL_ORDER::contains).toList();
            String first = known.isEmpty() ? null : known.get(0);
            String latest = known.isEmpty() ? null : known.get(known.size() - 1);
            String trend = null;
            if (known.size() >= 2) {
                int change = Integer.compare(LEVEL_ORDER.indexOf(latest), LEVEL_ORDER.indexOf(first));
                trend = change > 0 ? "IMPROVED" : (change < 0 ? "DECLINED" : "SAME");
            }
            double sum = 0;
            long scored = 0;
            for (QuizPoint quiz : quizzes) {
                if (quiz.percent() != null) {
                    sum += quiz.percent();
                    scored++;
                }
            }
            List<QuestionDay> days = new ArrayList<>();
            questionDays.forEach((date, count) -> days.add(new QuestionDay(date, count)));
            long questions = questionDays.values().stream().mapToLong(Long::longValue).sum();
            return new CourseTimeline(courseId, courseName, first, latest, trend, sessions.size(), questions,
                    quizzes.size(), scored == 0 ? null : Math.round(sum * 10.0 / scored) / 10.0, escalations.size(), last,
                    List.copyOf(sessions), List.copyOf(quizzes), days, List.copyOf(escalations));
        }
    }
}
