package com.ragapi.administration.outreach;

import com.ragapi.administration.common.AdminConflictException;
import com.ragapi.administration.common.Text;
import com.ragapi.administration.common.TooManyRequestsException;
import com.ragapi.administration.outreach.OutreachModels.Overview;
import com.ragapi.administration.outreach.OutreachModels.Sent;
import com.ragapi.entity.User;
import com.ragapi.entity.UserNotification;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.repository.QuestionEscalationRepository;
import com.ragapi.repository.UserNotificationRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.notification.UserNotificationService;
import com.ragapi.statistics.ReplyTimeService;
import com.ragapi.statistics.StatisticsDataReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;

/**
 * The admin writes to one student, or reminds the teacher of a question that has no reply yet.
 * Both arrive in the person's notification bell; the stored notification is also the record of what was sent.
 */
@Service
@RequiredArgsConstructor
public class OutreachService {

    static final int TEXT_MAX = 500;
    /** Messages one student can get from the admin in 24 hours. */
    static final int MESSAGES_PER_DAY = 3;
    /** A question can be reminded once in this many hours. */
    static final int REMIND_AGAIN_HOURS = 24;
    static final int OVERVIEW_DAYS = 30;

    private static final String EVENT = "ADMIN_NOTICE";

    private final UserRepository userRepository;
    private final QuestionEscalationRepository escalationRepository;
    private final UserNotificationRepository notificationRepository;
    private final UserNotificationService notificationService;
    private final StatisticsDataReader statisticsReader;
    private final Clock clock;

    public Sent messageStudent(String studentId, String rawText) {
        String text = Text.required(rawText, "Nội dung tin nhắn", TEXT_MAX);
        User student = userRepository.findById(studentId)
                .filter(user -> user.getDeletedAt() == null && "STUDENT".equalsIgnoreCase(user.getRole()))
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy sinh viên."));
        if (!Boolean.TRUE.equals(student.getIsActive())) {
            throw new AdminConflictException("Tài khoản sinh viên đang bị khóa nên không đọc được tin nhắn.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<UserNotification> today = notificationRepository.findByUserIdAndTypeAndCreatedAtAfterOrderByCreatedAtDesc(
                student.getId(), UserNotificationService.ADMIN_MESSAGE, now.minusHours(24));
        if (today.stream().anyMatch(item -> text.equals(item.getBody()))) {
            throw new AdminConflictException("Tin nhắn này đã gửi cho sinh viên trong 24 giờ qua.");
        }
        if (today.size() >= MESSAGES_PER_DAY) {
            LocalDateTime free = today.get(MESSAGES_PER_DAY - 1).getCreatedAt().plusHours(24);
            throw new TooManyRequestsException("Sinh viên này đã nhận " + today.size()
                    + " tin nhắn trong 24 giờ qua. Hãy gửi lại sau.", Math.max(1, Duration.between(now, free).toSeconds()));
        }
        UserNotification saved = notificationService.recordAdminMessage(student.getId(), text);
        publish(saved);
        return Sent.message(saved);
    }

    public Sent remindTeacher(String escalationId) {
        QuestionEscalation question = escalationRepository.findById(escalationId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy câu hỏi."));
        if (blank(question.getAssignedMentorId()) || blank(question.getChatRoomId())) {
            throw new AdminConflictException("Sinh viên chưa chọn giảng viên cho câu hỏi này nên chưa có ai để nhắc.");
        }
        if (!ReplyTimeService.isOpen(question.getStatus())) {
            throw new AdminConflictException("Câu hỏi này đã đóng, không cần nhắc nữa.");
        }
        if (question.getHiddenFromMentorInboxAt() != null) {
            throw new AdminConflictException(
                    "Giảng viên đã bỏ câu hỏi này khỏi hộp hỗ trợ nên không thấy lời nhắc. Hãy liên hệ trực tiếp.");
        }
        if (!statisticsReader.firstStaffReplies(List.of(question.getChatRoomId())).isEmpty()) {
            throw new AdminConflictException("Giảng viên đã trả lời câu hỏi này, không cần nhắc nữa.");
        }
        User teacher = userRepository.findById(question.getAssignedMentorId())
                .filter(user -> user.getDeletedAt() == null && Boolean.TRUE.equals(user.getIsActive()))
                .orElseThrow(() -> new AdminConflictException(
                        "Tài khoản giảng viên không còn hoạt động nên không nhắc được."));
        LocalDateTime now = LocalDateTime.now(clock);
        boolean reminded = notificationRepository.findByUserIdAndTypeAndCreatedAtAfterOrderByCreatedAtDesc(
                        teacher.getId(), UserNotificationService.REPLY_REMINDER, now.minusHours(REMIND_AGAIN_HOURS)).stream()
                .anyMatch(item -> escalationId.equals(item.getQuestionEscalationId()));
        if (reminded) {
            throw new AdminConflictException("Câu hỏi này đã được nhắc trong " + REMIND_AGAIN_HOURS + " giờ qua.");
        }
        UserNotification saved = notificationService.recordReplyReminder(question, teacher.getId(),
                waited(ReplyTimeService.assignedAt(question), now));
        publish(saved);
        return Sent.reminder(saved);
    }

    public Overview overview() {
        LocalDateTime since = LocalDateTime.now(clock).minusDays(OVERVIEW_DAYS);
        return new Overview(OVERVIEW_DAYS,
                latest(UserNotificationService.ADMIN_MESSAGE, since, Sent::message),
                latest(UserNotificationService.REPLY_REMINDER, since, Sent::reminder));
    }

    private List<Sent> latest(String type, LocalDateTime since, Function<UserNotification, Sent> view) {
        Map<String, Sent> byTarget = new LinkedHashMap<>();
        for (UserNotification item : notificationRepository.findByTypeAndCreatedAtAfterOrderByCreatedAtDesc(type, since)) {
            Sent sent = view.apply(item);
            if (sent.targetId() != null) byTarget.putIfAbsent(sent.targetId(), sent);
        }
        return List.copyOf(byTarget.values());
    }

    private void publish(UserNotification saved) {
        notificationService.publishStored(saved, EVENT, "USER_NOTIFICATION", saved.getId(), "CREATED", null);
    }

    /** "45 phút", "5 giờ" or "3 ngày": whole units, rounded down. */
    static String waited(LocalDateTime from, LocalDateTime now) {
        if (from == null || !from.isBefore(now)) return "1 phút";
        Duration time = Duration.between(from, now);
        if (time.toDays() > 0) return time.toDays() + " ngày";
        if (time.toHours() > 0) return time.toHours() + " giờ";
        return Math.max(1, time.toMinutes()) + " phút";
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
