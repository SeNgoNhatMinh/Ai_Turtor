package com.ragapi.service.student;

import com.ragapi.dto.UpdateStudentProfileRequest;
import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.profile.ProfileFieldRules;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
        profile.setUpdatedAt(now);
        return toResponse(student, studentProfileRepository.save(profile));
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
