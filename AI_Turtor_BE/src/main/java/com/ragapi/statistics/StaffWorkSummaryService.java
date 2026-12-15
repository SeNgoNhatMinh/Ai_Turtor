package com.ragapi.statistics;

import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.service.staff.StaffProfileService;
import com.ragapi.statistics.StatisticsModels.SeniorRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The work of one teacher or senior, shown read-only on their profile page.
 * Counted the same way as the Admin statistics page, over all time.
 */
@Service
@RequiredArgsConstructor
public class StaffWorkSummaryService {

    private final StaffProfileService staffProfileService;
    private final StatisticsDataReader reader;
    private final LearningStatisticsService statisticsService;
    private final ClassSectionRepository classSectionRepository;
    private final CourseRepository courseRepository;

    public record TeachingClass(String courseId, String courseName, String classId, String className,
                                String status, long studentCount) {
    }

    public record TeacherWork(List<TeachingClass> classes, long questionsAnswered, long questionsOpen) {
    }

    public record SeniorWork(long answerReviewsDecided, long knowledgeApproved, long knowledgeRejected,
                             long expertTasksCreated) {
    }

    /** teacher is null for a senior, senior is null for a teacher. */
    public record WorkSummary(TeacherWork teacher, SeniorWork senior) {
    }

    public WorkSummary summary(String userId) {
        User user = staffProfileService.requireStaff(userId);
        return StaffProfileService.isSenior(user)
                ? new WorkSummary(null, seniorWork(userId))
                : new WorkSummary(teacherWork(userId), null);
    }

    private SeniorWork seniorWork(String userId) {
        return statisticsService.seniors(null, null).stream()
                .filter(row -> userId.equals(row.seniorId()))
                .findFirst()
                .map(StaffWorkSummaryService::toSeniorWork)
                .orElseGet(() -> new SeniorWork(0, 0, 0, 0));
    }

    private static SeniorWork toSeniorWork(SeniorRow row) {
        return new SeniorWork(row.answerReviewsDecided(), row.knowledgeApproved(), row.knowledgeRejected(),
                row.expertTasksCreated());
    }

    private TeacherWork teacherWork(String userId) {
        List<ClassSection> sections = classSectionRepository.findByTeacherId(userId);
        Set<String> courseIds = sections.stream().map(ClassSection::getCourseId)
                .filter(id -> id != null && !id.isBlank()).collect(Collectors.toSet());

        Map<List<String>, Set<String>> studentsByClass = new HashMap<>();
        Map<String, String> courseNames = new HashMap<>();
        if (!courseIds.isEmpty()) {
            for (CourseEnrollment enrollment : reader.enrollments(courseIds, null)) {
                if (enrollment.getStudentId() != null && !enrollment.getStudentId().isBlank()) {
                    studentsByClass.computeIfAbsent(key(enrollment.getCourseId(), enrollment.getClassId()),
                            ignored -> new HashSet<>()).add(enrollment.getStudentId());
                }
            }
            for (Course course : courseRepository.findAll()) {
                if (courseIds.contains(course.getCourseId())) courseNames.put(course.getCourseId(), course.getCourseName());
            }
        }
        List<TeachingClass> classes = sections.stream()
                .map(section -> new TeachingClass(
                        section.getCourseId(),
                        courseNames.getOrDefault(section.getCourseId(), section.getCourseName()),
                        section.getClassId(),
                        section.getClassName(),
                        section.getStatus(),
                        studentsByClass.getOrDefault(key(section.getCourseId(), section.getClassId()), Set.of()).size()))
                .sorted(Comparator.comparing(TeachingClass::courseId, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(TeachingClass::classId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        long answered = 0;
        long open = 0;
        for (String status : reader.escalationStatusesOf(userId)) {
            String value = status == null ? "" : status.toUpperCase(Locale.ROOT);
            if (LearningStatisticsService.ESCALATION_RESOLVED.contains(value)) answered++;
            else if (!"CANCELLED".equals(value)) open++;
        }
        return new TeacherWork(classes, answered, open);
    }

    private static List<String> key(String courseId, String classId) {
        return List.of(String.valueOf(courseId), String.valueOf(classId));
    }
}
