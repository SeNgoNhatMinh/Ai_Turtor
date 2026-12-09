package com.ragapi.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Admin-written Markdown that tells the LLM what one course is about: its
 * scope, its vocabulary and nicknames ("chim cánh cụt" = Linux in an OS
 * course), and what counts as out of scope. Kept apart from {@link Course}
 * because the course list is public to students.
 */
@Document(collection = "course_llm_contexts")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CourseLlmContext {

    @Id
    private String id;

    @Indexed(unique = true)
    private String courseId;

    private String markdown;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
