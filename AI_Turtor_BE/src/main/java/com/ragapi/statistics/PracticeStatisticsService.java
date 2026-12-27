package com.ragapi.statistics;

import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.LearningInsights.Distribution;
import com.ragapi.statistics.PracticeStatistics.AttentionList;
import com.ragapi.statistics.PracticeStatistics.AttentionStudent;
import com.ragapi.statistics.PracticeStatistics.QuizCourse;
import com.ragapi.statistics.PracticeStatistics.QuizStatistics;
import com.ragapi.statistics.PracticeStatistics.QuizWeek;
import com.ragapi.statistics.PracticeStatistics.Reason;
import com.ragapi.statistics.StatisticsModels.Range;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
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
import java.util.TreeSet;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isAfter;
import static com.ragapi.statistics.ActivityIndex.isBlank;

/**
 * "Quiz luyện tập" and "Sinh viên cần chú ý" for the admin statistics page. Read-only: it reads quiz
 * attempts, tutor sessions and learning activity of active student accounts and changes no data.
 */
@Service
@RequiredArgsConstructor
public class PracticeStatisticsService {

    /** No learning activity for this many days (up to now) makes a student "inactive". */
    static final int INACTIVE_DAYS = 14;
    /** Average quiz score below this percentage, over at least MIN_QUIZ_COUNT quizzes, is "low". */
    static final double LOW_QUIZ_PERCENT = 50;
    static final int MIN_QUIZ_COUNT = 2;
    static final List<String> REASON_ORDER = List.of("HIGH_SUPPORT", "DECLINED", "LOW_QUIZ", "INACTIVE", "NEVER_USED");

    private static final String STUDENT_ROLE = "STUDENT";
    private static final String SUBMITTED = "SUBMITTED";
    private static final String GENERATED = "GENERATED";
    private static final String SELF_PRACTICE = "SELF_PRACTICE";
    private static final String HIGH_SUPPORT = "HIGH_SUPPORT";
    /** Known support levels from most to least support (same order as the progress figures). */
    private static final List<String> LEVEL_ORDER = LearningInsightsService.LEVEL_ORDER;

    private final StatisticsDataReader reader;
    private final CourseRepository courseRepository;
    private final UserRepository userRepository;

    // ------------------------------------------------------------------ Quizzes

    public QuizStatistics quizzes(LocalDate from, LocalDate to) {
        reader.prefetch();
        checkRange(from, to);
        LocalDateTime start = start(from);
        LocalDateTime end = end(to);
        Set<String> students = activeStudents().keySet();
        Set<String> enrolled = new HashSet<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            if (students.contains(enrollment.getStudentId()) && !isBlank(enrollment.getCourseId())) {
                enrolled.add(enrollment.getStudentId());
            }
        }

        Map<String, CourseCounter> byCourse = new TreeMap<>();
        Map<LocalDate, double[]> weeks = new TreeMap<>();
        Set<String> practised = new HashSet<>();
        List<Double> scores = new ArrayList<>();
        Map<String, Long> bands = new LinkedHashMap<>();
        bands.put("LOW", 0L);
        bands.put("MEDIUM", 0L);
        bands.put("HIGH", 0L);
        long attempts = 0;
        long unfinished = 0;

        for (QuizSession quiz : practiceQuizzes(reader, students)) {
            CourseCounter course = null;
            if (isSubmitted(quiz)) {
                LocalDateTime at = submittedAt(quiz);
                if (at == null || !inRange(at, start, end)) continue;
                course = byCourse.computeIfAbsent(quiz.getCourseId(), key -> new CourseCounter());
                attempts++;
                course.attempts++;
                practised.add(quiz.getStudentId());
                course.students.add(quiz.getStudentId());
                double[] week = weeks.computeIfAbsent(at.toLocalDate().with(DayOfWeek.MONDAY), key -> new double[3]);
                week[0]++;
                Double percent = percentOf(quiz);
                if (percent != null) {
                    scores.add(percent);
                    bands.merge(band(percent), 1L, Long::sum);
                    course.sum += percent;
                    course.scored++;
                    if (percent < LOW_QUIZ_PERCENT) course.low++;
                    week[1] += percent;
                    week[2]++;
                }
            } else if (GENERATED.equalsIgnoreCase(trim(quiz.getStatus()))) {
                if (!inRange(quiz.getCreatedAt(), start, end)) continue;
                unfinished++;
                byCourse.computeIfAbsent(quiz.getCourseId(), key -> new CourseCounter()).unfinished++;
            }
        }

        Map<String, String> names = courseNames();
        List<QuizCourse> courses = new ArrayList<>();
        byCourse.forEach((courseId, counter) -> courses.add(new QuizCourse(courseId, names.get(courseId),
                counter.students.size(), counter.attempts, counter.unfinished,
                average(counter.sum, counter.scored), counter.low)));
        courses.sort(Comparator.comparingLong(QuizCourse::attemptCount).reversed()
                .thenComparing(QuizCourse::courseId));
        List<QuizWeek> weekly = new ArrayList<>();
        weeks.forEach((date, week) -> weekly.add(new QuizWeek(date, (long) week[0], average(week[1], (long) week[2]))));

        Set<String> scope = new HashSet<>(enrolled);
        scope.addAll(practised);
        return new QuizStatistics(new Range(from, to), attempts, unfinished, practised.size(), scope.size(),
                Distribution.of(scores), bands, weekly, courses);
    }

    // ---------------------------------------------------------------- Attention

    public AttentionList attention(LocalDate from, LocalDate to) {
        reader.prefetch();
        return attention(from, to, LocalDateTime.now());
    }

    /** `now` is the moment "inactive" is measured to (a parameter so tests can fix it). */
    AttentionList attention(LocalDate from, LocalDate to, LocalDateTime now) {
        checkRange(from, to);
        LocalDateTime start = start(from);
        LocalDateTime end = end(to);
        Map<String, User> students = activeStudents();
        Map<String, Map<String, List<Reason>>> reasons = new HashMap<>();

        // Support level per course: the sessions of the range, first against latest.
        Map<String, List<TutorSession>> pairs = new HashMap<>();
        for (TutorSession session : reader.sessions(null, null)) {
            if (!students.containsKey(session.getStudentId()) || isBlank(session.getCourseId())) continue;
            if (!inRange(startOf(session), start, end)) continue;
            pairs.computeIfAbsent(session.getStudentId() + "\u0000" + session.getCourseId(), key -> new ArrayList<>())
                    .add(session);
        }
        for (List<TutorSession> pair : pairs.values()) {
            pair.sort(Comparator.comparing(PracticeStatisticsService::startOf, Comparator.nullsFirst(Comparator.naturalOrder())));
            TutorSession latest = pair.get(pair.size() - 1);
            String studentId = latest.getStudentId();
            String courseId = latest.getCourseId();
            List<String> known = pair.stream().map(session -> ActivityIndex.level(session.getSupportLevel()))
                    .filter(LEVEL_ORDER::contains).toList();
            boolean declined = false;
            if (known.size() >= 2) {
                String first = known.get(0);
                String last = known.get(known.size() - 1);
                if (LEVEL_ORDER.indexOf(last) < LEVEL_ORDER.indexOf(first)) {
                    add(reasons, studentId, new Reason("DECLINED", courseId, first, last, null, null, null));
                    declined = true;
                }
            }
            // A drop to "Hỗ trợ cao" is already said by DECLINED.
            if (!declined && HIGH_SUPPORT.equals(ActivityIndex.level(latest.getSupportLevel()))) {
                add(reasons, studentId, new Reason(HIGH_SUPPORT, courseId, null, HIGH_SUPPORT, null, null, null));
            }
        }

        // Quiz scores per course in the range; every quiz counts towards the last activity.
        Map<String, LocalDateTime> lastActivity = new HashMap<>();
        Map<String, double[]> quizByPair = new TreeMap<>();
        for (QuizSession quiz : practiceQuizzes(reader, students.keySet())) {
            LocalDateTime at = isSubmitted(quiz) ? submittedAt(quiz) : quiz.getCreatedAt();
            if (at != null) {
                lastActivity.merge(quiz.getStudentId(), at, (current, next) -> next.isAfter(current) ? next : current);
            }
            Double percent = isSubmitted(quiz) ? percentOf(quiz) : null;
            if (percent == null || !inRange(submittedAt(quiz), start, end)) continue;
            double[] sum = quizByPair.computeIfAbsent(quiz.getStudentId() + "\u0000" + quiz.getCourseId(), key -> new double[2]);
            sum[0] += percent;
            sum[1]++;
        }
        quizByPair.forEach((key, sum) -> {
            Double average = average(sum[0], (long) sum[1]);
            if (sum[1] >= MIN_QUIZ_COUNT && average != null && average < LOW_QUIZ_PERCENT) {
                String[] parts = key.split("\u0000", 2);
                add(reasons, parts[0], new Reason("LOW_QUIZ", parts[1], null, null, average, (long) sum[1], null));
            }
        });

        Map<String, CourseEnrollment> enrollments = new HashMap<>();
        Map<String, Set<String>> classes = new HashMap<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            if (isBlank(enrollment.getStudentId()) || isBlank(enrollment.getCourseId())) continue;
            enrollments.putIfAbsent(enrollment.getStudentId(), enrollment);
            classes.computeIfAbsent(enrollment.getStudentId(), key -> new TreeSet<>())
                    .add(isBlank(enrollment.getClassId()) ? enrollment.getCourseId().trim()
                            : enrollment.getCourseId().trim() + "/" + enrollment.getClassId().trim());
        }

        // Inactive: learned before, but nothing in the last INACTIVE_DAYS days (all time, up to now).
        // Never used: enrolled, but no learning activity at all.
        ActivityIndex all = ActivityIndex.load(reader, null, null, null, null);
        for (String studentId : students.keySet()) {
            LocalDateTime last = lastActivity.get(studentId);
            for (ActivityIndex.Counter counter : all.coursesOf(studentId).values()) {
                if (isAfter(counter.lastActivityAt, last)) last = counter.lastActivityAt;
            }
            if (last == null) {
                if (enrollments.containsKey(studentId)) {
                    add(reasons, studentId, new Reason("NEVER_USED", null, null, null, null, null, null));
                }
                continue;
            }
            lastActivity.put(studentId, last);
            long days = Duration.between(last, now).toDays();
            if (days >= INACTIVE_DAYS) {
                add(reasons, studentId, new Reason("INACTIVE", null, null, null, null, null, days));
            }
        }

        Map<String, Long> counts = new LinkedHashMap<>();
        REASON_ORDER.forEach(type -> counts.put(type, 0L));
        List<AttentionStudent> rows = new ArrayList<>();
        reasons.forEach((studentId, byType) -> {
            List<Reason> list = new ArrayList<>();
            for (String type : REASON_ORDER) {
                List<Reason> ofType = byType.getOrDefault(type, List.of());
                if (ofType.isEmpty()) continue;
                counts.merge(type, 1L, Long::sum);
                ofType.stream().sorted(Comparator.comparing(Reason::courseId, Comparator.nullsLast(Comparator.naturalOrder())))
                        .forEach(list::add);
            }
            User user = students.get(studentId);
            CourseEnrollment enrollment = enrollments.get(studentId);
            rows.add(new AttentionStudent(studentId,
                    firstNonBlank(user.getStudentCode(), enrollment == null ? null : enrollment.getStudentCode()),
                    firstNonBlank(user.getFullName(), enrollment == null ? null : enrollment.getStudentName()),
                    firstNonBlank(user.getEmail(), enrollment == null ? null : enrollment.getStudentEmail()),
                    List.copyOf(classes.getOrDefault(studentId, Set.of())), lastActivity.get(studentId), list));
        });
        rows.sort(Comparator.comparingInt((AttentionStudent row) -> -row.reasons().size())
                .thenComparingInt(row -> REASON_ORDER.indexOf(row.reasons().get(0).type()))
                .thenComparing(AttentionStudent::studentName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return new AttentionList(new Range(from, to), INACTIVE_DAYS, LOW_QUIZ_PERCENT, MIN_QUIZ_COUNT, counts, rows);
    }

    // ------------------------------------------------------------------ Helpers

    /** Self-practice quizzes (and older ones without a type) of the given students that name a course. */
    static List<QuizSession> practiceQuizzes(StatisticsDataReader reader, Set<String> students) {
        List<QuizSession> result = new ArrayList<>();
        for (QuizSession quiz : reader.quizzes()) {
            if (students.contains(quiz.getStudentId()) && isPractice(quiz)) result.add(quiz);
        }
        return result;
    }

    /** A self-practice quiz (or an older one without a type) that names a course. */
    static boolean isPractice(QuizSession quiz) {
        if (isBlank(quiz.getCourseId())) return false;
        String type = trim(quiz.getQuizType()).toUpperCase(Locale.ROOT);
        return type.isEmpty() || SELF_PRACTICE.equals(type);
    }

    /** Active, not deleted student accounts by id (the same people as the other statistics). */
    private Map<String, User> activeStudents() {
        Map<String, User> result = new HashMap<>();
        for (User user : userRepository.findByRoleInAndIsActiveTrue(List.of(STUDENT_ROLE))) {
            if (user.getDeletedAt() == null && user.getId() != null) result.put(user.getId(), user);
        }
        return result;
    }

    private Map<String, String> courseNames() {
        Map<String, String> names = new HashMap<>();
        for (Course course : courseRepository.findAll()) {
            if (!isBlank(course.getCourseId())) names.put(course.getCourseId(), course.getCourseName());
        }
        return names;
    }

    private static void add(Map<String, Map<String, List<Reason>>> reasons, String studentId, Reason reason) {
        reasons.computeIfAbsent(studentId, key -> new HashMap<>())
                .computeIfAbsent(reason.type(), key -> new ArrayList<>())
                .add(reason);
    }

    static boolean isSubmitted(QuizSession quiz) {
        return SUBMITTED.equalsIgnoreCase(trim(quiz.getStatus()));
    }

    static LocalDateTime submittedAt(QuizSession quiz) {
        return quiz.getSubmittedAt() != null ? quiz.getSubmittedAt() : quiz.getUpdatedAt();
    }

    /** The stored percentage, or score / maxScore when an older attempt has none. */
    static Double percentOf(QuizSession quiz) {
        if (quiz.getPercentage() != null) return quiz.getPercentage();
        if (quiz.getScore() != null && quiz.getMaxScore() != null && quiz.getMaxScore() > 0) {
            return Math.round(quiz.getScore() * 10000.0 / quiz.getMaxScore()) / 100.0;
        }
        return null;
    }

    static String band(double percent) {
        if (percent < LOW_QUIZ_PERCENT) return "LOW";
        return percent < 80 ? "MEDIUM" : "HIGH";
    }

    private static Double average(double sum, long n) {
        return n == 0 ? null : Math.round(sum * 10.0 / n) / 10.0;
    }

    private static LocalDateTime startOf(TutorSession session) {
        return session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
    }

    private static LocalDateTime start(LocalDate from) {
        return from == null ? null : from.atStartOfDay();
    }

    private static LocalDateTime end(LocalDate to) {
        return to == null ? null : to.atTime(LocalTime.MAX);
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
    }

    private static String firstNonBlank(String first, String second) {
        return !isBlank(first) ? first : (!isBlank(second) ? second : null);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class CourseCounter {
        final Set<String> students = new HashSet<>();
        long attempts;
        long unfinished;
        long low;
        long scored;
        double sum;
    }
}
