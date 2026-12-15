package com.ragapi.statistics;

import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.service.staff.StaffProfileService;
import com.ragapi.statistics.StaffWorkSummaryService.WorkSummary;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StaffWorkSummaryServiceTest {

    private final StaffProfileService staff = mock(StaffProfileService.class);
    private final StatisticsDataReader reader = mock(StatisticsDataReader.class);
    private final LearningStatisticsService statistics = mock(LearningStatisticsService.class);
    private final ClassSectionRepository sections = mock(ClassSectionRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final StaffWorkSummaryService service =
            new StaffWorkSummaryService(staff, reader, statistics, sections, courses);

    private static CourseEnrollment enrollment(String student, String classId) {
        return CourseEnrollment.builder().studentId(student).courseId("PRF192").classId(classId).build();
    }

    @Test
    void teacherSeesOwnClassesWithStudentsCountedOnce() {
        when(staff.requireStaff("t1")).thenReturn(User.builder().id("t1").role("TEACHER").build());
        when(sections.findByTeacherId("t1")).thenReturn(List.of(
                ClassSection.builder().courseId("PRF192").classId("SE01").status("ACTIVE").build(),
                ClassSection.builder().courseId("PRF192").classId("SE03").build()));
        when(courses.findAll()).thenReturn(List.of(Course.builder().courseId("PRF192").courseName("C").build()));
        when(reader.enrollments(any(), isNull())).thenReturn(List.of(
                enrollment("A", "SE01"), enrollment("A", "SE01"), enrollment("B", "SE01"), enrollment("C", "SE02")));
        when(reader.escalationStatusesOf("t1")).thenReturn(Arrays.asList("COMPLETED", "CANCELLED", "ASSIGNED", null));

        WorkSummary summary = service.summary("t1");

        assertNull(summary.senior());
        assertEquals(List.of(2L, 0L),
                summary.teacher().classes().stream().map(StaffWorkSummaryService.TeachingClass::studentCount).toList());
        assertEquals("C", summary.teacher().classes().get(0).courseName());
        assertEquals(1, summary.teacher().questionsAnswered());
        assertEquals(2, summary.teacher().questionsOpen());
    }

    @Test
    void seniorSeesOnlyOwnReviewWork() {
        when(staff.requireStaff("s1")).thenReturn(User.builder().id("s1").role("SENIOR_MENTOR").build());
        when(statistics.seniors(null, null)).thenReturn(List.of(
                new StatisticsModels.SeniorRow("s2", "Other", "o@x.vn", 9, 9, 9, 9, null),
                new StatisticsModels.SeniorRow("s1", "Me", "m@x.vn", 5, 2, 1, 3, null)));

        WorkSummary summary = service.summary("s1");

        assertNull(summary.teacher());
        assertEquals(new StaffWorkSummaryService.SeniorWork(5, 2, 1, 3), summary.senior());
    }
}
