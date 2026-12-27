package com.ragapi.administration.outreach;

import com.ragapi.entity.UserNotification;

import java.time.LocalDateTime;
import java.util.List;

public final class OutreachModels {

    private OutreachModels() {
    }

    public record MessageRequest(String text) {
    }

    /**
     * One message to a student or one reminder to a teacher.
     *
     * @param targetId the student's user id, or the question's escalation id for a reminder
     * @param readAt   when the person opened or marked the notification as read; null when not yet
     */
    public record Sent(String targetId, String text, LocalDateTime sentAt, LocalDateTime readAt) {

        static Sent message(UserNotification item) {
            return new Sent(item.getUserId(), item.getBody(), item.getCreatedAt(), item.getReadAt());
        }

        static Sent reminder(UserNotification item) {
            return new Sent(item.getQuestionEscalationId(), item.getBody(), item.getCreatedAt(), item.getReadAt());
        }
    }

    /** The latest message per student and the latest reminder per question, of the last {@code days} days. */
    public record Overview(int days, List<Sent> messages, List<Sent> reminders) {
    }
}
