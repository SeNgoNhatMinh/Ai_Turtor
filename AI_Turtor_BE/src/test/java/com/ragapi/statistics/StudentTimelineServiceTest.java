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
import com.ragapi.statistics.StudentTimeline.CourseTimeline;
import com.ragapi.statistics.StudentTimeline.EscalationPoint;
import com.ragapi.statistics.StudentTimeline.QuestionDay;
import com.ragapi.statistics.StudentTimeline.QuizPoint;
import com.ragapi.statistics.StudentTimeline.SessionPoint;
import com.ragapi.statistics.StudentTimeline.Timeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Student A in December 2026.
 * PRF192: sessions STANDARD (1st), no level (2nd), HIGH_SUPPORT (3rd); quizzes 40% (2nd) and 70% (4th),
 * one never submitted and one ASSIGNED quiz (both left out); 2 questions on the 2nd, 1 on the 3rd
 * (an AI reply is not a question); a question sent to Teacher A on the 3rd.
 * DBI202: one CHALLENGE session on the 10th (latest activity, so listed first).
 */
class StudentTimelineServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    private StudentTimelineService service;

    @BeforeEach
    void setUp() {
        StatisticsDataReader reader = mock(StatisticsDataReader.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        service = new StudentTimelineService(reader, courseRepository, userRepository);

        when(userRepository.findById(anyString())).thenReturn(Optional.empty());
        when(userRepository.findById("A")).thenReturn(Optional.of(User.builder().id("A").role("STUDENT").build()));
        when(courseRepository.findAll()).thenReturn(List.of(
                Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build(),
                Course.builder().courseId("DBI202").courseName("Database").build()));
        when(reader.sessions(any(), eq("A"))).thenReturn(List.of(
                session("PRF192", "HIGH_SUPPORT", day(3)), session("PRF192", "STANDARD", day(1)),
                session("PRF192", null, day(2)), session("DBI202", "CHALLENGE", day(10))));
        when(reader.quizzesOf("A")).thenReturn(List.of(
                quiz("SELF_PRACTICE", "SUBMITTED", 70.0, day(4)), quiz(null, "SUBMITTED", 40.0, day(2)),
                quiz("SELF_PRACTICE", "GENERATED", null, day(5)), quiz("ASSIGNED", "SUBMITTED", 10.0, day(5))));
        when(reader.conversations(any(), eq("A"))).thenReturn(List.of(
                AiConversation.builder().id("c1").userId("A").courseId("PRF192").build()));
        when(reader.messages(any())).thenReturn(List.of(
                message("STUDENT", day(2)), message("student", day(2).plusHours(2)), message("ASSISTANT", day(2)),
                message("STUDENT", day(3))));
        when(reader.escalations(any(), eq("A"))).thenReturn(List.of(
                QuestionEscalation.builder().userId("A").courseId("PRF192").status("COMPLETED")
                        .assignedMentorName("Teacher A").createdAt(day(3)).build()));
    }

    @Test
    void everyCourseWithItsSessionsQuizzesQuestionsAndEscalations() {
        Timeline timeline = service.timeline("A", FROM, TO);

        assertEquals(List.of("DBI202", "PRF192"), timeline.courses().stream().map(CourseTimeline::courseId).toList());
        CourseTimeline prf = timeline.courses().get(1);
        assertEquals("Programming Fundamentals", prf.courseName());
        assertEquals(List.of(new SessionPoint(day(1), "STANDARD"), new SessionPoint(day(2), "UNKNOWN"),
                new SessionPoint(day(3), "HIGH_SUPPORT")), prf.sessions());
        assertEquals("STANDARD", prf.firstLevel());
        assertEquals("HIGH_SUPPORT", prf.latestLevel());
        assertEquals("DECLINED", prf.trend());
        assertEquals(List.of(new QuizPoint(day(2), 40.0), new QuizPoint(day(4), 70.0)), prf.quizzes());
        assertEquals(55.0, prf.quizAverage());
        assertEquals(List.of(new QuestionDay(LocalDate.of(2026, 12, 2), 2), new QuestionDay(LocalDate.of(2026, 12, 3), 1)),
                prf.questionDays());
        assertEquals(3, prf.questionCount());
        assertEquals(List.of(new EscalationPoint(day(3), "COMPLETED", "Teacher A")), prf.escalations());
        assertEquals(day(4), prf.lastActivityAt());

        CourseTimeline dbi = timeline.courses().get(0);
        assertEquals("CHALLENGE", dbi.latestLevel());
        assertNull(dbi.trend());
        assertNull(dbi.quizAverage());
    }

    @Test
    void onlyTheRangeCounts() {
        Timeline timeline = service.timeline("A", LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 9));

        assertEquals(List.of("PRF192"), timeline.courses().stream().map(CourseTimeline::courseId).toList());
        CourseTimeline prf = timeline.courses().get(0);
        assertEquals(1, prf.sessionCount());
        assertNull(prf.trend());
        assertEquals(List.of(new QuizPoint(day(4), 70.0)), prf.quizzes());
        assertEquals(1, prf.questionCount());
    }

    @Test
    void anUnknownStudentOrAStartAfterTheEndIsRefused() {
        assertThrows(NoSuchElementException.class, () -> service.timeline("nobody", null, null));
        assertThrows(IllegalArgumentException.class, () -> service.timeline("A", TO, FROM));
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static TutorSession session(String courseId, String level, LocalDateTime at) {
        return TutorSession.builder().studentId("A").courseId(courseId).supportLevel(level).startedAt(at).updatedAt(at).build();
    }

    private static QuizSession quiz(String type, String status, Double percent, LocalDateTime at) {
        return QuizSession.builder().studentId("A").courseId("PRF192").quizType(type).status(status).percentage(percent)
                .createdAt(at.minusMinutes(10)).submittedAt("SUBMITTED".equals(status) ? at : null).build();
    }

    private static AiMessage message(String role, LocalDateTime at) {
        return AiMessage.builder().conversationId("c1").role(role).createdAt(at).build();
    }
}
