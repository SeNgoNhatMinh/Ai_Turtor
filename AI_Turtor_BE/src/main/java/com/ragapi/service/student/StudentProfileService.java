package com.ragapi.service.student;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.profile.ProfileFieldRules;
import com.ragapi.util.StudentCodeAllocator;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class StudentProfileService {

    // What a student may change. Phone, address and city are saved on the account.
    static final List<String> STUDENT_FIELDS = List.of(
            "dateOfBirth", "gender", "ethnicity", "religion", "nationality", "ward"
    );

    static final List<String> ADMIN_FIELDS = List.of(
            "campus", "secondaryEmail", "homePhone",
            "major", "specialization", "cohort", "programCode", "programDescription",
            "currentTerm", "trainingSystem", "academicStatus", "enrollmentStatus", "startTerm"
    );

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final StudentProfileRepository studentProfileRepository;
    private final UserRepository userRepository;
    private final CourseEnrollmentRepository courseEnrollmentRepository;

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
            if (request.getStudentCode() != null || request.getEmail() != null) {
                throw new AccessDeniedException("Only an admin can update studentCode or email");
            }
        }
        if (admin) {
            // Checked and saved first, so a refused MSSV or email leaves the profile unchanged.
            updateIdentity(student, request.getStudentCode(), request.getEmail());
        }

        LocalDateTime now = LocalDateTime.now();
        StudentProfile profile = studentProfileRepository.findById(userId)
                .orElseGet(() -> StudentProfile.builder().id(userId).createdAt(now).build());
        BeanWrapper target = new BeanWrapperImpl(profile);
        copyFields(source, target, STUDENT_FIELDS);
        if (admin) {
            copyFields(source, target, ADMIN_FIELDS);
        }
        profile.setUpdatedAt(now);
        return toResponse(student, studentProfileRepository.save(profile));
    }

    /**
     * MSSV and login email live on the account. The MSSV must keep the SE + 6 digits form: the admin
     * account update gives a new code to a student whose code does not match it.
     */
    private void updateIdentity(User student, String rawCode, String rawEmail) {
        String code = rawCode == null ? null : rawCode.trim().toUpperCase(Locale.ROOT);
        String email = rawEmail == null ? null : rawEmail.trim().toLowerCase(Locale.ROOT);
        boolean codeChanged = code != null && !code.equals(student.getStudentCode());
        boolean emailChanged = email != null && !email.equalsIgnoreCase(String.valueOf(student.getEmail()));
        if (codeChanged) {
            if (!StudentCodeAllocator.isStudentCode(code)) {
                throw new IllegalArgumentException("MSSV phải có dạng SE và 6 chữ số, ví dụ SE160001.");
            }
            userRepository.findByStudentCode(code)
                    .filter(other -> !other.getId().equals(student.getId()))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException("MSSV " + code + " đã thuộc về tài khoản khác.");
                    });
        }
        if (emailChanged) {
            if (!EMAIL.matcher(email).matches()) {
                throw new IllegalArgumentException("Email không hợp lệ.");
            }
            userRepository.findByEmailIgnoreCase(email)
                    .filter(other -> !other.getId().equals(student.getId()))
                    .ifPresent(other -> {
                        throw new IllegalArgumentException("Email " + email + " đã được dùng cho tài khoản khác.");
                    });
        }
        if (!codeChanged && !emailChanged) {
            return;
        }
        if (codeChanged) {
            student.setStudentCode(code);
        }
        if (emailChanged) {
            student.setEmail(email);
        }
        student.setUpdatedAt(LocalDateTime.now());
        userRepository.save(student);
        if (emailChanged) {
            // Enrollments keep a copy of the email for lists and imports.
            List<CourseEnrollment> enrollments = courseEnrollmentRepository.findByStudentId(student.getId());
            enrollments.forEach(enrollment -> enrollment.setStudentEmail(email));
            courseEnrollmentRepository.saveAll(enrollments);
        }
    }

    private void copyFields(BeanWrapper source, BeanWrapper target, List<String> fields) {
        for (String field : fields) {
            String value = (String) source.getPropertyValue(field);
            if (value != null) {
                target.setPropertyValue(field, ProfileFieldRules.normalize(field, value));
            }
        }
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
        response.put("email", student.getEmail());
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
