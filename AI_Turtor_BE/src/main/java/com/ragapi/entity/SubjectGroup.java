package com.ragapi.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A subject group ("nhóm môn"): a named set of courses, for example all
 * programming courses. Teacher, Senior Mentor and Admin manage it and read
 * learning statistics for it.
 */
@Document(collection = "subject_groups")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubjectGroup {

    @Id
    private String id;

    /** Short unique code, stored in upper case, for example "PROGRAMMING". */
    @Indexed(unique = true)
    private String code;

    private String name;
    private String description;

    /** Course codes (Course.courseId), for example "PRF192". */
    @Builder.Default
    private List<String> courseIds = new ArrayList<>();

    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
