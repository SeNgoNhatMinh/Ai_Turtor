package com.ragapi.administration.announcement;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

/** A notice from the admin, shown on the web app to the people it is meant for. */
@Document(collection = "announcements")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Announcement {

    @Id
    private String id;
    private String title;
    /** Plain text; line breaks are kept. */
    private String content;
    /** ALL, ROLE, COURSE or CLASS. */
    private String audience;
    /** For ROLE: STUDENT, TEACHER, SENIOR_MENTOR, ADMIN. */
    private List<String> roles;
    /** For COURSE and CLASS. */
    private String courseId;
    /** For CLASS. */
    private String classId;
    private LocalDateTime publishAt;
    /** Empty means it stays until it is deleted. */
    private LocalDateTime expireAt;
    private LocalDateTime createdAt;
    private String createdBy;
    private LocalDateTime updatedAt;
    private String updatedBy;
}
