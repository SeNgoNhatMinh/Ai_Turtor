package com.ragapi.statistics;

import com.ragapi.dto.UnderstandingCheckAttempt;
import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.AiAnswerReview;
import com.ragapi.harness.entity.ExpertTask;
import com.ragapi.harness.entity.KnowledgeCandidate;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.StatisticsModels.CourseDetail;
import com.ragapi.statistics.StatisticsModels.CourseProgress;
import com.ragapi.statistics.StatisticsModels.CourseRow;
import com.ragapi.statistics.StatisticsModels.StudentDetail;
import com.ragapi.statistics.StatisticsModels.StudentRow;
import com.ragapi.statistics.StatisticsModels.TeacherRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Data used by every test (course PRF192 unless noted):
 * A (SE01): 2 questions, answers correct + wrong + correct (+1 item unanswered), sessions HIGH_SUPPORT then STANDARD
 * B (SE01): 1 question, 1 legacy answer wrong, session HIGH_SUPPORT, 1 escalation to teacher-1 (COMPLETED)
 * C (SE02): 1 question, 1 answer correct, session CHALLENGE
 * D (SE01): enrolled, no activity
 * A also asks 1 question in DBI202 on day 6.
 */
class LearningStatisticsServiceTest {

    private StatisticsDataReader reader;
    private ClassSectionRepository classSectionRepository;
    private UserRepository userRepository;
    private LearningStatisticsService service;
    private AiRequestStats aiRequestStats;

    private final List<AiConversation> conversations = List.of(
            conversation("conv-a", "A", "PRF192"), conversation("conv-b", "B", "PRF192"),
            conversation("conv-c", "C", "PRF192"), conversation("conv-a2", "A", "DBI202"));
    private final List<AiMessage> messages = List.of(
            question("conv-a", day(1)), question("conv-a", day(2)),
            checks("conv-a", day(1), true, false, null), checks("conv-a", day(2), true),
            question("conv-b", day(3)), legacyCheck("conv-b", day(3), false),
            question("conv-c", day(4)), checks("conv-c", day(4), true),
            question("conv-a2", day(6)));
    private final List<TutorSession> sessions = List.of(
            session("A", "HIGH_SUPPORT", day(1)), session("A", "STANDARD", day(2)),
            session("B", "HIGH_SUPPORT", day(3)), session("C", "CHALLENGE", day(4)));
    private final List<CourseEnrollment> enrollments = List.of(
            enrollment("A", "SE01"), enrollment("B", "SE01"), enrollment("C", "SE02"), enrollment("D", "SE01"),
            // An enrollment whose student has no active account (e.g. imported code, deleted or locked account).
            enrollment("ghost", "SE01"));
    private final List<QuestionEscalation> escalations = List.of(QuestionEscalation.builder()
            .userId("B").courseId("PRF192").classId("SE01").assignedMentorId("teacher-1")
            .status("COMPLETED").createdAt(day(3)).build());

    @BeforeEach
    void setUp() {
        reader = mock(StatisticsDataReader.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        classSectionRepository = mock(ClassSectionRepository.class);
        userRepository = mock(UserRepository.class);
        aiRequestStats = mock(AiRequestStats.class);
        // PRF192: 4 AI requests, 3 answered. DBI202 had no AI request.
        when(aiRequestStats.byCourse(any(), any(), any()))
                .thenReturn(Map.of("PRF192", AiRequestStats.completion(4, 3)));
        service = new LearningStatisticsService(reader, courseRepository, classSectionRepository, userRepository, aiRequestStats,
                mock(CourseInfoReader.class));

        Course prf = Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build();
        Course dbi = Course.builder().courseId("DBI202").courseName("Database").build();
        when(courseRepository.findAll()).thenReturn(List.of(prf, dbi));
        when(courseRepository.count()).thenReturn(2L);
        when(courseRepository.findByCourseId(anyString())).thenReturn(Optional.empty());
        when(courseRepository.findByCourseId("PRF192")).thenReturn(Optional.of(prf));

        List<ClassSection> sections = List.of(
                ClassSection.builder().courseId("PRF192").classId("SE01").teacherId("teacher-1").build(),
                ClassSection.builder().courseId("PRF192").classId("SE02").teacherId("teacher-2").build());
        when(classSectionRepository.findAll()).thenReturn(sections);
        when(classSectionRepository.count()).thenReturn(2L);
        when(classSectionRepository.findByCourseId("PRF192")).thenReturn(sections);
        when(classSectionRepository.findByTeacherId(anyString())).thenAnswer(call -> sections.stream()
                .filter(section -> section.getTeacherId().equals(call.getArgument(0))).toList());

        when(reader.conversations(any(), any())).thenAnswer(call -> filter(conversations,
                call.getArgument(0), call.getArgument(1), AiConversation::getCourseId, AiConversation::getUserId));
        when(reader.messages(anyCollection())).thenAnswer(call -> {
            Collection<String> ids = call.getArgument(0);
            return messages.stream().filter(message -> ids.contains(message.getConversationId())).toList();
        });
        when(reader.sessions(any(), any())).thenAnswer(call -> filter(sessions,
                call.getArgument(0), call.getArgument(1), TutorSession::getCourseId, TutorSession::getStudentId));
        when(reader.enrollments(any(), any())).thenAnswer(call -> filter(enrollments,
                call.getArgument(0), call.getArgument(1), CourseEnrollment::getCourseId, CourseEnrollment::getStudentId));
        when(reader.escalations(any(), any())).thenAnswer(call -> filter(escalations,
                call.getArgument(0), call.getArgument(1), QuestionEscalation::getCourseId, QuestionEscalation::getUserId));

        List<User> users = List.of(
                user("A", "STUDENT", "Nguyen Van A"), user("B", "STUDENT", "Tran Thi B"),
                user("C", "STUDENT", "Le Van C"), user("D", "STUDENT", "Pham Van D"),
                user("teacher-1", "TEACHER", "Teacher One"), user("teacher-2", "TEACHER", "Teacher Two"),
                user("senior-1", "SENIOR_MENTOR", "Senior One"));
        when(userRepository.findByRoleInAndIsActiveTrue(anyCollection())).thenAnswer(call -> {
            Collection<String> roles = call.getArgument(0);
            return users.stream().filter(user -> roles.contains(user.getRole())).toList();
        });
        when(userRepository.findAllById(anyIterable())).thenAnswer(call -> {
            Set<String> ids = new java.util.HashSet<>();
            ((Iterable<String>) call.getArgument(0)).forEach(ids::add);
            return users.stream().filter(user -> ids.contains(user.getId())).toList();
        });
        when(userRepository.findById(anyString())).thenAnswer(call -> users.stream()
                .filter(user -> user.getId().equals(call.getArgument(0))).findFirst());
    }

    @Test
    void adminCourseDetailCountsQuestionsAnswersRateAndLevels() {
        CourseDetail detail = service.courseDetail("PRF192", null, null, null);
        var totals = detail.course().totals();

        assertEquals(4, totals.studentCount());
        assertEquals(3, totals.askedStudentCount());
        assertEquals(4, totals.questionCount());
        assertEquals(5, totals.answeredCount());
        assertEquals(3, totals.correctCount());
        assertEquals(2, totals.wrongCount());
        assertEquals(60.0, totals.correctRate());
        assertEquals(4, totals.sessionCount());
        assertEquals(1, totals.escalationCount());
        assertEquals(Map.of("HIGH_SUPPORT", 1L, "STANDARD", 1L, "CHALLENGE", 1L, "UNKNOWN", 0L), totals.studentsByLevel());
        assertEquals(List.of("SE01", "SE02"), detail.classIds());

        Map<String, StudentRow> rows = byId(detail.students(), StudentRow::studentId);
        assertEquals(66.7, rows.get("A").correctRate());
        assertEquals("STANDARD", rows.get("A").supportLevel());
        assertEquals(0.0, rows.get("B").correctRate());
        assertEquals(0, rows.get("D").questionCount());
        assertNull(rows.get("D").correctRate());
        assertEquals("Pham Van D", rows.get("D").studentName());
    }

    @Test
    void classFilterKeepsOnlyThatClass() {
        CourseDetail detail = service.courseDetail("PRF192", "SE01", null, null);

        assertEquals("SE01", detail.classId());
        assertEquals(List.of("SE01", "SE02"), detail.classIds());     // filter still offers every class
        assertEquals(3, detail.course().totals().studentCount());      // A, B, D
        assertEquals(4, detail.course().totals().answeredCount());     // C (SE02) excluded
        assertEquals(50.0, detail.course().totals().correctRate());
        assertEquals(List.of("A", "B", "D"), detail.students().stream().map(StudentRow::studentId).sorted().toList());
    }

    @Test
    void adminCourseListHasEveryCourse() {
        List<CourseRow> rows = service.courses(null, null);

        assertEquals(List.of("DBI202", "PRF192"), rows.stream().map(CourseRow::courseId).toList());
        assertEquals(1, rows.get(0).totals().questionCount());   // A asked once in DBI202
        assertNull(rows.get(0).totals().correctRate());
        assertEquals(2, rows.get(1).classCount());
    }

    @Test
    void courseRowsCarryTheShareOfAiRequestsThatWereAnswered() {
        List<CourseRow> rows = service.courses(null, null);

        assertEquals(0, rows.get(0).ai().requestCount());          // DBI202
        assertNull(rows.get(0).ai().completionRate());
        assertEquals(4, rows.get(1).ai().requestCount());          // PRF192
        assertEquals(3, rows.get(1).ai().answeredCount());
        assertEquals(75.0, rows.get(1).ai().completionRate());
        assertEquals(75.0, service.courseDetail("PRF192", null, null, null).course().ai().completionRate());
        assertEquals(75.0, service.overview(null, null).ai().completionRate());
    }

    @Test
    void dateRangeFilters() {
        CourseDetail detail = service.courseDetail("PRF192", null, LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3));

        assertEquals(2, detail.course().totals().questionCount());
        assertEquals(2, detail.course().totals().answeredCount());
        assertEquals(50.0, detail.course().totals().correctRate());
        assertThrows(IllegalArgumentException.class,
                () -> service.courses(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 2)));
    }

    @Test
    void studentListAndDetailSumAllCourses() {
        Map<String, StudentRow> rows = byId(service.students(null, null), StudentRow::studentId);
        assertEquals(4, rows.size());
        assertEquals(3, rows.get("A").questionCount());   // 2 in PRF192 + 1 in DBI202
        assertEquals(2, rows.get("A").courseCount());

        StudentDetail detail = service.studentDetail("A", null, null);
        assertEquals(List.of("DBI202", "PRF192"), detail.courses().stream().map(row -> row.courseId()).toList());
        assertEquals(66.7, detail.student().correctRate());
        assertEquals("SE01", detail.courses().get(1).classId());
        assertThrows(NoSuchElementException.class, () -> service.studentDetail("missing", null, null));
    }

    @Test
    void courseProgressHasNameQuestionsAndRateOfOneStudent() {
        assertEquals(List.of(
                new CourseProgress("DBI202", "Database", 1, 0, 0, null),
                new CourseProgress("PRF192", "Programming Fundamentals", 2, 3, 2, 66.7)), service.courseProgress("A"));
    }

    @Test
    void teacherListShowsClassesStudentsAndEscalations() {
        Map<String, TeacherRow> rows = byId(service.teachers(null, null), TeacherRow::teacherId);

        TeacherRow one = rows.get("teacher-1");
        assertEquals(List.of("PRF192/SE01"), one.classes());
        assertEquals(3, one.totals().studentCount());
        assertEquals(50.0, one.totals().correctRate());
        assertEquals(1, one.escalationAssigned());
        assertEquals(1, one.escalationResolved());
        assertEquals(0, one.escalationOpen());
        assertEquals(1, rows.get("teacher-2").totals().studentCount());   // C
    }

    @Test
    void seniorListCountsReviewWork() {
        when(reader.seniorAnswerReviews()).thenReturn(List.of(
                AiAnswerReview.builder().seniorReviewerId("senior-1").seniorReviewedAt(day(2)).build()));
        when(reader.reviewedKnowledgeCandidates()).thenReturn(List.of(
                KnowledgeCandidate.builder().reviewedBy("senior-1").status("INDEXED").reviewedAt(day(3)).build(),
                KnowledgeCandidate.builder().reviewedBy("senior-1").status("REJECTED").reviewedAt(day(4)).build()));
        when(reader.expertTasks()).thenReturn(List.of(
                ExpertTask.builder().createdBy("senior-1").createdAt(day(5)).build()));

        var senior = service.seniors(null, null).get(0);

        assertEquals(1, senior.answerReviewsDecided());
        assertEquals(1, senior.knowledgeApproved());
        assertEquals(1, senior.knowledgeRejected());
        assertEquals(1, senior.expertTasksCreated());
        assertEquals(day(5), senior.lastActivityAt());
    }

    @Test
    void overviewCountsAccountsAndTotals() {
        var overview = service.overview(null, null);

        assertEquals(4, overview.studentAccountCount());
        assertEquals(2, overview.teacherAccountCount());
        assertEquals(1, overview.seniorAccountCount());
        assertEquals(5, overview.totals().questionCount());
        // Same people as the accounts page: the enrollment without an active account is reported, not counted.
        assertEquals(4, overview.totals().studentCount());
        assertEquals(1, overview.unlinkedStudentCount());
        assertEquals(Map.of("NO_ACCOUNT", 1L), overview.unlinkedByReason());
        assertEquals(60.0, overview.totals().correctRate());
        assertTrue(overview.totals().lastActivityAt().isEqual(day(6)));
    }

    // ---------------------------------------------------------------- data

    private static <T> List<T> filter(List<T> rows, Collection<String> courseIds, String studentId,
                                      Function<T, String> course, Function<T, String> student) {
        return rows.stream()
                .filter(row -> courseIds == null || courseIds.contains(course.apply(row)))
                .filter(row -> studentId == null || studentId.equals(student.apply(row)))
                .toList();
    }

    private static <T> Map<String, T> byId(List<T> rows, Function<T, String> id) {
        return rows.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    private static LocalDateTime day(int day) {
        return LocalDateTime.of(2026, 12, day, 9, 0);
    }

    private static User user(String id, String role, String name) {
        return User.builder().id(id).role(role).fullName(name).studentCode("SV-" + id).isActive(true).build();
    }

    private static CourseEnrollment enrollment(String student, String classId) {
        return CourseEnrollment.builder().studentId(student).courseId("PRF192").classId(classId).build();
    }

    private static AiConversation conversation(String id, String student, String course) {
        return AiConversation.builder().id(id).userId(student).courseId(course).build();
    }

    private static AiMessage question(String conversationId, LocalDateTime at) {
        return AiMessage.builder().conversationId(conversationId).role("STUDENT").createdAt(at).build();
    }

    /** One assistant message with check items; null means the item is not answered. */
    private static AiMessage checks(String conversationId, LocalDateTime at, Boolean... results) {
        List<UnderstandingCheckAttempt> attempts = new ArrayList<>();
        for (Boolean result : Arrays.asList(results)) {
            UnderstandingCheckAttempt attempt = new UnderstandingCheckAttempt();
            if (result != null) {
                attempt.setSelectedKey("A");
                attempt.setCorrect(result);
                attempt.setAnsweredAt(at);
            }
            attempts.add(attempt);
        }
        return AiMessage.builder().conversationId(conversationId).role("ASSISTANT").createdAt(at)
                .understandingCheckAttempts(attempts).build();
    }

    private static AiMessage legacyCheck(String conversationId, LocalDateTime at, boolean correct) {
        return AiMessage.builder().conversationId(conversationId).role("ASSISTANT").createdAt(at)
                .understandingSelectedKey("B").understandingCorrect(correct).understandingAnsweredAt(at).build();
    }

    private static TutorSession session(String student, String level, LocalDateTime at) {
        return TutorSession.builder().studentId(student).courseId("PRF192").supportLevel(level)
                .startedAt(at).updatedAt(at).build();
    }
}
