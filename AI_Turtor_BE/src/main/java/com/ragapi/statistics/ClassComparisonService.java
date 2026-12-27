package com.ragapi.statistics;

import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.ActivityIndex.TotalsBuilder;
import com.ragapi.statistics.ClassComparison.ClassRow;
import com.ragapi.statistics.ClassComparison.CourseClasses;
import com.ragapi.statistics.ClassComparison.UnusedClass;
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
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeMap;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isBlank;

/**
 * "So sánh các lớp": the classes of one course side by side, for the admin statistics page.
 * Read-only. A student belongs to the class of their first enrollment in the course (the same rule
 * as the course drawer); only active, not deleted student accounts are counted.
 */
@Service
@RequiredArgsConstructor
public class ClassComparisonService {

    private static final String STUDENT_ROLE = "STUDENT";
    private static final List<String> LEVEL_ORDER = LearningInsightsService.LEVEL_ORDER;

    private final StatisticsDataReader reader;
    private final CourseRepository courseRepository;
    private final ClassSectionRepository classSectionRepository;
    private final UserRepository userRepository;

    public CourseClasses classes(String courseId, LocalDate from, LocalDate to) {
        reader.prefetch();
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        String safeCourse = isBlank(courseId) ? null : courseId.trim();
        Course course = (safeCourse == null ? null : courseRepository.findByCourseId(safeCourse).orElse(null));
        if (course == null) {
            throw new NoSuchElementException("Không tìm thấy môn học: " + courseId);
        }
        String id = course.getCourseId();
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Set<String> students = activeStudentIds();
        ActivityIndex index = ActivityIndex.load(reader, List.of(id), from, to);

        // Class of each student in this course; "" = in the course without a class.
        Map<String, String> classOf = new LinkedHashMap<>();
        for (CourseEnrollment enrollment : reader.enrollments(List.of(id), null)) {
            if (students.contains(enrollment.getStudentId())) {
                classOf.putIfAbsent(enrollment.getStudentId(), key(enrollment.getClassId()));
            }
        }
        for (String studentId : index.students()) {
            if (students.contains(studentId) && index.coursesOf(studentId).containsKey(id)) {
                classOf.putIfAbsent(studentId, "");
            }
        }
        List<QuizSession> quizzes = new ArrayList<>();
        for (QuizSession quiz : PracticeStatisticsService.practiceQuizzes(reader, students)) {
            if (!id.equals(quiz.getCourseId()) || !PracticeStatisticsService.isSubmitted(quiz)) continue;
            if (!inRange(PracticeStatisticsService.submittedAt(quiz), start, end)) continue;
            quizzes.add(quiz);
            classOf.putIfAbsent(quiz.getStudentId(), "");
        }

        // Every class of the course, also classes without students; then classes only named by an enrollment.
        Map<String, ClassCounter> byClass = new TreeMap<>(Comparator.comparing((String key) -> key.isEmpty())
                .thenComparing(Comparator.naturalOrder()));
        for (ClassSection section : classSectionRepository.findByCourseId(id)) {
            if (!isBlank(section.getClassId())) byClass.computeIfAbsent(key(section.getClassId()), k -> new ClassCounter()).section = section;
        }
        classOf.forEach((studentId, classId) -> {
            ClassCounter counter = byClass.computeIfAbsent(classId, k -> new ClassCounter());
            counter.totals.add(studentId, index.get(studentId, id));
        });

        // Progress: first against latest session of a known level, in the range.
        Map<String, List<TutorSession>> sessions = new HashMap<>();
        for (TutorSession session : reader.sessions(List.of(id), null)) {
            if (!classOf.containsKey(session.getStudentId()) || !id.equals(session.getCourseId())) continue;
            if (!LEVEL_ORDER.contains(ActivityIndex.level(session.getSupportLevel()))) continue;
            if (!inRange(startOf(session), start, end)) continue;
            sessions.computeIfAbsent(session.getStudentId(), k -> new ArrayList<>()).add(session);
        }
        sessions.forEach((studentId, list) -> {
            if (list.size() < 2) return;
            list.sort(Comparator.comparing(ClassComparisonService::startOf, Comparator.nullsFirst(Comparator.naturalOrder())));
            int change = Integer.compare(
                    LEVEL_ORDER.indexOf(ActivityIndex.level(list.get(list.size() - 1).getSupportLevel())),
                    LEVEL_ORDER.indexOf(ActivityIndex.level(list.get(0).getSupportLevel())));
            ClassCounter counter = byClass.get(classOf.get(studentId));
            counter.pairs++;
            if (change > 0) counter.improved++;
            else if (change < 0) counter.declined++;
        });

        for (QuizSession quiz : quizzes) {
            ClassCounter counter = byClass.get(classOf.get(quiz.getStudentId()));
            counter.quizStudents.add(quiz.getStudentId());
            counter.quizAttempts++;
            Double percent = PracticeStatisticsService.percentOf(quiz);
            if (percent != null) {
                counter.quizSum += percent;
                counter.quizScored++;
                if (percent < PracticeStatisticsService.LOW_QUIZ_PERCENT) counter.quizLow++;
            }
        }

        Map<String, String> teacherNames = teacherNames(byClass.values());
        List<ClassRow> rows = new ArrayList<>();
        byClass.forEach((classId, counter) -> {
            ClassSection section = counter.section;
            String teacherId = section == null ? null : section.getTeacherId();
            rows.add(new ClassRow(
                    classId.isEmpty() ? null : classId,
                    section == null ? null : section.getSemesterId(),
                    section == null ? null : section.getStatus(),
                    teacherId,
                    section == null ? null : firstNonBlank(teacherNames.get(teacherId), section.getTeacherName()),
                    counter.totals.build(),
                    counter.pairs,
                    counter.improved,
                    counter.declined,
                    counter.quizStudents.size(),
                    counter.quizAttempts,
                    counter.quizScored == 0 ? null : Math.round(counter.quizSum * 10.0 / counter.quizScored) / 10.0,
                    counter.quizLow));
        });
        return new CourseClasses(new Range(from, to), id, course.getCourseName(), rows);
    }

    /**
     * ACTIVE classes with at least one active student where no student has ever asked the AI tutor in that course
     * (all time), biggest class first. Classes without students are left out: nobody could use the tutor there.
     */
    public List<UnusedClass> unusedClasses() {
        reader.prefetch();
        Set<String> students = activeStudentIds();
        ActivityIndex index = ActivityIndex.load(reader, null, null, null, null);
        Map<String, Set<String>> members = new HashMap<>();
        for (CourseEnrollment enrollment : reader.enrollments(null, null)) {
            if (!students.contains(enrollment.getStudentId()) || isBlank(enrollment.getCourseId())
                    || isBlank(enrollment.getClassId())) continue;
            members.computeIfAbsent(classKey(enrollment.getCourseId(), enrollment.getClassId()), k -> new HashSet<>())
                    .add(enrollment.getStudentId());
        }
        Map<String, ClassCounter> unused = new LinkedHashMap<>();
        for (ClassSection section : classSectionRepository.findAll()) {
            if (isBlank(section.getCourseId()) || isBlank(section.getClassId())) continue;
            if (!"ACTIVE".equalsIgnoreCase(key(section.getStatus()))) continue;
            String classKey = classKey(section.getCourseId(), section.getClassId());
            Set<String> inClass = members.getOrDefault(classKey, Set.of());
            String courseId = section.getCourseId().trim();
            if (inClass.isEmpty() || inClass.stream().anyMatch(id -> index.get(id, courseId).questions > 0)) continue;
            unused.computeIfAbsent(classKey, k -> new ClassCounter()).section = section;
        }
        Map<String, String> teacherNames = teacherNames(unused.values());
        Map<String, String> courseNames = new HashMap<>();
        if (!unused.isEmpty()) {
            courseRepository.findAll().forEach(course -> courseNames.put(course.getCourseId(), course.getCourseName()));
        }
        List<UnusedClass> rows = new ArrayList<>();
        unused.forEach((classKey, counter) -> {
            ClassSection section = counter.section;
            String courseId = section.getCourseId().trim();
            rows.add(new UnusedClass(courseId, courseNames.get(courseId), section.getClassId().trim(),
                    section.getSemesterId(), firstNonBlank(teacherNames.get(section.getTeacherId()), section.getTeacherName()),
                    members.get(classKey).size()));
        });
        rows.sort(Comparator.comparingLong(UnusedClass::studentCount).reversed()
                .thenComparing(UnusedClass::courseId).thenComparing(UnusedClass::classId));
        return rows;
    }

    private static String classKey(String courseId, String classId) {
        return courseId.trim() + "\u0000" + classId.trim();
    }

    private Set<String> activeStudentIds() {
        Set<String> ids = new HashSet<>();
        for (User user : userRepository.findByRoleInAndIsActiveTrue(List.of(STUDENT_ROLE))) {
            if (user.getDeletedAt() == null && user.getId() != null) ids.add(user.getId());
        }
        return ids;
    }

    /** Current name of each class teacher (the name saved on the class may be old). */
    private Map<String, String> teacherNames(Iterable<ClassCounter> counters) {
        Set<String> ids = new HashSet<>();
        counters.forEach(counter -> {
            if (counter.section != null && !isBlank(counter.section.getTeacherId())) ids.add(counter.section.getTeacherId());
        });
        Map<String, String> names = new HashMap<>();
        if (ids.isEmpty()) return names;
        userRepository.findAllById(ids).forEach(user -> {
            String name = firstNonBlank(user.getFullName(), user.getEmail());
            if (name != null) names.put(user.getId(), name);
        });
        return names;
    }

    private static String key(String classId) {
        return isBlank(classId) ? "" : classId.trim();
    }

    private static LocalDateTime startOf(TutorSession session) {
        return session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
    }

    private static String firstNonBlank(String first, String second) {
        return !isBlank(first) ? first : (!isBlank(second) ? second : null);
    }

    private static final class ClassCounter {
        ClassSection section;
        final TotalsBuilder totals = new TotalsBuilder();
        final Set<String> quizStudents = new HashSet<>();
        long pairs;
        long improved;
        long declined;
        long quizAttempts;
        long quizScored;
        long quizLow;
        double quizSum;
    }
}
