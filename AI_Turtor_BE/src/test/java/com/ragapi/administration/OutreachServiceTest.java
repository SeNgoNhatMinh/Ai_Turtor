package com.ragapi.administration;

import com.ragapi.administration.common.AdminConflictException;
import com.ragapi.administration.common.TooManyRequestsException;
import com.ragapi.administration.outreach.OutreachService;
import com.ragapi.entity.User;
import com.ragapi.entity.UserNotification;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.repository.QuestionEscalationRepository;
import com.ragapi.repository.UserNotificationRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.notification.UserNotificationService;
import com.ragapi.statistics.StatisticsDataReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** "Now" is 27/12/2026 10:00. Question q1: given to teacher t1 on 24/12 09:00, no reply yet. */
class OutreachServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-27T10:00:00");

    private final UserRepository users = mock(UserRepository.class);
    private final QuestionEscalationRepository questions = mock(QuestionEscalationRepository.class);
    private final UserNotificationRepository notifications = mock(UserNotificationRepository.class);
    private final RealtimeEventService realtime = mock(RealtimeEventService.class);
    private final StatisticsDataReader reader = mock(StatisticsDataReader.class);
    private OutreachService service;
    private QuestionEscalation question;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-27T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new OutreachService(users, questions, notifications,
                new UserNotificationService(notifications, users, realtime), reader, clock);
        question = QuestionEscalation.builder().id("q1").userId("s1").userName("Trần Bình").courseId("PRF192")
                .originalQuestion("Con trỏ là gì?").status("IN_CHAT").assignedMentorId("t1").chatRoomId("r1")
                .mentorAssignedAt(LocalDateTime.parse("2026-12-24T09:00:00")).build();
        when(notifications.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(questions.findById("q1")).thenReturn(Optional.of(question));
        when(reader.firstStaffReplies(any())).thenReturn(Map.of());
        user("s1", "STUDENT", true);
        user("t1", "TEACHER", true);
    }

    private void user(String id, String role, boolean active) {
        when(users.findById(id)).thenReturn(Optional.of(User.builder().id(id).role(role).isActive(active).build()));
    }

    private void sentBefore(String userId, String type, UserNotification... items) {
        when(notifications.findByUserIdAndTypeAndCreatedAtAfterOrderByCreatedAtDesc(userId, type, NOW.minusHours(24)))
                .thenReturn(List.of(items));
    }

    private static UserNotification message(String userId, String text, LocalDateTime at) {
        return UserNotification.builder().id(text).userId(userId).type("ADMIN_MESSAGE").body(text).createdAt(at).build();
    }

    private static UserNotification reminder(String questionId, LocalDateTime at) {
        return UserNotification.builder().id(questionId + at).userId("t1").type("REPLY_REMINDER")
                .questionEscalationId(questionId).body("Con trỏ là gì?").createdAt(at).build();
    }

    @Test
    void theStudentGetsTheFullTextInTheBell() {
        String text = "Chào em. ".repeat(40).strip();
        var sent = service.messageStudent("s1", "  " + text + " \n");
        assertThat(sent.targetId()).isEqualTo("s1");
        assertThat(sent.text()).isEqualTo(text);
        assertThat(sent.readAt()).isNull();
        verify(notifications).save(argThat(item -> "s1".equals(item.getUserId())
                && "ADMIN_MESSAGE".equals(item.getType()) && "/student/chat".equals(item.getLinkPath())));
        verify(realtime).publishToUser(eq("s1"), eq("ADMIN_NOTICE"), eq("USER_NOTIFICATION"), anyString(),
                eq("CREATED"), any());
    }

    @Test
    void aMessageNeedsTextAndAnActiveStudent() {
        assertThatThrownBy(() -> service.messageStudent("s1", "  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.messageStudent("s1", "a".repeat(501))).hasMessageContaining("500");
        when(users.findById("x")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.messageStudent("x", "Chào")).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.messageStudent("t1", "Chào")).isInstanceOf(NoSuchElementException.class);
        user("s1", "STUDENT", false);
        assertThatThrownBy(() -> service.messageStudent("s1", "Chào")).isInstanceOf(AdminConflictException.class);
        verify(notifications, never()).save(any());
    }

    @Test
    void oneStudentIsNotFloodedWithMessages() {
        sentBefore("s1", "ADMIN_MESSAGE", message("s1", "Một", NOW.minusHours(1)));
        assertThatThrownBy(() -> service.messageStudent("s1", "Một")).isInstanceOf(AdminConflictException.class);
        assertThat(service.messageStudent("s1", "Hai").text()).isEqualTo("Hai");

        sentBefore("s1", "ADMIN_MESSAGE", message("s1", "Ba", NOW.minusHours(1)),
                message("s1", "Hai", NOW.minusHours(2)), message("s1", "Một", NOW.minusHours(20)));
        assertThatThrownBy(() -> service.messageStudent("s1", "Bốn"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        ex -> assertThat(ex.getRetryAfterSeconds()).isEqualTo(4 * 3600));
    }

    @Test
    void theTeacherIsRemindedWithTheWaitingTime() {
        var sent = service.remindTeacher("q1");
        assertThat(sent.targetId()).isEqualTo("q1");
        verify(notifications).save(argThat(item -> "t1".equals(item.getUserId())
                && "Nhắc trả lời: Trần Bình đã chờ 3 ngày · PRF192".equals(item.getTitle())
                && "Con trỏ là gì?".equals(item.getBody())
                && "/teacher/review-queue".equals(item.getLinkPath())));
        verify(realtime).publishToUser(eq("t1"), eq("ADMIN_NOTICE"), any(), any(), any(), any());
    }

    @Test
    void onlyAnOpenQuestionWithoutAReplyCanBeReminded() {
        when(reader.firstStaffReplies(any())).thenReturn(Map.of("r1", NOW.minusHours(1)));
        assertThatThrownBy(() -> service.remindTeacher("q1")).hasMessageContaining("đã trả lời");
        when(reader.firstStaffReplies(any())).thenReturn(Map.of());

        question.setStatus("CANCELLED");
        assertThatThrownBy(() -> service.remindTeacher("q1")).hasMessageContaining("đã đóng");
        question.setStatus("IN_CHAT");
        question.setHiddenFromMentorInboxAt(NOW.minusDays(1));
        assertThatThrownBy(() -> service.remindTeacher("q1")).hasMessageContaining("bỏ câu hỏi này khỏi hộp hỗ trợ");
        question.setHiddenFromMentorInboxAt(null);
        question.setChatRoomId(null);
        assertThatThrownBy(() -> service.remindTeacher("q1")).hasMessageContaining("chưa chọn giảng viên");
        question.setChatRoomId("r1");
        user("t1", "TEACHER", false);
        assertThatThrownBy(() -> service.remindTeacher("q1")).hasMessageContaining("không còn hoạt động");
        when(questions.findById("none")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.remindTeacher("none")).isInstanceOf(NoSuchElementException.class);
        verify(notifications, never()).save(any());
    }

    @Test
    void aQuestionIsRemindedOnceADay() {
        sentBefore("t1", "REPLY_REMINDER", reminder("another", NOW.minusHours(1)));
        service.remindTeacher("q1");
        sentBefore("t1", "REPLY_REMINDER", reminder("q1", NOW.minusHours(5)));
        assertThatThrownBy(() -> service.remindTeacher("q1")).isInstanceOf(AdminConflictException.class);
    }

    @Test
    void theOverviewKeepsTheLatestOfEach() {
        when(notifications.findByTypeAndCreatedAtAfterOrderByCreatedAtDesc("ADMIN_MESSAGE", NOW.minusDays(30)))
                .thenReturn(List.of(message("s1", "Mới", NOW.minusHours(1)), message("s1", "Cũ", NOW.minusDays(3)),
                        message("s2", "Khác", NOW.minusDays(4))));
        when(notifications.findByTypeAndCreatedAtAfterOrderByCreatedAtDesc("REPLY_REMINDER", NOW.minusDays(30)))
                .thenReturn(List.of(reminder("q1", NOW.minusDays(1)), reminder("q1", NOW.minusDays(2))));
        var overview = service.overview();
        assertThat(overview.messages()).extracting("text").containsExactly("Mới", "Khác");
        assertThat(overview.reminders()).singleElement()
                .satisfies(sent -> assertThat(sent.sentAt()).isEqualTo(NOW.minusDays(1)));
    }
}
