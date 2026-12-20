package com.ragapi.service.staff;

import com.ragapi.dto.UpdateStaffProfileRequest;
import com.ragapi.entity.StaffProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StaffProfileRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.profile.ProfileFieldRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Profile of teachers and senior mentors. Name, phone and introduction stay on the account. */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffProfileService {

    private static final Set<String> STAFF_ROLES = Set.of("TEACHER", "MENTOR", "SENIOR_MENTOR");

    /** What the owner may change. */
    static final List<String> SELF_FIELDS = List.of(
            "dateOfBirth", "gender", "nationality", "specialization", "trainingInstitution", "graduationYear",
            "experienceYears", "researchInterests", "teachingSubjects", "secondaryEmail", "officeRoom", "officeHours"
    );

    static final List<String> ADMIN_FIELDS = List.of(
            "campus", "department", "jobTitle", "position", "contractType", "joinDate", "employmentStatus", "degree"
    );

    private final StaffProfileRepository staffProfileRepository;
    private final UserRepository userRepository;

    /** One staff account and the main work fields; hasProfile is false when nothing is stored yet. */
    public record StaffProfileRow(
            String userId,
            String staffCode,
            String fullName,
            String email,
            String role,
            boolean active,
            boolean hasProfile,
            String campus,
            String department,
            String jobTitle,
            String degree,
            String employmentStatus,
            LocalDateTime updatedAt,
            LocalDateTime accountCreatedAt,
            LocalDateTime lastLoginAt) {
    }

    public Map<String, Object> getProfile(String userId) {
        User user = requireStaff(userId);
        return toResponse(user, staffProfileRepository.findById(userId).orElse(null));
    }

    public Map<String, Object> updateProfile(String userId, UpdateStaffProfileRequest request, boolean admin) {
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }
        User user = requireStaff(userId);
        BeanWrapper source = new BeanWrapperImpl(request);
        if (!admin) {
            for (String field : ADMIN_FIELDS) {
                if (source.getPropertyValue(field) != null) {
                    throw new AccessDeniedException("Only an admin can update " + field);
                }
            }
        }

        LocalDateTime now = LocalDateTime.now();
        StaffProfile profile = staffProfileRepository.findById(userId)
                .orElseGet(() -> StaffProfile.builder().id(userId).createdAt(now).build());
        BeanWrapper target = new BeanWrapperImpl(profile);
        copyFields(source, target, SELF_FIELDS);
        if (admin) {
            copyFields(source, target, ADMIN_FIELDS);
        }
        profile.setUpdatedAt(now);
        return toResponse(user, staffProfileRepository.save(profile));
    }

    /** Every teacher and senior account, deleted accounts excluded. */
    public List<StaffProfileRow> list() {
        Map<String, StaffProfile> profileById = staffProfileRepository.findAll().stream()
                .collect(Collectors.toMap(StaffProfile::getId, Function.identity()));
        return userRepository.findByRoleIn(STAFF_ROLES).stream()
                .filter(user -> user.getDeletedAt() == null)
                .map(user -> toRow(user, profileById.get(user.getId())))
                .sorted(Comparator.comparing(StaffProfileRow::staffCode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** Removes the stored profile only. The account, classes and reviews are not touched. */
    public void delete(String userId, String adminId) {
        requireStaff(userId);
        if (!staffProfileRepository.existsById(userId)) {
            throw new NoSuchElementException("This account has no stored profile");
        }
        staffProfileRepository.deleteById(userId);
        log.info("Staff profile deleted: userId={}, adminId={}", userId, adminId);
    }

    public User requireStaff(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        if (!STAFF_ROLES.contains(role(user))) {
            throw new IllegalArgumentException("User is not a teacher or senior mentor account");
        }
        return user;
    }

    public static boolean isSenior(User user) {
        return "SENIOR_MENTOR".equals(role(user));
    }

    private static String role(User user) {
        return String.valueOf(user.getRole()).trim().toUpperCase(Locale.ROOT);
    }

    private static void copyFields(BeanWrapper source, BeanWrapper target, Collection<String> fields) {
        for (String field : fields) {
            String value = (String) source.getPropertyValue(field);
            if (value != null) {
                // BeanWrapper turns graduationYear and experienceYears into an Integer.
                target.setPropertyValue(field, ProfileFieldRules.normalize(field, value));
            }
        }
    }

    private static Map<String, Object> toResponse(User user, StaffProfile profile) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("userId", user.getId());
        response.put("staffCode", user.getStudentCode());
        BeanWrapper source = profile == null ? null : new BeanWrapperImpl(profile);
        for (List<String> fields : List.of(SELF_FIELDS, ADMIN_FIELDS)) {
            for (String field : fields) {
                response.put(field, source == null ? null : source.getPropertyValue(field));
            }
        }
        response.put("detailsUpdatedAt", profile == null ? null : profile.getUpdatedAt());
        return response;
    }

    private static StaffProfileRow toRow(User user, StaffProfile profile) {
        StaffProfile stored = profile == null ? new StaffProfile() : profile;
        return new StaffProfileRow(user.getId(), user.getStudentCode(), user.getFullName(), user.getEmail(),
                isSenior(user) ? "SENIOR_MENTOR" : "TEACHER", !Boolean.FALSE.equals(user.getIsActive()),
                profile != null, stored.getCampus(), stored.getDepartment(), stored.getJobTitle(),
                stored.getDegree(), stored.getEmploymentStatus(), stored.getUpdatedAt(),
                user.getCreatedAt(), user.getLastLoginAt());
    }
}
