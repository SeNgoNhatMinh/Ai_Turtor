package com.ragapi.statistics;

import com.ragapi.entity.Course;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.ReplyTimes.Report;
import com.ragapi.statistics.ReplyTimes.TeacherReply;
import com.ragapi.statistics.ReplyTimes.WaitingQuestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * December 2026, "now" = 20/12 12:00.
 * Teacher T1 (has an account): replied after 4, 10 and 30 minutes (the 30-minute one only has createdAt),
 * one question waiting since 19/12 12:00, one cancelled with no reply.
 * Teacher T2 (no account, name from the escalation): replied after 2 minutes, one waiting since 20/12 11:00.
 * Not picked: e7 (open, no chat room). Not counted at all: one given on 30/11.
 */
class ReplyTimeServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0);

    private StatisticsDataReader reader;
    private ReplyTimeService service;

    @BeforeEach
    void setUp() {
        reader = mock(StatisticsDataReader.class);
        UserRepository userRepository = mock(UserRepository.class);
        CourseRepository courseRepository = mock(CourseRepository.class);
        service = new ReplyTimeService(reader, userRepository, courseRepository);

        when(userRepository.findAllById(any())).thenReturn(List.of(
                User.builder().id("T1").fullName("Thay Mot").email("t1@x.vn").build()));
        when(userRepository.findByRoleInAndIsActiveTrue(anyCollection())).thenReturn(List.of(
                User.builder().id("s1").role("STUDENT").isActive(true).build(),
                User.builder().id("gone").role("STUDENT").isActive(true).deletedAt(NOW).build()));
        when(courseRepository.findAll()).thenReturn(List.of(
                Course.builder().courseId("PRF192").courseName("Programming Fundamentals").build()));
        when(reader.escalations(any(), any())).thenReturn(List.of(
                escalation("e1", "T1", "r1", "COMPLETED", at(2, 10, 0)),
                escalation("e2", "T1", "r2", "IN_CHAT", at(3, 10, 0)),
                escalation("e3", "T1", "r3", "IN_CHAT", at(19, 12, 0)),
                escalation("e4", "T1", "r4", "CANCELLED", at(5, 8, 0)),
                QuestionEscalation.builder().id("e9").userName("SV").courseId("PRF192").assignedMentorId("T1")
                        .chatRoomId("r9").status("RESOLVED_INDEXED").createdAt(at(6, 9, 0)).build(),
                escalation("e5", "T2", "r5", "RESOLVED_INDEXED", at(4, 9, 0)),
                escalation("e6", "T2", "r6", "IN_CHAT", at(20, 11, 0)),
                notPicked("e7", "s1", "OFFERED", at(7, 9, 0)).build(),
                escalation("e8", "T1", "r8", "COMPLETED", LocalDateTime.of(2026, 11, 30, 9, 0))));
        when(reader.firstStaffReplies(anyCollection())).thenReturn(Map.of(
                "r1", at(2, 10, 4), "r2", at(3, 10, 10), "r9", at(6, 9, 30), "r5", at(4, 9, 2),
                "r8", LocalDateTime.of(2026, 11, 30, 9, 1)));
    }

    @Test
    void waitFromPickToFirstReplyByTeacherAndQuestionsStillWaiting() {
        Report report = service.replyTimes(FROM, TO, NOW);

        assertEquals(7, report.summary().assigned());
        assertEquals(4, report.summary().replied());
        assertEquals(2, report.summary().waiting());
        assertEquals(1, report.summary().closedWithoutReply());
        assertEquals(7.0, report.summary().replyMinutes().median());   // 2, 4, 10, 30
        assertEquals(30.0, report.summary().replyMinutes().max());

        // Same number waiting, so by name.
        TeacherReply t2 = report.teachers().get(0);
        TeacherReply t1 = report.teachers().get(1);
        assertEquals("Co Hai", t2.name());
        assertEquals(2, t2.assigned());
        assertEquals(1, t2.replied());
        assertEquals(60.0, t2.oldestWaitingMinutes());
        assertEquals("Thay Mot", t1.name());
        assertEquals(5, t1.assigned());
        assertEquals(3, t1.replied());
        assertEquals(1, t1.waiting());
        assertEquals(1, t1.closedWithoutReply());
        assertEquals(10.0, t1.replyMinutes().median());
        assertEquals(1440.0, t1.oldestWaitingMinutes());

        List<WaitingQuestion> waiting = report.waiting();
        assertEquals(List.of("e3", "e6"), waiting.stream().map(WaitingQuestion::escalationId).toList());
        assertEquals("Programming Fundamentals", waiting.get(0).courseName());
        assertEquals("Thay Mot", waiting.get(0).teacherName());
        assertEquals("Co Hai", waiting.get(1).teacherName());
        assertEquals(at(19, 12, 0), waiting.get(0).assignedAt());
    }

    @Test
    void questionsWithoutATeacherAreCountedApartLikeOnTheSupportPage() {
        when(reader.escalations(any(), any())).thenReturn(List.of(
                notPicked("n1", "s1", "OFFERED", at(18, 12, 0)).build(),
                notPicked("n2", "s1", "PENDING", at(20, 11, 0)).build(),
                notPicked("closed", "s1", "CANCELLED", at(10, 9, 0)).build(),
                notPicked("archived", "s1", "OFFERED", at(10, 9, 0)).hiddenFromAdminAt(at(11, 9, 0)).build(),
                notPicked("deleted student", "gone", "OFFERED", at(10, 9, 0)).build(),
                notPicked("before the range", "s1", "OFFERED", LocalDateTime.of(2026, 11, 1, 9, 0)).build(),
                escalation("e3", "T1", "r3", "IN_CHAT", at(19, 12, 0)),
                escalation("e6", "T2", "r6", "IN_CHAT", at(20, 11, 0))));

        ReplyTimes.Summary summary = service.replyTimes(FROM, TO, NOW).summary();

        assertEquals(2, summary.notPicked());
        assertEquals(2880.0, summary.oldestNotPickedMinutes());
        assertEquals(2, summary.assigned());
        assertEquals(2, summary.waiting());
        assertEquals(1, summary.overdue());   // e3 waits 24 hours, e6 one hour
    }

    @Test
    void onlyChatRoomsOfCountedQuestionsAreRead() {
        when(reader.firstStaffReplies(anyCollection())).thenAnswer(call -> {
            Collection<String> rooms = call.getArgument(0);
            assertEquals(Set.of("r1", "r2", "r3", "r4", "r9", "r5", "r6"), Set.copyOf(rooms));
            return Map.of();
        });
        Report report = service.replyTimes(FROM, TO, NOW);
        assertEquals(0, report.summary().replied());
        assertNull(report.summary().replyMinutes().median());
        assertEquals(3, report.summary().waiting());              // e2, e3, e6 are still open
        assertEquals(4, report.summary().closedWithoutReply());   // e1, e4, e5, e9
    }

    @Test
    void openStatusesAndBadRange() {
        assertTrue(ReplyTimeService.isOpen("IN_CHAT"));
        assertTrue(ReplyTimeService.isOpen(null));
        assertFalse(ReplyTimeService.isOpen("completed"));
        assertFalse(ReplyTimeService.isOpen("ANSWERED_PENDING_SENIOR_REVIEW"));
        assertFalse(ReplyTimeService.isOpen("CANCELLED"));
        assertThrows(IllegalArgumentException.class, () -> service.replyTimes(TO, FROM, NOW));
    }

    private static QuestionEscalation.QuestionEscalationBuilder notPicked(String id, String userId, String status,
                                                                            LocalDateTime createdAt) {
        return QuestionEscalation.builder().id(id).userId(userId).status(status).createdAt(createdAt);
    }

    private static QuestionEscalation escalation(String id, String teacherId, String roomId, String status,
                                                 LocalDateTime assignedAt) {
        return QuestionEscalation.builder().id(id).userName("SV " + id).courseId("PRF192")
                .assignedMentorId(teacherId).assignedMentorName("T2".equals(teacherId) ? "Co Hai" : "old name")
                .chatRoomId(roomId).status(status).mentorAssignedAt(assignedAt).createdAt(assignedAt.minusMinutes(5))
                .build();
    }

    private static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute);
    }
}
