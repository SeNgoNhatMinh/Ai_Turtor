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
import com.ragapi.statistics.LearningInsights.CourseInsight;
import com.ragapi.statistics.LearningInsights.DailyPoint;
import com.ragapi.statistics.LearningInsights.Distribution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Students A, B, C, D (active), "ghost" (no account) and teacher-1 in PRF192:
 * A asks on day 1 and twice on day 2, sessions HIGH_SUPPORT then STANDARD (improved), escalation OFFERED;
 * B asks on day 3, sessions STANDARD then HIGH_SUPPORT (declined), escalation COMPLETED;
 * C has one CHALLENGE session and no question; D is enrolled only; the teacher's question is ignored.
 * AI requests: SUCCESS 2 s (PRF192, day 1), SKIPPED 4 s (no course, day 2), TIMED_OUT (PRF192, day 2),
 * FAILED (no course, day 3).
 */
class LearningInsightsServiceTest {

    private StatisticsDataReader reader;
    private AiRequestStats aiRequestStats;
    private LearningInsightsService service;

    @BeforeEach
    void setUp() {
        reader = mock(StatisticsDataReader.class);
        aiRequestStats = mock(AiRequestStats.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        service = new LearningInsightsService(reader, courseRepository, userRepository, aiRequestStats);

        when(courseRepository.findAll()).thenReturn(List.of(
                Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build(),
                Course.builder().courseId("DBI202").courseName("Database").build()));
        List<User> users = List.of(student("A"), student("B"), student("C"), student("D"));
        when(userRepository.findByRoleInAndIsActiveTrue(anyCollection())).thenReturn(users);

        when(reader.enrollments(any(), any())).thenReturn(List.of(
                enrollment("A"), enrollment("B"), enrollment("C"), enrollment("D"), enrollment("ghost")));
        when(reader.conversations(any(), any())).thenReturn(List.of(
                conversation("conv-a", "A"), conversation("conv-b", "B"), conversation("conv-t", "teacher-1")));
        List<AiMessage> messages = List.of(
                message("conv-a", "STUDENT", day(1)), message("conv-a", "ASSISTANT", day(1)),
                message("conv-a", "STUDENT", day(2)), message("conv-a", "STUDENT", day(2)),
                message("conv-b", "STUDENT", day(3)), message("conv-t", "STUDENT", day(3)));
        when(reader.messages(anyCollection())).thenAnswer(call -> {
            Collection<String> ids = call.getArgument(0);
            return messages.stream().filter(message -> ids.contains(message.getConversationId())).toList();
        });
        when(reader.sessions(any(), any())).thenReturn(List.of(
                session("A", "HIGH_SUPPORT", day(1)), session("A", "STANDARD", day(2)),
                session("B", "STANDARD", day(3)), session("B", "HIGH_SUPPORT", day(4)),
                session("C", "CHALLENGE", day(4))));
        when(reader.escalations(any(), any())).thenReturn(List.of(
                escalation("A", "OFFERED", day(2)), escalation("B", "COMPLETED", day(3))));
        when(reader.answerRatings()).thenReturn(List.of(
                rating("A", "STUDENT", 5, true, true),
                rating("B", null, 2, false, null),
                rating("A", "STUDENT", null, null, null),
                rating("teacher-1", "TEACHER", 1, false, false)));
        when(aiRequestStats.requests(any(), any())).thenAnswer(call -> {
            LocalDateTime start = call.getArgument(0);
            LocalDateTime end = call.getArgument(1);
            return List.of(
                    new AiRequestStats.Request("t1", "PRF192", "SUCCESS", day(1), 2.0),
                    new AiRequestStats.Request("t2", null, "SKIPPED", day(2), 4.0),
                    new AiRequestStats.Request("t3", "PRF192", "TIMED_OUT", day(2), 60.0),
                    new AiRequestStats.Request("t4", null, "FAILED", day(3), 1.0)).stream()
                    .filter(request -> ActivityIndex.inRange(request.startedAt(), start, end))
                    .toList();
        });
    }

    @Test
    void summarisesUseQualityRatingsAndProgress() {
        LearningInsights insights = service.insights(null, null);

        var population = insights.population();
        assertEquals(4, population.studentCount());
        assertEquals(4, population.enrolledCount());
        assertEquals(2, population.activeStudentCount());
        assertEquals(1, population.returningStudentCount());
        assertEquals(4, population.questionCount());
        assertEquals(5, population.sessionCount());

        Distribution questions = insights.engagement().questionsPerStudent();
        assertEquals(2, questions.n());
        assertEquals(2.0, questions.mean());
        assertEquals(1.41, questions.sd());
        assertEquals(2.0, questions.median());
        assertEquals(List.of(1.0, 2.0), List.of(
                insights.engagement().activeDaysPerStudent().min(), insights.engagement().activeDaysPerStudent().max()));

        var ai = insights.ai();
        assertEquals(4, ai.requestCount());
        assertEquals(2, ai.answeredCount());
        assertEquals(Map.of("SUCCESS", 1L, "PARTIAL", 0L, "SKIPPED", 1L, "INCOMPLETE", 0L, "TIMED_OUT", 1L, "FAILED", 1L),
                ai.byStatus());
        assertEquals(3.0, ai.responseSeconds().median());

        var escalations = insights.escalations();
        assertEquals(List.of(2L, 1L, 0L, 1L, 0L), List.of(escalations.total(), escalations.waiting(),
                escalations.inChat(), escalations.resolved(), escalations.cancelled()));

        var ratings = insights.ratings();
        assertEquals(3, ratings.reviewCount());
        assertEquals(2, ratings.stars().n());
        assertEquals(3.5, ratings.stars().mean());
        assertEquals(Map.of(1, 0L, 2, 1L, 3, 0L, 4, 0L, 5, 1L), ratings.byStars());
        assertEquals(List.of(1L, 2L, 1L, 1L), List.of(ratings.helpfulYes(), ratings.helpfulAnswered(),
                ratings.accurateYes(), ratings.accurateAnswered()));

        var progress = insights.progress();
        assertEquals(List.of(2L, 1L, 0L, 1L), List.of(progress.pairCount(), progress.improved(), progress.same(),
                progress.declined()));
        assertEquals(1L, progress.transitions().get("HIGH_SUPPORT").get("STANDARD"));
        assertEquals(1L, progress.transitions().get("STANDARD").get("HIGH_SUPPORT"));
        assertEquals(Map.of("HIGH_SUPPORT", 1L, "STANDARD", 1L, "CHALLENGE", 1L, "UNKNOWN", 0L), progress.currentLevels());

        Map<LocalDate, DailyPoint> daily = insights.daily().stream()
                .collect(Collectors.toMap(DailyPoint::date, Function.identity()));
        assertEquals(new DailyPoint(day(2).toLocalDate(), 2, 1, 1, 2, 1, 1), daily.get(day(2).toLocalDate()));
        assertEquals(new DailyPoint(day(3).toLocalDate(), 1, 1, 1, 1, 0, 1), daily.get(day(3).toLocalDate()));
        assertEquals(new DailyPoint(day(4).toLocalDate(), 0, 0, 2, 0, 0, 0), daily.get(day(4).toLocalDate()));

        // 2026-12-01 is a Tuesday: days 1-4 fall in the week of Monday 2026-11-30; A and B each count once.
        assertEquals(List.of(new DailyPoint(LocalDate.of(2026, 11, 30), 4, 2, 5, 4, 2, 2)), insights.weekly());

        Map<String, CourseInsight> courses = insights.courses().stream()
                .collect(Collectors.toMap(CourseInsight::courseId, Function.identity()));
        assertEquals(new CourseInsight("PRF192", "Programming Fundamentals", 4, 2, 4, 5, 2, 2, 1, 2, 1, 1),
                courses.get("PRF192"));
        assertEquals(new CourseInsight("DBI202", "Database", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), courses.get("DBI202"));
    }

    @Test
    void dateRangeLimitsEveryCount() {
        LearningInsights insights = service.insights(day(2).toLocalDate(), day(3).toLocalDate());

        assertEquals(3, insights.population().questionCount());
        assertEquals(2, insights.population().activeStudentCount());
        assertEquals(0, insights.population().returningStudentCount());
        assertEquals(3, insights.ai().requestCount());
        assertEquals(0, insights.progress().pairCount());
        assertEquals(0, insights.ratings().reviewCount());
        assertEquals(2, insights.escalations().total());
    }

    @Test
    void rejectsReversedRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.insights(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 1)));
    }

    @Test
    void distributionUsesSampleSdAndInterpolatedQuartiles() {
        Distribution distribution = Distribution.of(List.of(1, 2, 3, 4));
        assertEquals(2.5, distribution.mean());
        assertEquals(1.29, distribution.sd());
        assertEquals(1.75, distribution.q1());
        assertEquals(2.5, distribution.median());
        assertEquals(3.25, distribution.q3());
        assertEquals(3.7, distribution.p90());

        Distribution one = Distribution.of(List.of(7));
        assertEquals(7.0, one.median());
        assertNull(one.sd());
        assertEquals(0, Distribution.of(List.of()).n());
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static User student(String id) {
        return User.builder().id(id).role("STUDENT").fullName(id).isActive(true).build();
    }

    private static CourseEnrollment enrollment(String student) {
        return CourseEnrollment.builder().studentId(student).courseId("PRF192").classId("SE01").build();
    }

    private static AiConversation conversation(String id, String user) {
        return AiConversation.builder().id(id).userId(user).courseId("PRF192").build();
    }

    private static AiMessage message(String conversationId, String role, LocalDateTime at) {
        return AiMessage.builder().conversationId(conversationId).role(role).createdAt(at).build();
    }

    private static TutorSession session(String student, String level, LocalDateTime at) {
        return TutorSession.builder().studentId(student).courseId("PRF192").supportLevel(level)
                .startedAt(at).updatedAt(at).build();
    }

    private static QuestionEscalation escalation(String student, String status, LocalDateTime at) {
        return QuestionEscalation.builder().userId(student).courseId("PRF192").status(status).createdAt(at).build();
    }

    private static AiAnswerReview rating(String student, String role, Integer stars, Boolean helpful, Boolean accurate) {
        return AiAnswerReview.builder().studentId(student).courseId("PRF192").reviewerRole(role).rating(stars)
                .helpful(helpful).accurate(accurate).createdAt(day(1)).build();
    }
}
