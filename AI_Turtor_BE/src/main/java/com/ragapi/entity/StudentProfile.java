package com.ragapi.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Extended student record shown on the student profile page.
 * One document per student; the id is the User id. Dates are ISO yyyy-MM-dd strings.
 */
@Document(collection = "student_profiles")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentProfile {

    @Id
    private String id;

    // Identity
    private String dateOfBirth;
    private String gender;
    private String ethnicity;
    private String religion;
    private String nationality;

    // Set by the school
    private String campus;

    // Academic
    private String major;
    private String specialization;
    private String cohort;
    private String programCode;
    private String programDescription;
    private String currentTerm;
    private String trainingSystem;
    private String academicStatus;
    private String enrollmentStatus;
    private String startTerm;

    // Contact (email, phone, address and city stay on User)
    private String secondaryEmail;
    private String homePhone;
    private String ward;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
