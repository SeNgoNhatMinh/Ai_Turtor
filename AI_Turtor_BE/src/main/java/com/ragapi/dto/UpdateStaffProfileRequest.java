package com.ragapi.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Partial update: null keeps the stored value, an empty string clears it.
 * Field names match {@link com.ragapi.entity.StaffProfile}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStaffProfileRequest {
    private String dateOfBirth;
    private String gender;
    private String nationality;

    private String campus;
    private String department;
    private String jobTitle;
    private String position;
    private String contractType;
    private String joinDate;
    private String employmentStatus;
    private String degree;

    private String specialization;
    private String trainingInstitution;
    private String graduationYear;
    private String experienceYears;
    private String researchInterests;
    private String teachingSubjects;

    private String secondaryEmail;
    private String officeRoom;
    private String officeHours;
}
