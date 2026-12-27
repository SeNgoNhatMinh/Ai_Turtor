package com.ragapi.statistics;

import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.PracticeStatistics.AttentionList;
import com.ragapi.statistics.PracticeStatistics.AttentionStudent;
import com.ragapi.statistics.PracticeStatistics.QuizCourse;
import com.ragapi.statistics.PracticeStatistics.QuizStatistics;
import com.ragapi.statistics.PracticeStatistics.Reason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Active students A, B, C, D, E; "ghost" has no account. In December 2026:
 * A: PRF192 quizzes 40% and 30% (low), one quiz never submitted, an ASSIGNED quiz (ignored);
 *    sessions STANDARD then HIGH_SUPPORT (got worse).
 * B: PRF192 quiz 90%, DBI202 old quiz without type or percentage (3/5); one HIGH_SUPPORT session.
 * C: PRF192 quiz 45% (only one, so not "low"); sessions HIGH_SUPPORT then STANDARD (got better).
 * D: one quiz on 1 November only (inactive on 15 December). E: enrolled, never active.
 */
class PracticeStatisticsServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 9, 0);

    private StatisticsDataReader reader;
    private PracticeStatisticsService service;

    @BeforeEach
    void setUp() {
        reader = mock(StatisticsDataReader.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        service = new PracticeStatisticsService(reader, courseRepository, userRepository);

        when(courseRepository.findAll()).thenReturn(List.of(
                Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build(),
                Course.builder().courseId("DBI202").courseName("Database").build()));
        when(userRepository.findByRoleInAndIsActiveTrue(anyCollection())).thenReturn(List.of(
                student("A"), student("B"), student("C"), student("D"), student("E"),
                User.builder().id("gone").role("STUDENT").isActive(true).deletedAt(NOW).build()));
        when(reader.enrollments(any(), any())).thenReturn(List.of(
                enrollment("A"), enrollment("B"), enrollment("C"), enrollment("D"), enrollment("E"),
                enrollment("ghost")));
        when(reader.quizzes()).thenReturn(List.of(
                submitted("A", "PRF192", 40.0, day(1)),
                submitted("A", "PRF192", 30.0, day(2)),
                QuizSession.builder().studentId("A").courseId("PRF192").quizType("SELF_PRACTICE")
                        .status("GENERATED").createdAt(day(3)).build(),
                QuizSession.builder().studentId("A").courseId("PRF192").quizType("ASSIGNED")
                        .status("SUBMITTED").percentage(0.0).submittedAt(day(3)).build(),
                submitted("B", "PRF192", 90.0, day(2)),
                QuizSession.builder().studentId("B").courseId("DBI202").status("SUBMITTED")
                        .score(3).maxScore(5).submittedAt(day(5)).build(),
                submitted("C", "PRF192", 45.0, day(4)),
                submitted("D", "PRF192", 70.0, LocalDateTime.of(2026, 11, 1, 9, 0)),
                submitted("ghost", "PRF192", 10.0, day(2)),
                submitted("gone", "PRF192", 10.0, day(2))));
        when(reader.sessions(any(), any())).thenReturn(List.of(
                session("A", "STANDARD", day(1)), session("A", "HIGH_SUPPORT", day(3)),
                session("B", "HIGH_SUPPORT", day(2)),
                session("C", "HIGH_SUPPORT", day(1)), session("C", "STANDARD", day(4))));
    }

    @Test
    void quizzesCountSubmittedPracticeOfActiveStudentsInTheRange() {
        QuizStatistics stats = service.quizzes(FROM, TO);

        assertEquals(5, stats.attemptCount());
        assertEquals(1, stats.unfinishedCount());
        assertEquals(3, stats.studentCount());
        assertEquals(5, stats.scopeStudentCount());
        assertEquals(5, stats.scores().n());
        assertEquals(53.0, stats.scores().mean());
        assertEquals(Map.of("LOW", 3L, "MEDIUM", 1L, "HIGH", 1L), stats.scoreBands());

        assertEquals(1, stats.weekly().size());
        assertEquals(LocalDate.of(2026, 11, 30), stats.weekly().get(0).date());
        assertEquals(5, stats.weekly().get(0).attemptCount());
        assertEquals(53.0, stats.weekly().get(0).averagePercent());

        assertEquals(List.of("PRF192", "DBI202"), stats.courses().stream().map(QuizCourse::courseId).toList());
        QuizCourse prf = stats.courses().get(0);
        assertEquals("Programming Fundamentals", prf.courseName());
        assertEquals(3, prf.studentCount());
        assertEquals(4, prf.attemptCount());
        assertEquals(1, prf.unfinishedCount());
        assertEquals(51.3, prf.averagePercent());
        assertEquals(3, prf.lowCount());
        QuizCourse dbi = stats.courses().get(1);
        assertEquals(60.0, dbi.averagePercent());
        assertEquals(0, dbi.lowCount());
    }

    @Test
    void withoutARangeEveryQuizCounts() {
        QuizStatistics stats = service.quizzes(null, null);

        assertEquals(6, stats.attemptCount());
        assertEquals(4, stats.studentCount());
        assertEquals(2, stats.weekly().size());
    }

    @Test
    void attentionListsEachStudentOnceWithEveryReason() {
        AttentionList list = service.attention(FROM, TO, NOW);

        assertEquals(List.of("A", "B", "D", "E"), list.students().stream().map(AttentionStudent::studentId).toList());
        assertEquals(Map.of("HIGH_SUPPORT", 1L, "DECLINED", 1L, "LOW_QUIZ", 1L, "INACTIVE", 1L, "NEVER_USED", 1L), list.counts());
        assertEquals(14, list.inactiveDays());
        assertEquals(50.0, list.lowQuizPercent());
        assertEquals(2, list.minQuizCount());

        AttentionStudent a = list.students().get(0);
        assertEquals("SV-A", a.studentCode());
        assertEquals(List.of("PRF192/SE01"), a.classes());
        assertEquals(day(3), a.lastActivityAt());
        assertEquals(List.of(
                new Reason("DECLINED", "PRF192", "STANDARD", "HIGH_SUPPORT", null, null, null),
                new Reason("LOW_QUIZ", "PRF192", null, null, 35.0, 2L, null)), a.reasons());

        assertEquals(List.of(new Reason("HIGH_SUPPORT", "PRF192", null, "HIGH_SUPPORT", null, null, null)),
                list.students().get(1).reasons());

        AttentionStudent d = list.students().get(2);
        assertEquals(List.of(new Reason("INACTIVE", null, null, null, null, null, 44L)), d.reasons());
        assertEquals(LocalDateTime.of(2026, 11, 1, 9, 0), d.lastActivityAt());
    }

    @Test
    void aStudentWhoGotBetterOrPractisedOnceIsNotListed() {
        AttentionList list = service.attention(FROM, TO, NOW);

        assertTrue(list.students().stream().noneMatch(row -> row.studentId().equals("C")));
        assertTrue(list.students().stream().noneMatch(row -> row.studentId().equals("ghost")
                || row.studentId().equals("gone")));
    }

    @Test
    void anEnrolledStudentWithoutAnyActivityIsListedLastAsNeverUsed() {
        when(reader.enrollments(any(), any())).thenReturn(List.of(
                enrollment("E"), CourseEnrollment.builder().studentId("E").courseId("DBI202").build()));
        when(reader.quizzes()).thenReturn(List.of(submitted("D", "PRF192", 70.0, LocalDateTime.of(2026, 11, 1, 9, 0))));
        when(reader.sessions(any(), any())).thenReturn(List.of());

        AttentionList list = service.attention(FROM, TO, NOW);

        // A, B and C have neither activity nor an enrollment: nothing to say about them.
        assertEquals(List.of("D", "E"), list.students().stream().map(AttentionStudent::studentId).toList());
        AttentionStudent e = list.students().get(1);
        assertEquals(List.of(new Reason("NEVER_USED", null, null, null, null, null, null)), e.reasons());
        assertEquals(List.of("DBI202", "PRF192/SE01"), e.classes());
        assertNull(e.lastActivityAt());
    }

    @Test
    void onlySessionsAndQuizzesOfTheRangeDecideTheReasons() {
        AttentionList list = service.attention(LocalDate.of(2026, 12, 3), TO, NOW);

        // A: only the HIGH_SUPPORT session and no submitted quiz left in the range.
        AttentionStudent a = list.students().stream().filter(row -> row.studentId().equals("A")).findFirst().orElseThrow();
        assertEquals(List.of(new Reason("HIGH_SUPPORT", "PRF192", null, "HIGH_SUPPORT", null, null, null)), a.reasons());
        assertNull(list.students().stream().filter(row -> row.studentId().equals("B")).findFirst().orElse(null));
    }

    @Test
    void aStartAfterTheEndIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.quizzes(TO, FROM));
        assertThrows(IllegalArgumentException.class, () -> service.attention(TO, FROM));
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static User student(String id) {
        return User.builder().id(id).role("STUDENT").fullName("Student " + id).studentCode("SV-" + id).isActive(true).build();
    }

    private static CourseEnrollment enrollment(String student) {
        return CourseEnrollment.builder().studentId(student).courseId("PRF192").classId("SE01").build();
    }

    private static QuizSession submitted(String student, String courseId, double percent, LocalDateTime at) {
        return QuizSession.builder().studentId(student).courseId(courseId).quizType("SELF_PRACTICE")
                .status("SUBMITTED").percentage(percent).createdAt(at.minusMinutes(10)).submittedAt(at).build();
    }

    private static TutorSession session(String student, String level, LocalDateTime at) {
        return TutorSession.builder().studentId(student).courseId("PRF192").supportLevel(level)
                .startedAt(at).updatedAt(at).build();
    }
}
