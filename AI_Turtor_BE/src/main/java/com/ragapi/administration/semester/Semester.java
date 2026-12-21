package com.ragapi.administration.semester;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * A school term (for example FA26 or HK1-2026). Field names match the collection used
 * before 19/11/2026, so terms saved then are read again. A class points to a term with
 * class_sections.semesterId = semesterCode. The status is worked out from the dates.
 */
@Document(collection = "semesters")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Semester {

    @Id
    private String id;
    private String semesterCode;
    private String name;
    /** First day of the term, stored at 00:00. */
    private LocalDateTime startedAt;
    /** Last day of the term, stored at 00:00. */
    private LocalDateTime endedAt;
    private LocalDateTime createdAt;
    private String createdBy;
    private LocalDateTime updatedAt;
    private String updatedBy;
}
