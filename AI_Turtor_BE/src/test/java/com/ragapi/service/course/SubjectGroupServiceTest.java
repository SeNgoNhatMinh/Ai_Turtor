package com.ragapi.service.course;

import com.ragapi.dto.SubjectGroupRequest;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.SubjectGroup;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.harness.repository.TutorSessionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.SubjectGroupRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubjectGroupServiceTest {

    private SubjectGroupRepository groupRepository;
    private CourseRepository courseRepository;
    private TutorSessionRepository sessionRepository;
    private CourseEnrollmentRepository enrollmentRepository;
    private SubjectGroupService service;

    @BeforeEach
    void setUp() {
        groupRepository = mock(SubjectGroupRepository.class);
        courseRepository = mock(CourseRepository.class);
        sessionRepository = mock(TutorSessionRepository.class);
        enrollmentRepository = mock(CourseEnrollmentRepository.class);
        service = new SubjectGroupService(groupRepository, courseRepository, sessionRepository, enrollmentRepository);
        when(courseRepository.findByCourseId(anyString())).thenReturn(Optional.empty());
        course("PRF192", "Programming Fundamentals");
        course("PRO192", "Object-Oriented Programming");
        when(groupRepository.save(any(SubjectGroup.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createNormalizesCodeAndKeepsExistingCourses() {
        when(groupRepository.findByCode("LAP_TRINH")).thenReturn(Optional.empty());

        SubjectGroup group = service.create(SubjectGroupRequest.builder()
                .code(" lap trinh ")
                .name(" Lập trình ")
                .courseIds(List.of("prf192", "PRO192", "PRF192"))
                .build(), "teacher-1");

        assertEquals("LAP_TRINH", group.getCode());
        assertEquals("Lập trình", group.getName());
        assertEquals(List.of("PRF192", "PRO192"), group.getCourseIds());
        assertEquals("teacher-1", group.getCreatedBy());
    }

    @Test
    void createRejectsDuplicateCodeUnknownCourseAndEmptyCourseList() {
        when(groupRepository.findByCode("PROG")).thenReturn(Optional.of(SubjectGroup.builder().id("g0").build()));
        assertThrows(IllegalArgumentException.class, () -> service.create(request("PROG", "PRF192"), "t"));

        when(groupRepository.findByCode("NEW")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.create(request("NEW", "XXX999"), "t"));
        assertThrows(IllegalArgumentException.class, () -> service.create(request("NEW"), "t"));
        assertThrows(IllegalArgumentException.class, () -> service.create(request("!", "PRF192"), "t"));
        verify(groupRepository, never()).save(any());
    }

    @Test
    void updateAllowsSameCodeButNotAnotherGroupsCode() {
        SubjectGroup existing = SubjectGroup.builder().id("g1").code("PROG").name("Old")
                .courseIds(List.of("PRF192")).build();
        when(groupRepository.findById("g1")).thenReturn(Optional.of(existing));
        when(groupRepository.findByCode("PROG")).thenReturn(Optional.of(existing));
        when(groupRepository.findByCode("OTHER")).thenReturn(Optional.of(SubjectGroup.builder().id("g2").build()));

        SubjectGroup updated = service.update("g1", request("PROG", "PRF192", "PRO192"), "senior-1");
        assertEquals(List.of("PRF192", "PRO192"), updated.getCourseIds());
        assertEquals("senior-1", updated.getUpdatedBy());

        assertThrows(IllegalArgumentException.class, () -> service.update("g1", request("OTHER", "PRF192"), "s"));
    }

    @Test
    void deleteAndGetFailForMissingGroup() {
        when(groupRepository.findById("missing")).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.get("missing"));
        assertThrows(NoSuchElementException.class, () -> service.delete("missing"));
    }

    @Test
    void statisticsCountSessionsLearnersAndLatestLevelPerStudent() {
        SubjectGroup group = SubjectGroup.builder().id("g1").code("PROG").name("Lập trình")
                .courseIds(List.of("PRF192", "PRO192")).build();
        when(groupRepository.findById("g1")).thenReturn(Optional.of(group));
        when(sessionRepository.findStatisticRowsByCourseIdIn(anyCollection())).thenReturn(List.of(
                // student A: two sessions in PRF192, latest is STANDARD; one in PRO192 even later at CHALLENGE
                session("A", "PRF192", "HIGH_SUPPORT", "COMPLETED", day(1)),
                session("A", "PRF192", "STANDARD", "ACTIVE", day(3)),
                session("A", "PRO192", "CHALLENGE", "ACTIVE", day(5)),
                // student B: one session, HIGH_SUPPORT
                session("B", "PRF192", "HIGH_SUPPORT", "COMPLETED", day(2)),
                // student C: old session without a level
                session("C", "PRO192", null, "ABANDONED", day(4))));
        when(enrollmentRepository.findByCourseIdIn(anyCollection())).thenReturn(List.of(
                enrollment("A", "PRF192"), enrollment("B", "PRF192"), enrollment("D", "PRF192"),
                enrollment("A", "PRO192"), enrollment("C", "PRO192")));

        SubjectGroupService.GroupStatistics stats = service.statistics("g1", null, null);

        assertEquals(5, stats.totalSessions());
        assertEquals(2, stats.completedSessions());
        assertEquals(3, stats.learnerCount());
        assertEquals(4, stats.enrolledCount());
        assertEquals(1L, stats.studentsByLevel().get("HIGH_SUPPORT"));   // B
        assertEquals(0L, stats.studentsByLevel().get("STANDARD"));
        assertEquals(1L, stats.studentsByLevel().get("CHALLENGE"));      // A, latest overall
        assertEquals(1L, stats.studentsByLevel().get("UNKNOWN"));        // C

        SubjectGroupService.CourseStatistics prf = stats.courses().get(0);
        assertEquals("PRF192", prf.courseId());
        assertEquals("Programming Fundamentals", prf.courseName());
        assertEquals(3, prf.totalSessions());
        assertEquals(2, prf.learnerCount());
        assertEquals(3, prf.enrolledCount());
        assertEquals(1L, prf.studentsByLevel().get("STANDARD"));         // A inside PRF192
        assertEquals(1L, prf.studentsByLevel().get("HIGH_SUPPORT"));     // B
    }

    @Test
    void statisticsFilterByDateRangeAndRejectReversedRange() {
        SubjectGroup group = SubjectGroup.builder().id("g1").code("PROG").name("P")
                .courseIds(List.of("PRF192")).build();
        when(groupRepository.findById("g1")).thenReturn(Optional.of(group));
        when(sessionRepository.findStatisticRowsByCourseIdIn(anyCollection())).thenReturn(List.of(
                session("A", "PRF192", "STANDARD", "ACTIVE", day(1)),
                session("B", "PRF192", "CHALLENGE", "ACTIVE", day(10))));
        when(enrollmentRepository.findByCourseIdIn(anyCollection())).thenReturn(List.of());

        SubjectGroupService.GroupStatistics stats =
                service.statistics("g1", LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 10));

        assertEquals(1, stats.totalSessions());
        assertEquals(1L, stats.studentsByLevel().get("CHALLENGE"));
        assertThrows(IllegalArgumentException.class,
                () -> service.statistics("g1", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 5)));
    }

    private void course(String code, String name) {
        Course course = Course.builder().courseId(code).courseName(name).build();
        when(courseRepository.findByCourseId(code)).thenReturn(Optional.of(course));
    }

    private static SubjectGroupRequest request(String code, String... courses) {
        return SubjectGroupRequest.builder().code(code).name("Group " + code).courseIds(List.of(courses)).build();
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static TutorSession session(String student, String course, String level, String status,
                                        LocalDateTime at) {
        return TutorSession.builder().studentId(student).courseId(course).supportLevel(level)
                .status(status).startedAt(at).updatedAt(at).build();
    }

    private static CourseEnrollment enrollment(String student, String course) {
        return CourseEnrollment.builder().studentId(student).courseId(course).build();
    }
}
