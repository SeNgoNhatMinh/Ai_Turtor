package com.ragapi.statistics;

import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.AiAnswerReview;
import com.ragapi.harness.entity.ExpertTask;
import com.ragapi.harness.entity.KnowledgeCandidate;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.ActivityIndex.Counter;
import com.ragapi.statistics.ActivityIndex.TotalsBuilder;
import com.ragapi.statistics.StatisticsModels.AiCompletion;
import com.ragapi.statistics.StatisticsModels.CourseDetail;
import com.ragapi.statistics.StatisticsModels.CourseProgress;
import com.ragapi.statistics.StatisticsModels.CourseRow;
import com.ragapi.statistics.StatisticsModels.Overview;
import com.ragapi.statistics.StatisticsModels.Range;
import com.ragapi.statistics.StatisticsModels.SeniorRow;
import com.ragapi.statistics.StatisticsModels.StudentCourseRow;
import com.ragapi.statistics.StatisticsModels.StudentDetail;
import com.ragapi.statistics.StatisticsModels.StudentRow;
import com.ragapi.statistics.StatisticsModels.TeacherRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isAfter;
import static com.ragapi.statistics.ActivityIndex.isBlank;
import static com.ragapi.statistics.ActivityIndex.rate;

/**
 * Learning statistics for the Admin statistics page. Read-only: it changes no data.
 * Only Admin can call it (checked in LearningStatisticsController).
 */
@Service
@RequiredArgsConstructor
public class LearningStatisticsService {

    static final Set<String> TEACHER_ROLES = Set.of("TEACHER", "MENTOR");
    static final String SENIOR_ROLE = "SENIOR_MENTOR";
    static final String STUDENT_ROLE = "STUDENT";
    /** Escalation statuses after the teacher has answered or closed it. */
    static final Set<String> ESCALATION_RESOLVED = Set.of("COMPLETED", "CLOSED", "RESOLVED_INDEXED",
            "ANSWERED_PENDING_SENIOR_REVIEW", "ANSWERED_KNOWLEDGE_REJECTED", "ANSWERED_NO_KNOWLEDGE_CANDIDATE");

    private final StatisticsDataReader reader;
    private final CourseRepository courseRepository;
    private final ClassSectionRepository classSectionRepository;
    private final UserRepository userRepository;
    private final AiRequestStats aiRequestStats;
    private final CourseInfoReader courseInfoReader;

    // -------------------------------------------------------------- Overview

    /** Whole system (Admin). */
    public Overview overview(LocalDate from, LocalDate to) {
        reader.prefetch();
        checkRange(from, to);
        ActivityIndex index = ActivityIndex.load(reader, null, from, to);
        Set<String> students = activeStudentIds();
        Set<String> unlinked = new HashSet<>();
        TotalsBuilder totals = new TotalsBuilder();
        reader.enrollments(null, null).forEach(enrollment -> {
            String studentId = enrollment.getStudentId();
            if (isBlank(studentId)) return;
            if (students.contains(studentId)) totals.student(studentId); else unlinked.add(studentId);
        });
        index.students().forEach(studentId -> {
            if (!students.contains(studentId)) {
                unlinked.add(studentId);
                return;
            }
            index.coursesOf(studentId).values().forEach(counter -> totals.add(studentId, counter));
        });
        Map<String, Long> accounts = activeUsers(List.of(STUDENT_ROLE, "TEACHER", "MENTOR", SENIOR_ROLE)).stream()
                .collect(Collectors.groupingBy(user -> role(user.getRole()), Collectors.counting()));
        return new Overview(new Range(from, to),
                courseRepository.count(),
                classSectionRepository.count(),
                accounts.getOrDefault(STUDENT_ROLE, 0L),
                accounts.getOrDefault("TEACHER", 0L) + accounts.getOrDefault("MENTOR", 0L),
                accounts.getOrDefault(SENIOR_ROLE, 0L),
                totals.build(),
                AiRequestStats.sum(aiRequestStats.byCourse(null, start(from), end(to)).values()),
                unlinked.size(),
                unlinkedReasons(unlinked));
    }

    // --------------------------------------------------------------- Courses

    /** One row per course. */
    public List<CourseRow> courses(LocalDate from, LocalDate to) {
        reader.prefetch();
        checkRange(from, to);
        ActivityIndex index = ActivityIndex.load(reader, null, from, to);
        Map<String, List<CourseEnrollment>> enrollmentsByCourse = reader.enrollments(null, null).stream()
                .filter(enrollment -> !isBlank(enrollment.getStudentId()))
                .collect(Collectors.groupingBy(CourseEnrollment::getCourseId));
        Map<String, Long> classCount = classSectionRepository.findAll().stream()
                .filter(section -> !isBlank(section.getCourseId()))
                .collect(Collectors.groupingBy(ClassSection::getCourseId, Collectors.counting()));

        Map<String, AiCompletion> ai = aiRequestStats.byCourse(null, start(from), end(to));
        Set<String> students = activeStudentIds();
        List<CourseRow> rows = new ArrayList<>();
        for (Course course : courseRepository.findAll()) {
            String courseId = course.getCourseId();
            if (isBlank(courseId)) continue;
            Map<String, CourseEnrollment> enrolled =
                    enrolledInScope(enrollmentsByCourse.getOrDefault(courseId, List.of()), null);
            TotalsBuilder totals = new TotalsBuilder();
            scopedStudents(index, courseId, enrolled, true).stream()
                    .filter(students::contains)
                    .forEach(studentId -> totals.add(studentId, index.get(studentId, courseId)));
            rows.add(new CourseRow(courseId, course.getCourseName(), classCount.getOrDefault(courseId, 0L), totals.build(),
                    ai.getOrDefault(courseId, AiCompletion.NONE)));
        }
        rows.sort(Comparator.comparing(CourseRow::courseId));
        return rows;
    }

    /** One course with one row per student. classId is optional. */
    public CourseDetail courseDetail(String courseId, String classId, LocalDate from, LocalDate to) {
        checkRange(from, to);
        Course course = courseRepository.findByCourseId(trim(courseId))
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy môn học: " + courseId));
        String safeCourse = course.getCourseId();
        String safeClass = trim(classId);
        Set<String> classes = safeClass == null ? null : Set.of(safeClass);

        ActivityIndex index = ActivityIndex.load(reader, List.of(safeCourse), from, to);
        List<CourseEnrollment> allEnrollments = reader.enrollments(List.of(safeCourse), null).stream()
                .filter(enrollment -> !isBlank(enrollment.getStudentId()))
                .toList();
        Map<String, CourseEnrollment> enrolled = enrolledInScope(allEnrollments, classes);
        Set<String> active = activeStudentIds();
        Set<String> students = new LinkedHashSet<>(scopedStudents(index, safeCourse, enrolled, classes == null));
        students.retainAll(active);
        Map<String, User> users = users(students);

        TotalsBuilder totals = new TotalsBuilder();
        List<StudentRow> rows = new ArrayList<>();
        for (String studentId : students) {
            Counter counter = index.get(studentId, safeCourse);
            totals.add(studentId, counter);
            CourseEnrollment enrollment = enrolled.get(studentId);
            rows.add(studentRow(studentId, users.get(studentId), enrollment,
                    enrollment == null ? null : enrollment.getClassId(), 1, counter));
        }
        rows.sort(byActivityThenCode());
        List<String> classIds = allEnrollments.stream().map(CourseEnrollment::getClassId).filter(id -> !isBlank(id))
                .collect(Collectors.toCollection(TreeSet::new)).stream().toList();
        long classCount = classes != null ? 1 : classSectionRepository.findByCourseId(safeCourse).size();
        return new CourseDetail(new Range(from, to),
                new CourseRow(safeCourse, course.getCourseName(), classCount, totals.build(),
                        aiRequestStats.byCourse(List.of(safeCourse), start(from), end(to))
                                .getOrDefault(safeCourse, AiCompletion.NONE)),
                safeClass, classIds, rows, courseInfoReader.read(course));
    }

    // -------------------------------------------------------------- Students

    /** Every active student account with totals over all courses (Admin). */
    public List<StudentRow> students(LocalDate from, LocalDate to) {
        reader.prefetch();
        checkRange(from, to);
        ActivityIndex index = ActivityIndex.load(reader, null, from, to);
        Map<String, Set<String>> coursesByStudent = new HashMap<>();
        Map<String, CourseEnrollment> anyEnrollment = new HashMap<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            if (isBlank(enrollment.getStudentId())) continue;
            coursesByStudent.computeIfAbsent(enrollment.getStudentId(), key -> new LinkedHashSet<>())
                    .add(enrollment.getCourseId());
            anyEnrollment.putIfAbsent(enrollment.getStudentId(), enrollment);
        }
        List<StudentRow> rows = new ArrayList<>();
        for (User user : activeUsers(List.of(STUDENT_ROLE))) {
            Set<String> courses = new LinkedHashSet<>(coursesByStudent.getOrDefault(user.getId(), Set.of()));
            courses.addAll(index.coursesOf(user.getId()).keySet());
            rows.add(studentRow(user.getId(), user, anyEnrollment.get(user.getId()), null, courses.size(),
                    merged(index.coursesOf(user.getId()).values())));
        }
        rows.sort(Comparator.comparing(StudentRow::studentName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return rows;
    }

    /** One student, one row per course (Admin, or the student about themselves). */
    public StudentDetail studentDetail(String studentId, LocalDate from, LocalDate to) {
        checkRange(from, to);
        String safeStudent = trim(studentId);
        User user = safeStudent == null ? null : userRepository.findById(safeStudent).orElse(null);
        if (user == null) {
            throw new NoSuchElementException("Không tìm thấy sinh viên: " + studentId);
        }
        Map<String, CourseEnrollment> enrollments = new LinkedHashMap<>();
        reader.enrollments(null, safeStudent)
                .forEach(enrollment -> enrollments.putIfAbsent(enrollment.getCourseId(), enrollment));
        ActivityIndex index = ActivityIndex.load(reader, null, safeStudent, from, to);
        Map<String, Counter> activity = index.coursesOf(safeStudent);
        Set<String> courseIds = new TreeSet<>(enrollments.keySet());
        courseIds.addAll(activity.keySet());
        Map<String, String> names = courseRepository.findAll().stream()
                .filter(course -> !isBlank(course.getCourseId()))
                .collect(Collectors.toMap(Course::getCourseId, course -> nullToEmpty(course.getCourseName()),
                        (left, right) -> left));

        List<StudentCourseRow> rows = new ArrayList<>();
        for (String courseId : courseIds) {
            Counter counter = activity.getOrDefault(courseId, new Counter());
            CourseEnrollment enrollment = enrollments.get(courseId);
            rows.add(new StudentCourseRow(courseId, names.getOrDefault(courseId, ""),
                    enrollment == null ? null : enrollment.getClassId(),
                    counter.questions, counter.answered, counter.correct, counter.answered - counter.correct,
                    rate(counter.correct, counter.answered), counter.sessions, counter.escalations,
                    counter.level(), counter.lastActivityAt));
        }
        StudentRow summary = studentRow(safeStudent, user, enrollments.values().stream().findFirst().orElse(null),
                null, courseIds.size(), merged(activity.values()));
        return new StudentDetail(new Range(from, to), summary, rows);
    }

    /** Course name, questions and correct rate of every course of one student, for their profile page. */
    public List<CourseProgress> courseProgress(String studentId) {
        return studentDetail(studentId, null, null).courses().stream()
                .map(row -> new CourseProgress(row.courseId(), row.courseName(), row.questionCount(),
                        row.answeredCount(), row.correctCount(), row.correctRate()))
                .toList();
    }

    // -------------------------------------------------------------- Teachers

    /** Every active teacher, their classes and the learning totals of the students in those classes (Admin). */
    public List<TeacherRow> teachers(LocalDate from, LocalDate to) {
        reader.prefetch();
        checkRange(from, to);
        ActivityIndex index = ActivityIndex.load(reader, null, from, to);
        Map<String, List<ClassSection>> sectionsByTeacher = classSectionRepository.findAll().stream()
                .filter(section -> !isBlank(section.getTeacherId()) && !isBlank(section.getCourseId()))
                .collect(Collectors.groupingBy(ClassSection::getTeacherId));
        Set<String> activeStudents = activeStudentIds();
        Map<String, List<String>> studentsByClass = new HashMap<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            if (activeStudents.contains(enrollment.getStudentId())) {
                studentsByClass.computeIfAbsent(classKey(enrollment.getCourseId(), enrollment.getClassId()),
                        key -> new ArrayList<>()).add(enrollment.getStudentId());
            }
        }
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Map<String, long[]> escalations = new HashMap<>();   // teacherId -> [assigned, resolved, open]
        for (QuestionEscalation escalation : reader.escalations(null, null)) {
            if (isBlank(escalation.getAssignedMentorId()) || !inRange(escalation.getCreatedAt(), start, end)) continue;
            long[] counts = escalations.computeIfAbsent(escalation.getAssignedMentorId(), key -> new long[3]);
            String status = nullToEmpty(escalation.getStatus()).toUpperCase(Locale.ROOT);
            counts[0]++;
            if (ESCALATION_RESOLVED.contains(status)) counts[1]++;
            else if (!"CANCELLED".equals(status)) counts[2]++;
        }

        List<TeacherRow> rows = new ArrayList<>();
        for (User teacher : activeUsers(List.copyOf(TEACHER_ROLES))) {
            List<ClassSection> sections = sectionsByTeacher.getOrDefault(teacher.getId(), List.of());
            TotalsBuilder totals = new TotalsBuilder();
            List<String> classes = new ArrayList<>();
            for (ClassSection section : sections) {
                classes.add(section.getCourseId() + "/" + section.getClassId());
                for (String studentId : studentsByClass.getOrDefault(
                        classKey(section.getCourseId(), section.getClassId()), List.of())) {
                    totals.add(studentId, index.get(studentId, section.getCourseId()));
                }
            }
            classes.sort(null);
            long[] counts = escalations.getOrDefault(teacher.getId(), new long[3]);
            rows.add(new TeacherRow(teacher.getId(), displayName(teacher), teacher.getEmail(), sections.size(),
                    classes, totals.build(), counts[0], counts[1], counts[2]));
        }
        rows.sort(Comparator.comparing(TeacherRow::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return rows;
    }

    // --------------------------------------------------------------- Seniors

    /** Every active Senior Mentor and the review work they did (Admin). */
    public List<SeniorRow> seniors(LocalDate from, LocalDate to) {
        checkRange(from, to);
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Map<String, SeniorCounter> counters = new HashMap<>();
        for (AiAnswerReview review : reader.seniorAnswerReviews()) {
            if (inRange(review.getSeniorReviewedAt(), start, end)) {
                counters.computeIfAbsent(review.getSeniorReviewerId(), key -> new SeniorCounter())
                        .reviewed(review.getSeniorReviewedAt());
            }
        }
        for (KnowledgeCandidate candidate : reader.reviewedKnowledgeCandidates()) {
            if (!inRange(candidate.getReviewedAt(), start, end)) continue;
            String status = nullToEmpty(candidate.getStatus()).toUpperCase(Locale.ROOT);
            SeniorCounter counter = counters.computeIfAbsent(candidate.getReviewedBy(), key -> new SeniorCounter());
            if ("INDEXED".equals(status)) counter.approved(candidate.getReviewedAt());
            else if ("REJECTED".equals(status)) counter.rejected(candidate.getReviewedAt());
        }
        for (ExpertTask task : reader.expertTasks()) {
            if (inRange(task.getCreatedAt(), start, end)) {
                counters.computeIfAbsent(task.getCreatedBy(), key -> new SeniorCounter()).task(task.getCreatedAt());
            }
        }
        List<SeniorRow> rows = new ArrayList<>();
        for (User senior : activeUsers(List.of(SENIOR_ROLE))) {
            SeniorCounter counter = counters.getOrDefault(senior.getId(), new SeniorCounter());
            rows.add(new SeniorRow(senior.getId(), displayName(senior), senior.getEmail(), counter.reviews,
                    counter.approved, counter.rejected, counter.tasks, counter.last));
        }
        rows.sort(Comparator.comparing(SeniorRow::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return rows;
    }

    // --------------------------------------------------------------- Helpers

    /** classes == null means every class. */
    private static Map<String, CourseEnrollment> enrolledInScope(List<CourseEnrollment> enrollments, Set<String> classes) {
        Map<String, CourseEnrollment> result = new LinkedHashMap<>();
        for (CourseEnrollment enrollment : enrollments) {
            if (classes == null || classes.contains(enrollment.getClassId())) {
                result.putIfAbsent(enrollment.getStudentId(), enrollment);
            }
        }
        return result;
    }

    /** Enrolled students; with full scope also students who were active without an enrollment row. */
    private static Set<String> scopedStudents(ActivityIndex index, String courseId,
                                              Map<String, CourseEnrollment> enrolled, boolean includeUnenrolled) {
        Set<String> students = new LinkedHashSet<>(enrolled.keySet());
        if (includeUnenrolled) {
            for (String studentId : index.students()) {
                if (index.coursesOf(studentId).containsKey(courseId)) students.add(studentId);
            }
        }
        return students;
    }

    private Map<String, User> users(Collection<String> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<String, User> result = new HashMap<>();
        userRepository.findAllById(ids).forEach(user -> result.put(user.getId(), user));
        return result;
    }

    /** Why each left-out ID is not counted as a student (see Overview.unlinkedByReason). */
    private Map<String, Long> unlinkedReasons(Set<String> ids) {
        Map<String, User> accounts = users(ids);
        Map<String, Long> reasons = new TreeMap<>();
        for (String id : ids) {
            User user = accounts.get(id);
            String role = user == null ? "" : role(user.getRole());
            String reason;
            if (user == null) reason = "NO_ACCOUNT";
            else if (user.getDeletedAt() != null) reason = "DELETED";
            else if (STUDENT_ROLE.equals(role)) reason = "LOCKED_STUDENT";
            else if (TEACHER_ROLES.contains(role)) reason = "TEACHER";
            else if (SENIOR_ROLE.equals(role)) reason = SENIOR_ROLE;
            else reason = "ADMIN";
            reasons.merge(reason, 1L, Long::sum);
        }
        return reasons;
    }

    /**
     * Student counts everywhere use the same people as the accounts page: active, not deleted
     * student accounts. Enrollments or activity of other IDs are left out (see Overview.unlinkedStudentCount).
     */
    private Set<String> activeStudentIds() {
        return activeUsers(List.of(STUDENT_ROLE)).stream().map(User::getId).collect(Collectors.toSet());
    }

    private List<User> activeUsers(List<String> roles) {
        return userRepository.findByRoleInAndIsActiveTrue(roles).stream()
                .filter(user -> user.getDeletedAt() == null)
                .toList();
    }

    private static StudentRow studentRow(String studentId, User user, CourseEnrollment enrollment, String classId,
                                         long courseCount, Counter counter) {
        return new StudentRow(
                studentId,
                firstNonBlank(user == null ? null : user.getStudentCode(),
                        enrollment == null ? null : enrollment.getStudentCode()),
                firstNonBlank(user == null ? null : user.getFullName(),
                        enrollment == null ? null : enrollment.getStudentName()),
                firstNonBlank(user == null ? null : user.getEmail(),
                        enrollment == null ? null : enrollment.getStudentEmail()),
                classId,
                courseCount,
                counter.questions,
                counter.answered,
                counter.correct,
                counter.answered - counter.correct,
                rate(counter.correct, counter.answered),
                counter.sessions,
                counter.escalations,
                counter.level(),
                counter.lastActivityAt);
    }

    /** Sum of several course counters of one student; the level is the one of the latest session. */
    private static Counter merged(Collection<Counter> counters) {
        Counter total = new Counter();
        for (Counter counter : counters) {
            total.questions += counter.questions;
            total.answered += counter.answered;
            total.correct += counter.correct;
            total.sessions += counter.sessions;
            total.escalations += counter.escalations;
            total.touch(counter.lastActivityAt);
            if (counter.latestSession != null
                    && (total.latestSession == null || isAfter(counter.levelTime(), total.levelTime()))) {
                total.latestSession = counter.latestSession;
            }
        }
        return total;
    }

    private static Comparator<StudentRow> byActivityThenCode() {
        return Comparator.comparingLong(StudentRow::questionCount).reversed()
                .thenComparing(StudentRow::studentCode, Comparator.nullsLast(Comparator.naturalOrder()));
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

    private static String classKey(String courseId, String classId) {
        return nullToEmpty(courseId) + "\u0000" + nullToEmpty(classId);
    }

    private static String role(String value) {
        return nullToEmpty(value).trim().toUpperCase(Locale.ROOT);
    }

    private static String displayName(User user) {
        return firstNonBlank(user.getFullName(), user.getEmail());
    }

    private static String firstNonBlank(String first, String second) {
        return !isBlank(first) ? first : (!isBlank(second) ? second : null);
    }

    private static String trim(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static final class SeniorCounter {
        long reviews;
        long approved;
        long rejected;
        long tasks;
        LocalDateTime last;

        void reviewed(LocalDateTime at) {
            reviews++;
            touch(at);
        }

        void approved(LocalDateTime at) {
            approved++;
            touch(at);
        }

        void rejected(LocalDateTime at) {
            rejected++;
            touch(at);
        }

        void task(LocalDateTime at) {
            tasks++;
            touch(at);
        }

        void touch(LocalDateTime at) {
            if (isAfter(at, last)) last = at;
        }
    }
}
