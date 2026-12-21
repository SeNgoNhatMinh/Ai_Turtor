package com.ragapi.administration.announcement;

import java.time.LocalDateTime;
import java.util.List;

public final class AnnouncementModels {

    private AnnouncementModels() {
    }

    public enum Audience { ALL, ROLE, COURSE, CLASS }

    public enum Status { SCHEDULED, ACTIVE, EXPIRED }

    public record AnnouncementRequest(
            String title,
            String content,
            String audience,
            List<String> roles,
            String courseId,
            String classId,
            LocalDateTime publishAt,
            LocalDateTime expireAt
    ) {
    }

    /** Admin view: the stored fields, the status and how many accounts it reaches. */
    public record AnnouncementView(
            String id,
            String title,
            String content,
            Audience audience,
            List<String> roles,
            String courseId,
            String classId,
            LocalDateTime publishAt,
            LocalDateTime expireAt,
            Status status,
            long recipientCount,
            LocalDateTime createdAt,
            String createdBy,
            String createdByName,
            LocalDateTime updatedAt,
            String updatedBy,
            String updatedByName
    ) {
    }

    /** What a signed-in user sees. */
    public record ShownAnnouncement(String id, String title, String content, LocalDateTime publishAt,
                                    LocalDateTime expireAt) {
    }
}
