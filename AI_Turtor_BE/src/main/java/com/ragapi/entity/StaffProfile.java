package com.ragapi.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Extended record of a teacher or a senior mentor, shown on their profile page.
 * One document per account; the id is the User id. Dates are ISO yyyy-MM-dd strings.
 * Kept apart from {@link Mentor}, which is used to route student questions.
 */
@Document(collection = "staff_profiles")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffProfile {

    @Id
    private String id;

    // Identity
    private String dateOfBirth;
    private String gender;
    private String nationality;

    // Set by the school
    private String campus;
    private String department;
    private String jobTitle;
    private String position;
    private String contractType;
    private String joinDate;
    private String employmentStatus;
    private String degree;

    // Expertise (the short introduction is User.bio)
    private String specialization;
    private String trainingInstitution;
    private Integer graduationYear;
    private Integer experienceYears;
    private String researchInterests;
    private String teachingSubjects;

    // Contact (email and phone stay on User)
    private String secondaryEmail;
    private String officeRoom;
    private String officeHours;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
