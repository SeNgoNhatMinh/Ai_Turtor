package com.ragapi.statistics;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.ClassComparison.ClassRow;
import com.ragapi.statistics.ClassComparison.CourseClasses;
import com.ragapi.statistics.ClassComparison.UnusedClass;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Course PRF192 in December 2026. Classes SE01 (teacher t1), SE02 (teacher t2 without an account), SE03 (empty).
 * SE01: A (STANDARD then HIGH_SUPPORT: worse; quiz 40%), B (HIGH_SUPPORT then STANDARD: better; quiz 80%),
 *       "gone" (deleted account, not counted). SE02: C (one session; quiz 60%).
 * F is enrolled in class SE09, which has no class record. D has no enrollment but a 30% quiz.
 */
class ClassComparisonServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    private ClassComparisonService service;
    private StatisticsDataReader reader;
    private ClassSectionRepository classSectionRepository;

    @BeforeEach
    void setUp() {
        reader = mock(StatisticsDataReader.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        classSectionRepository = mock(ClassSectionRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        service = new ClassComparisonService(reader, courseRepository, classSectionRepository, userRepository);

        when(courseRepository.findByCourseId(anyString())).thenReturn(Optional.empty());
        when(courseRepository.findByCourseId("PRF192")).thenReturn(Optional.of(
                Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build()));
        when(classSectionRepository.findByCourseId("PRF192")).thenReturn(List.of(
                section("SE02", "t2", "Cô Hai"), section("SE01", "t1", "Tên cũ"), section("SE03", null, null)));
        when(userRepository.findByRoleInAndIsActiveTrue(anyCollection())).thenReturn(List.of(
                student("A"), student("B"), student("C"), student("D"), student("F"),
                User.builder().id("gone").role("STUDENT").isActive(true).deletedAt(day(1)).build()));
        when(userRepository.findAllById(any())).thenReturn(List.of(
                User.builder().id("t1").role("TEACHER").fullName("Thầy Một").build()));
        when(reader.enrollments(any(), any())).thenReturn(List.of(
                enrollment("A", "SE01"), enrollment("B", "SE01"), enrollment("gone", "SE01"),
                enrollment("C", "SE02"), enrollment("F", "SE09")));
        when(reader.sessions(any(), any())).thenReturn(List.of(
                session("A", "STANDARD", day(1)), session("A", "HIGH_SUPPORT", day(3)),
                session("B", "HIGH_SUPPORT", day(1)), session("B", "STANDARD", day(2)),
                session("C", "STANDARD", day(2)), session("gone", "STANDARD", day(2))));
        when(reader.quizzes()).thenReturn(List.of(
                quiz("A", 40.0, day(2)), quiz("B", 80.0, day(2)), quiz("C", 60.0, day(3)), quiz("D", 30.0, day(4)),
                quiz("gone", 10.0, day(2)),
                QuizSession.builder().studentId("A").courseId("PRF192").quizType("SELF_PRACTICE")
                        .status("GENERATED").createdAt(day(2)).build()));
    }

    @Test
    void activeClassesWhereNobodyAskedTheTutorAreListed() {
        ClassSection closed = section("SE04", null, null);
        closed.setStatus("CLOSED");
        when(classSectionRepository.findAll()).thenReturn(List.of(
                section("SE01", "t1", "Tên cũ"), section("SE02", "t2", "Cô Hai"), section("SE03", null, null), closed));
        when(reader.enrollments(any(), any())).thenReturn(List.of(
                enrollment("A", "SE01"), enrollment("B", "SE01"), enrollment("gone", "SE01"),
                enrollment("C", "SE02"), enrollment("D", "SE04")));
        // C asked in PRF192. A asked too, but in another course, so SE01 of PRF192 is still unused.
        when(reader.conversations(any(), any())).thenReturn(List.of(
                AiConversation.builder().id("c1").userId("C").courseId("PRF192").build(),
                AiConversation.builder().id("c2").userId("A").courseId("DBI202").build()));
        when(reader.messages(anyCollection())).thenReturn(List.of(
                AiMessage.builder().conversationId("c1").role("STUDENT").createdAt(day(2)).build(),
                AiMessage.builder().conversationId("c2").role("STUDENT").createdAt(day(2)).build()));

        // SE03 has no students and SE04 is closed.
        assertEquals(List.of(new UnusedClass("PRF192", null, "SE01", "FA26", "Thầy Một", 2)), service.unusedClasses());
    }

    @Test
    void everyClassOfTheCourseSideBySide() {
        CourseClasses result = service.classes("PRF192", FROM, TO);

        assertEquals("Programming Fundamentals", result.courseName());
        assertEquals(Arrays.asList("SE01", "SE02", "SE03", "SE09", null),
                result.classes().stream().map(ClassRow::classId).toList());

        ClassRow se01 = result.classes().get(0);
        assertEquals("FA26", se01.semesterId());
        assertEquals("ACTIVE", se01.status());
        assertEquals("Thầy Một", se01.teacherName());
        assertEquals(2, se01.totals().studentCount());
        assertEquals(4, se01.totals().sessionCount());
        assertEquals(1L, se01.totals().studentsByLevel().get("HIGH_SUPPORT"));
        assertEquals(1L, se01.totals().studentsByLevel().get("STANDARD"));
        assertEquals(2, se01.progressPairs());
        assertEquals(1, se01.improved());
        assertEquals(1, se01.declined());
        assertEquals(2, se01.quizStudentCount());
        assertEquals(2, se01.quizAttemptCount());
        assertEquals(60.0, se01.quizAverage());
        assertEquals(1, se01.quizLowCount());

        ClassRow se02 = result.classes().get(1);
        assertEquals("Cô Hai", se02.teacherName());
        assertEquals(1, se02.totals().studentCount());
        assertEquals(0, se02.progressPairs());
        assertEquals(60.0, se02.quizAverage());

        ClassRow se03 = result.classes().get(2);
        assertEquals(0, se03.totals().studentCount());
        assertNull(se03.quizAverage());
        assertNull(se03.teacherName());

        ClassRow se09 = result.classes().get(3);
        assertNull(se09.semesterId());
        assertEquals(1, se09.totals().studentCount());

        ClassRow noClass = result.classes().get(4);
        assertEquals(1, noClass.totals().studentCount());
        assertEquals(30.0, noClass.quizAverage());
        assertEquals(1, noClass.quizLowCount());
    }

    @Test
    void onlySessionsAndQuizzesOfTheRangeCount() {
        CourseClasses result = service.classes("PRF192", LocalDate.of(2026, 12, 3), TO);

        ClassRow se01 = result.classes().get(0);
        assertEquals(2, se01.totals().studentCount());
        assertEquals(1, se01.totals().sessionCount());
        assertEquals(0, se01.progressPairs());
        assertEquals(0, se01.quizAttemptCount());
        assertEquals(1, result.classes().get(1).quizAttemptCount());
    }

    @Test
    void anUnknownCourseOrAStartAfterTheEndIsRefused() {
        assertThrows(NoSuchElementException.class, () -> service.classes("XXX101", null, null));
        assertThrows(IllegalArgumentException.class, () -> service.classes("PRF192", TO, FROM));
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static ClassSection section(String classId, String teacherId, String teacherName) {
        return ClassSection.builder().courseId("PRF192").classId(classId).semesterId("FA26").status("ACTIVE")
                .teacherId(teacherId).teacherName(teacherName).build();
    }

    private static User student(String id) {
        return User.builder().id(id).role("STUDENT").fullName("Student " + id).isActive(true).build();
    }

    private static CourseEnrollment enrollment(String student, String classId) {
        return CourseEnrollment.builder().studentId(student).courseId("PRF192").classId(classId).build();
    }

    private static TutorSession session(String student, String level, LocalDateTime at) {
        return TutorSession.builder().studentId(student).courseId("PRF192").supportLevel(level)
                .startedAt(at).updatedAt(at).build();
    }

    private static QuizSession quiz(String student, double percent, LocalDateTime at) {
        return QuizSession.builder().studentId(student).courseId("PRF192").quizType("SELF_PRACTICE")
                .status("SUBMITTED").percentage(percent).createdAt(at.minusMinutes(10)).submittedAt(at).build();
    }
}
