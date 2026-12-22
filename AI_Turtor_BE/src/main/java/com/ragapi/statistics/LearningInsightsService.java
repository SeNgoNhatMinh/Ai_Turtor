package com.ragapi.statistics;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.AiAnswerReview;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.LearningInsights.AiQuality;
import com.ragapi.statistics.LearningInsights.CourseInsight;
import com.ragapi.statistics.LearningInsights.DailyPoint;
import com.ragapi.statistics.LearningInsights.Distribution;
import com.ragapi.statistics.LearningInsights.Engagement;
import com.ragapi.statistics.LearningInsights.EscalationSummary;
import com.ragapi.statistics.LearningInsights.Population;
import com.ragapi.statistics.LearningInsights.Progress;
import com.ragapi.statistics.LearningInsights.Ratings;
import com.ragapi.statistics.StatisticsModels.Range;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isBlank;

/**
 * Builds {@link LearningInsights} for the admin statistics page. Read-only: it reads the same
 * records as {@link LearningStatisticsService} (never message text) and changes no data.
 */
@Service
@RequiredArgsConstructor
public class LearningInsightsService {

    /** Known support levels from most to least support. */
    static final List<String> LEVEL_ORDER = List.of("HIGH_SUPPORT", "STANDARD", "CHALLENGE");
    static final List<String> STATUS_ORDER = List.of("SUCCESS", "PARTIAL", "SKIPPED", "INCOMPLETE", "TIMED_OUT", "FAILED");
    private static final String STUDENT_ROLE = "STUDENT";

    private final StatisticsDataReader reader;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final AiRequestStats aiRequestStats;

    public LearningInsights insights(LocalDate from, LocalDate to) {
        reader.prefetch();
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Set<String> students = userRepository.findByRoleInAndIsActiveTrue(List.of(STUDENT_ROLE)).stream()
                .filter(user -> user.getDeletedAt() == null)
                .map(User::getId)
                .collect(Collectors.toSet());

        Activity activity = new Activity();
        Map<String, Set<String>> enrolledByCourse = new HashMap<>();
        Set<String> enrolled = new HashSet<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            String studentId = enrollment.getStudentId();
            if (!students.contains(studentId) || isBlank(enrollment.getCourseId())) continue;
            enrolled.add(studentId);
            enrolledByCourse.computeIfAbsent(enrollment.getCourseId(), key -> new HashSet<>()).add(studentId);
        }

        readQuestions(students, start, end, activity);
        List<TutorSession> sessions = readSessions(students, start, end, activity);
        EscalationSummary escalations = readEscalations(students, start, end, activity);
        AiQuality ai = readRequests(start, end, activity);

        Set<String> population = new HashSet<>(enrolled);
        population.addAll(activity.byStudent.keySet());
        Set<String> active = activity.byStudent.entrySet().stream()
                .filter(entry -> entry.getValue().values().stream().anyMatch(item -> item.questions > 0))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
        Map<String, Set<LocalDate>> daysOf = new HashMap<>();
        activity.byStudent.forEach((studentId, byCourse) -> byCourse.values()
                .forEach(item -> daysOf.computeIfAbsent(studentId, key -> new HashSet<>()).addAll(item.questionDays)));
        long returning = active.stream().filter(id -> daysOf.getOrDefault(id, Set.of()).size() >= 2).count();

        Population summary = new Population(population.size(), enrolled.size(), active.size(), returning,
                activity.total(item -> item.questions), activity.total(item -> item.sessions));
        Engagement engagement = new Engagement(
                Distribution.of(active.stream().map(id -> activity.studentTotal(id, item -> item.questions)).toList()),
                Distribution.of(active.stream().map(id -> activity.studentTotal(id, item -> item.sessions)).toList()),
                Distribution.of(active.stream().map(id -> (long) daysOf.getOrDefault(id, Set.of()).size()).toList()));

        Map<String, PairProgress> progressByCourse = new HashMap<>();
        Progress progress = progress(sessions, progressByCourse);
        Ratings ratings = ratings(students, start, end);
        List<CourseInsight> courses = courses(enrolledByCourse, activity, progressByCourse);

        return new LearningInsights(new Range(from, to), summary, activity.daily(), activity.weekly(), ai, escalations, ratings,
                progress, engagement, courses);
    }

    // ------------------------------------------------------------------ Readers

    private void readQuestions(Set<String> students, LocalDateTime start, LocalDateTime end, Activity activity) {
        Map<String, AiConversation> conversations = new HashMap<>();
        for (AiConversation conversation : reader.conversations(null, null)) {
            if (conversation.getId() != null && students.contains(conversation.getUserId())
                    && !isBlank(conversation.getCourseId())) {
                conversations.put(conversation.getId(), conversation);
            }
        }
        if (conversations.isEmpty()) return;
        for (AiMessage message : reader.messages(conversations.keySet())) {
            AiConversation conversation = conversations.get(message.getConversationId());
            if (conversation == null || !STUDENT_ROLE.equalsIgnoreCase(trim(message.getRole()))) continue;
            LocalDateTime at = message.getCreatedAt();
            if (at == null || !inRange(at, start, end)) continue;
            CourseActivity item = activity.of(conversation.getUserId(), conversation.getCourseId());
            item.questions++;
            item.questionDays.add(at.toLocalDate());
            Day day = activity.day(at.toLocalDate());
            day.questions++;
            day.students.add(conversation.getUserId());
        }
    }

    private List<TutorSession> readSessions(Set<String> students, LocalDateTime start, LocalDateTime end,
                                            Activity activity) {
        List<TutorSession> result = new ArrayList<>();
        for (TutorSession session : reader.sessions(null, null)) {
            if (!students.contains(session.getStudentId()) || isBlank(session.getCourseId())) continue;
            LocalDateTime at = startOf(session);
            if (at == null || !inRange(at, start, end)) continue;
            activity.of(session.getStudentId(), session.getCourseId()).sessions++;
            activity.day(at.toLocalDate()).sessions++;
            result.add(session);
        }
        return result;
    }

    private EscalationSummary readEscalations(Set<String> students, LocalDateTime start, LocalDateTime end,
                                              Activity activity) {
        long waiting = 0;
        long inChat = 0;
        long resolved = 0;
        long cancelled = 0;
        for (QuestionEscalation escalation : reader.escalations(null, null)) {
            if (!students.contains(escalation.getUserId()) || isBlank(escalation.getCourseId())) continue;
            LocalDateTime at = escalation.getCreatedAt();
            if (at == null || !inRange(at, start, end)) continue;
            activity.of(escalation.getUserId(), escalation.getCourseId()).escalations++;
            activity.day(at.toLocalDate()).escalations++;
            switch (stage(escalation.getStatus())) {
                case "cancelled" -> cancelled++;
                case "chat" -> inChat++;
                case "resolved" -> resolved++;
                default -> waiting++;
            }
        }
        return new EscalationSummary(waiting + inChat + resolved + cancelled, waiting, inChat, resolved, cancelled);
    }

    private AiQuality readRequests(LocalDateTime start, LocalDateTime end, Activity activity) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        STATUS_ORDER.forEach(status -> byStatus.put(status, 0L));
        List<Double> seconds = new ArrayList<>();
        long answered = 0;
        List<AiRequestStats.Request> requests = aiRequestStats.requests(start, end);
        for (AiRequestStats.Request request : requests) {
            byStatus.merge(request.status(), 1L, Long::sum);
            boolean ok = request.answered();
            if (ok) {
                answered++;
                if (request.seconds() != null) seconds.add(request.seconds());
            }
            if (request.startedAt() != null) {
                Day day = activity.day(request.startedAt().toLocalDate());
                day.aiRequests++;
                if (ok) day.aiAnswered++;
            }
            if (!isBlank(request.courseId())) {
                long[] counts = activity.aiByCourse.computeIfAbsent(request.courseId(), key -> new long[2]);
                counts[0]++;
                if (ok) counts[1]++;
            }
        }
        return new AiQuality(requests.size(), answered, byStatus, Distribution.of(seconds));
    }

    private Ratings ratings(Set<String> students, LocalDateTime start, LocalDateTime end) {
        long reviews = 0;
        List<Integer> stars = new ArrayList<>();
        Map<Integer, Long> byStars = new LinkedHashMap<>();
        for (int value = 1; value <= 5; value++) byStars.put(value, 0L);
        long helpfulYes = 0;
        long helpfulAnswered = 0;
        long accurateYes = 0;
        long accurateAnswered = 0;
        for (AiAnswerReview review : reader.answerRatings()) {
            if (!students.contains(review.getStudentId())) continue;
            String role = trim(review.getReviewerRole()).toUpperCase(Locale.ROOT);
            if (!role.isEmpty() && !STUDENT_ROLE.equals(role)) continue;
            if (review.getCreatedAt() == null || !inRange(review.getCreatedAt(), start, end)) continue;
            reviews++;
            Integer rating = review.getRating();
            if (rating != null && rating >= 1 && rating <= 5) {
                stars.add(rating);
                byStars.merge(rating, 1L, Long::sum);
            }
            if (review.getHelpful() != null) {
                helpfulAnswered++;
                if (review.getHelpful()) helpfulYes++;
            }
            if (review.getAccurate() != null) {
                accurateAnswered++;
                if (review.getAccurate()) accurateYes++;
            }
        }
        return new Ratings(reviews, Distribution.of(stars), byStars, helpfulYes, helpfulAnswered, accurateYes,
                accurateAnswered);
    }

    // ----------------------------------------------------------------- Progress

    private Progress progress(List<TutorSession> sessions, Map<String, PairProgress> byCourse) {
        Map<String, Map<String, Long>> transitions = new LinkedHashMap<>();
        LEVEL_ORDER.forEach(first -> {
            Map<String, Long> row = new LinkedHashMap<>();
            LEVEL_ORDER.forEach(last -> row.put(last, 0L));
            transitions.put(first, row);
        });

        Map<String, List<TutorSession>> pairs = new HashMap<>();
        Map<String, TutorSession> latestOfStudent = new HashMap<>();
        for (TutorSession session : sessions) {
            latestOfStudent.merge(session.getStudentId(), session,
                    (current, next) -> isLater(latestOf(next), latestOf(current)) ? next : current);
            if (LEVEL_ORDER.contains(level(session.getSupportLevel()))) {
                pairs.computeIfAbsent(session.getStudentId() + "\u0000" + session.getCourseId(), key -> new ArrayList<>())
                        .add(session);
            }
        }

        long improved = 0;
        long same = 0;
        long declined = 0;
        for (List<TutorSession> pair : pairs.values()) {
            if (pair.size() < 2) continue;
            pair.sort(Comparator.comparing(LearningInsightsService::startOf, Comparator.nullsFirst(Comparator.naturalOrder())));
            String first = level(pair.get(0).getSupportLevel());
            String last = level(pair.get(pair.size() - 1).getSupportLevel());
            transitions.get(first).merge(last, 1L, Long::sum);
            int change = Integer.compare(LEVEL_ORDER.indexOf(last), LEVEL_ORDER.indexOf(first));
            PairProgress course = byCourse.computeIfAbsent(pair.get(0).getCourseId(), key -> new PairProgress());
            course.pairs++;
            if (change > 0) {
                improved++;
                course.improved++;
            } else if (change < 0) {
                declined++;
                course.declined++;
            } else {
                same++;
            }
        }

        Map<String, Long> current = new LinkedHashMap<>();
        ActivityIndex.LEVELS.forEach(value -> current.put(value, 0L));
        latestOfStudent.values().forEach(session -> current.merge(level(session.getSupportLevel()), 1L, Long::sum));
        return new Progress(improved + same + declined, improved, same, declined, transitions, current);
    }

    // ------------------------------------------------------------------ Courses

    private List<CourseInsight> courses(Map<String, Set<String>> enrolledByCourse, Activity activity,
                                        Map<String, PairProgress> progressByCourse) {
        Map<String, String> names = new TreeMap<>();
        for (Course course : courseRepository.findAll()) {
            if (!isBlank(course.getCourseId())) names.put(course.getCourseId(), course.getCourseName());
        }
        List<CourseInsight> result = new ArrayList<>();
        for (Map.Entry<String, String> course : names.entrySet()) {
            String courseId = course.getKey();
            Set<String> population = new HashSet<>(enrolledByCourse.getOrDefault(courseId, Set.of()));
            long active = 0;
            long questions = 0;
            long sessions = 0;
            long escalations = 0;
            for (Map.Entry<String, Map<String, CourseActivity>> student : activity.byStudent.entrySet()) {
                CourseActivity item = student.getValue().get(courseId);
                if (item == null) continue;
                population.add(student.getKey());
                if (item.questions > 0) active++;
                questions += item.questions;
                sessions += item.sessions;
                escalations += item.escalations;
            }
            long[] ai = activity.aiByCourse.getOrDefault(courseId, new long[2]);
            PairProgress progress = progressByCourse.getOrDefault(courseId, new PairProgress());
            result.add(new CourseInsight(courseId, course.getValue(), population.size(), active, questions, sessions,
                    escalations, ai[0], ai[1], progress.pairs, progress.improved, progress.declined));
        }
        return result;
    }

    // ------------------------------------------------------------------ Helpers

    /** Same grouping as the admin support-request page: waiting, chat, resolved or cancelled. */
    static String stage(String status) {
        String value = trim(status).toUpperCase(Locale.ROOT);
        if (value.equals("CANCELLED") || value.equals("ARCHIVED")) return "cancelled";
        if (value.equals("IN_CHAT")) return "chat";
        if (value.equals("COMPLETED") || value.startsWith("RESOLVED") || value.contains("ANSWERED")) return "resolved";
        return "waiting";
    }

    private static String level(String value) {
        return ActivityIndex.level(value);
    }

    private static LocalDateTime startOf(TutorSession session) {
        return session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
    }

    private static LocalDateTime latestOf(TutorSession session) {
        return session.getUpdatedAt() != null ? session.getUpdatedAt() : session.getStartedAt();
    }

    private static boolean isLater(LocalDateTime candidate, LocalDateTime current) {
        return candidate != null && (current == null || candidate.isAfter(current));
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class CourseActivity {
        long questions;
        long sessions;
        long escalations;
        final Set<LocalDate> questionDays = new HashSet<>();
    }

    private static final class PairProgress {
        long pairs;
        long improved;
        long declined;
    }

    private static final class Day {
        long questions;
        long sessions;
        long aiRequests;
        long aiAnswered;
        long escalations;
        final Set<String> students = new HashSet<>();
    }

    private static final class Activity {
        /** studentId -> courseId -> activity. */
        final Map<String, Map<String, CourseActivity>> byStudent = new HashMap<>();
        final Map<LocalDate, Day> days = new TreeMap<>();
        /** courseId -> [requests, answered]. */
        final Map<String, long[]> aiByCourse = new HashMap<>();

        CourseActivity of(String studentId, String courseId) {
            return byStudent.computeIfAbsent(studentId, key -> new HashMap<>())
                    .computeIfAbsent(courseId, key -> new CourseActivity());
        }

        Day day(LocalDate date) {
            return days.computeIfAbsent(date, key -> new Day());
        }

        long total(java.util.function.ToLongFunction<CourseActivity> pick) {
            return byStudent.values().stream().flatMap(byCourse -> byCourse.values().stream()).mapToLong(pick).sum();
        }

        long studentTotal(String studentId, java.util.function.ToLongFunction<CourseActivity> pick) {
            return byStudent.getOrDefault(studentId, Map.of()).values().stream().mapToLong(pick).sum();
        }

        List<DailyPoint> daily() {
            List<DailyPoint> result = new ArrayList<>();
            days.forEach((date, day) -> result.add(point(date, day)));
            return result;
        }

        List<DailyPoint> weekly() {
            Map<LocalDate, Day> weeks = new TreeMap<>();
            days.forEach((date, day) -> {
                Day week = weeks.computeIfAbsent(date.with(java.time.DayOfWeek.MONDAY), key -> new Day());
                week.questions += day.questions;
                week.sessions += day.sessions;
                week.aiRequests += day.aiRequests;
                week.aiAnswered += day.aiAnswered;
                week.escalations += day.escalations;
                week.students.addAll(day.students);
            });
            List<DailyPoint> result = new ArrayList<>();
            weeks.forEach((date, week) -> result.add(point(date, week)));
            return result;
        }

        private static DailyPoint point(LocalDate date, Day day) {
            return new DailyPoint(date, day.questions, day.students.size(), day.sessions, day.aiRequests,
                    day.aiAnswered, day.escalations);
        }
    }
}
