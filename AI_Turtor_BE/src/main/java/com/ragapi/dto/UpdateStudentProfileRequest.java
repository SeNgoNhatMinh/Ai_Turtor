package com.ragapi.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Partial update: null keeps the stored value, an empty string clears it.
 * Field names match {@link com.ragapi.entity.StudentProfile}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStudentProfileRequest {
    // Saved on the account, admin only. Null keeps the value; blank is refused (both are required).
    private String studentCode;
    private String email;

    private String dateOfBirth;
    private String gender;
    private String ethnicity;
    private String religion;
    private String nationality;

    private String campus;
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

    private String secondaryEmail;
    private String homePhone;
    private String ward;
}
