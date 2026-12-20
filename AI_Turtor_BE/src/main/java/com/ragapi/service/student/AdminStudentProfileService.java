package com.ragapi.service.student;

import com.ragapi.entity.StudentProfile;
import com.ragapi.entity.User;
import com.ragapi.repository.StudentProfileRepository;
import com.ragapi.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Admin side of the student profile: the list of students and deleting a stored profile.
 * Reading and updating one profile stay in {@link StudentProfileService}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminStudentProfileService {

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;
    private final StudentProfileRepository studentProfileRepository;

    /** One student account and the main academic fields; hasProfile is false when nothing is stored yet. */
    public record StudentProfileRow(
            String userId,
            String studentCode,
            String fullName,
            String email,
            boolean active,
            boolean hasProfile,
            String campus,
            String major,
            String cohort,
            String currentTerm,
            String academicStatus,
            LocalDateTime updatedAt,
            LocalDateTime accountCreatedAt,
            LocalDateTime lastLoginAt) {
    }

    public List<StudentProfileRow> list() {
        // A deleted account is kept as a tombstone (deletedAt set) for the learning history; it is not listed.
        Query students = new Query(Criteria.where("role").regex("^\\s*student\\s*$", "i").and("deletedAt").is(null));
        students.fields().include("studentCode", "fullName", "email", "isActive", "createdAt", "lastLoginAt");
        students.with(Sort.by("studentCode", "email"));

        Query profiles = new Query();
        profiles.fields().include("campus", "major", "cohort", "currentTerm", "academicStatus", "updatedAt");
        Map<String, StudentProfile> profileById = mongoTemplate.find(profiles, StudentProfile.class).stream()
                .collect(Collectors.toMap(StudentProfile::getId, Function.identity()));

        return mongoTemplate.find(students, User.class).stream()
                .map(student -> toRow(student, profileById.get(student.getId())))
                .toList();
    }

    /** Removes the stored profile only. The account, enrollments and chats are not touched. */
    public void delete(String userId, String adminId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        if (!"STUDENT".equalsIgnoreCase(String.valueOf(user.getRole()).trim())) {
            throw new IllegalArgumentException("User is not a student account");
        }
        if (!studentProfileRepository.existsById(userId)) {
            throw new NoSuchElementException("This student has no stored profile");
        }
        studentProfileRepository.deleteById(userId);
        log.info("Student profile deleted: userId={}, adminId={}", userId, adminId);
    }

    private static StudentProfileRow toRow(User student, StudentProfile profile) {
        boolean active = !Boolean.FALSE.equals(student.getIsActive());
        if (profile == null) {
            return new StudentProfileRow(student.getId(), student.getStudentCode(), student.getFullName(),
                    student.getEmail(), active, false, null, null, null, null, null, null,
                    student.getCreatedAt(), student.getLastLoginAt());
        }
        return new StudentProfileRow(student.getId(), student.getStudentCode(), student.getFullName(),
                student.getEmail(), active, true, profile.getCampus(), profile.getMajor(), profile.getCohort(),
                profile.getCurrentTerm(), profile.getAcademicStatus(), profile.getUpdatedAt(),
                student.getCreatedAt(), student.getLastLoginAt());
    }
}
