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
    private String dateOfBirth;
    private String gender;
    private String ethnicity;
    private String religion;
    private String nationality;
    private Boolean parentShareConsent;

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
    private String maxTerm;
    private String previousMajor;
    private String financeType;
    private String examCode;
    private String highSchoolDiploma;

    private String secondaryEmail;
    private String homePhone;
    private String ward;

    private String idNumber;
    private String idIssuedDate;
    private String idIssuedPlace;
    private String passportNumber;
    private String passportExpiry;

    private String parentName;
    private String parentJob;
    private String parentWorkplace;
    private String parentPhone;
    private String parentEmail;
    private String parentAddress;

    private String healthInsuranceCode;
    private String healthInsuranceHospital;
    private String healthInsuranceFrom;
    private String healthInsuranceTo;
}
