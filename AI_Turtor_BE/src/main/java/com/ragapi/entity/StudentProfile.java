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

    // Identity (student editable)
    private String dateOfBirth;
    private String gender;
    private String ethnicity;
    private String religion;
    private String nationality;
    private Boolean parentShareConsent;

    // Admin only
    private String campus;

    // Academic (student editable)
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

    // Contact (student editable; email, phone, address and city stay on User)
    private String secondaryEmail;
    private String homePhone;
    private String ward;

    // ID card / passport (student editable)
    private String idNumber;
    private String idIssuedDate;
    private String idIssuedPlace;
    private String passportNumber;
    private String passportExpiry;

    // Parent (student editable)
    private String parentName;
    private String parentJob;
    private String parentWorkplace;
    private String parentPhone;
    private String parentEmail;
    private String parentAddress;

    // Health insurance (student editable)
    private String healthInsuranceCode;
    private String healthInsuranceHospital;
    private String healthInsuranceFrom;
    private String healthInsuranceTo;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
