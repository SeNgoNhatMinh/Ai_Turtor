package com.ragapi.service.student;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class StudentProfileService {

    static final List<String> STUDENT_FIELDS = List.of(
            "dateOfBirth", "gender", "ethnicity", "religion", "nationality", "parentShareConsent",
            "secondaryEmail", "homePhone", "ward",
            "idNumber", "idIssuedDate", "idIssuedPlace", "passportNumber", "passportExpiry",
            "parentName", "parentJob", "parentWorkplace", "parentPhone", "parentEmail", "parentAddress",
            "healthInsuranceCode", "healthInsuranceHospital", "healthInsuranceFrom", "healthInsuranceTo"
    );

    // School-managed records: only an admin may change them.
    static final List<String> ADMIN_FIELDS = List.of(
            "campus", "major", "specialization", "cohort", "programCode", "programDescription",
            "currentTerm", "trainingSystem", "academicStatus", "enrollmentStatus", "startTerm",
            "maxTerm", "previousMajor", "financeType", "examCode", "highSchoolDiploma"
    );

    private static final Set<String> DATE_FIELDS = Set.of(
            "dateOfBirth", "idIssuedDate", "passportExpiry", "healthInsuranceFrom", "healthInsuranceTo"
    );
    private static final Set<String> EMAIL_FIELDS = Set.of("secondaryEmail", "parentEmail");
    // Saved without separators: 0901 234 567 is stored as 0901234567.
    private static final Set<String> PHONE_FIELDS = Set.of("homePhone", "parentPhone");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s.()-]");
    private static final Pattern PHONE = Pattern.compile("^(0|\\+84)[0-9]{9,10}$");
    // Old ID card (CMND): 9 digits. Citizen ID (CCCD): 12 digits.
    private static final Pattern ID_NUMBER = Pattern.compile("^([0-9]{9}|[0-9]{12})$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int MAX_LENGTH = 300;

    private final StudentProfileRepository studentProfileRepository;
    private final UserRepository userRepository;

    public Map<String, Object> getProfile(String userId) {
        User student = requireStudent(userId);
        StudentProfile profile = studentProfileRepository.findById(userId).orElse(null);
        return toResponse(student, profile);
    }

    public Map<String, Object> updateProfile(String userId, UpdateStudentProfileRequest request, boolean admin) {
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }
        User student = requireStudent(userId);
        BeanWrapper source = new BeanWrapperImpl(request);
        if (!admin) {
            for (String field : ADMIN_FIELDS) {
                if (source.getPropertyValue(field) != null) {
                    throw new AccessDeniedException("Only an admin can update " + field);
                }
            }
        }

        LocalDateTime now = LocalDateTime.now();
        StudentProfile profile = studentProfileRepository.findById(userId)
                .orElseGet(() -> StudentProfile.builder().id(userId).createdAt(now).build());
        BeanWrapper target = new BeanWrapperImpl(profile);
        copyFields(source, target, STUDENT_FIELDS);
        if (admin) {
            copyFields(source, target, ADMIN_FIELDS);
        }
        requireDateOrder(profile);
        profile.setUpdatedAt(now);
        return toResponse(student, studentProfileRepository.save(profile));
    }

    private void copyFields(BeanWrapper source, BeanWrapper target, List<String> fields) {
        for (String field : fields) {
            Object value = source.getPropertyValue(field);
            if (value == null) {
                continue;
            }
            target.setPropertyValue(field, value instanceof String text ? normalize(field, text) : value);
        }
    }

    /** Compared on the merged profile, because a partial update may send only one of the two dates. */
    private static void requireDateOrder(StudentProfile profile) {
        String from = profile.getHealthInsuranceFrom();
        String to = profile.getHealthInsuranceTo();
        if (from != null && to != null && LocalDate.parse(to).isBefore(LocalDate.parse(from))) {
            throw new IllegalArgumentException("healthInsuranceTo must not be before healthInsuranceFrom");
        }
    }

    private String normalize(String field, String raw) {
        String value = raw.trim();
        if (PHONE_FIELDS.contains(field) || "idNumber".equals(field)) {
            value = SEPARATORS.matcher(value).replaceAll("");
        }
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(field + " must be at most " + MAX_LENGTH + " characters");
        }
        if (DATE_FIELDS.contains(field)) {
            try {
                LocalDate date = LocalDate.parse(value);
                if ("dateOfBirth".equals(field) && !date.isBefore(LocalDate.now())) {
                    throw new IllegalArgumentException("dateOfBirth must be in the past");
                }
                if ("idIssuedDate".equals(field) && date.isAfter(LocalDate.now())) {
                    throw new IllegalArgumentException("idIssuedDate must not be in the future");
                }
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException(field + " must be a date in yyyy-MM-dd format");
            }
        }
        if (EMAIL_FIELDS.contains(field) && !EMAIL.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a valid email");
        }
        if (PHONE_FIELDS.contains(field) && !PHONE.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a valid phone number");
        }
        if ("idNumber".equals(field) && !ID_NUMBER.matcher(value).matches()) {
            throw new IllegalArgumentException("idNumber must have 9 or 12 digits");
        }
        return value;
    }

    private User requireStudent(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (!"STUDENT".equalsIgnoreCase(String.valueOf(user.getRole()).trim())) {
            throw new IllegalArgumentException("User is not a student account");
        }
        return user;
    }

    private Map<String, Object> toResponse(User student, StudentProfile profile) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("userId", student.getId());
        response.put("studentCode", student.getStudentCode());
        BeanWrapper source = profile == null ? null : new BeanWrapperImpl(profile);
        for (String field : STUDENT_FIELDS) {
            response.put(field, source == null ? null : source.getPropertyValue(field));
        }
        for (String field : ADMIN_FIELDS) {
            response.put(field, source == null ? null : source.getPropertyValue(field));
        }
        response.put("detailsUpdatedAt", profile == null ? null : profile.getUpdatedAt());
        return response;
    }
}
