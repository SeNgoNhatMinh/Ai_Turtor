package com.ragapi.controller;

import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.harness.curriculum.CourseCurriculumOverviewService;
import com.ragapi.service.course.CourseDeletionService;
import com.ragapi.service.notification.RealtimeEventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@AllArgsConstructor
@Tag(name = "Courses", description = "Course and academic lifecycle APIs")
public class CourseController {

    private final CourseRepository courseRepository;
    private final ClassSectionRepository classSectionRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final CourseDeletionService courseDeletionService;
    private final CourseCurriculumOverviewService curriculumOverviewService;
    private final RealtimeEventService realtimeEvents;
    private final UserRepository userRepository;

    @PostMapping({"/academic/courses", "/admin/courses"})
    @Operation(summary = "Create or update a course")
    public ResponseEntity<?> saveCourse(@RequestBody Course request, Authentication authentication) {
        if (request == null || isBlank(request.getCourseId())) {
            return ResponseEntity.badRequest().body(Map.of("error", "courseId is required"));
        }

        var existing = courseRepository.findByCourseId(request.getCourseId().trim());
        Course course = existing
                .orElseGet(() -> Course.builder()
                        .id(UUID.randomUUID().toString())
                        .createdAt(LocalDateTime.now())
                        .build());

        course.setCourseId(request.getCourseId().trim());
        course.setCourseName(trimToNull(request.getCourseName()));
        String description = trimToNull(request.getDescription());
        boolean syllabusChanged = !Objects.equals(course.getDescription(), description);
        if (syllabusChanged) {
            // No automatic translation: clear any legacy auto-translated
            // rendering so students see the syllabus exactly as written.
            course.setSyllabusVietnamese(null);
        }
        course.setDescription(description);
        course.setCredits(request.getCredits());
        course.setStatus(defaultStatus(request.getStatus()));
        course.setUpdatedAt(LocalDateTime.now());
        String actorId = authentication == null ? null : authentication.getName();
        String actorName = actorName(actorId);
        if (existing.isEmpty()) {
            course.setCreatedBy(actorId);
            course.setCreatedByName(actorName);
        }
        course.setUpdatedBy(actorId);
        course.setUpdatedByName(actorName);

        Course saved = courseRepository.save(course);
        // Editing the syllabus in course details re-extracts the learning
        // guide once for the new version; students see it after approval rules.
        if (syllabusChanged && description != null && curriculumOverviewService != null) {
            curriculumOverviewService.refreshLearningGuide(saved);
        }
        publishAcademicEvent(existing.isPresent() ? "COURSE_UPDATED" : "COURSE_CREATED",
                "COURSE", saved.getCourseId(), saved.getStatus(), saved.getCourseId(), null);
        return ResponseEntity.ok(saved);
    }

    @GetMapping({"/academic/courses", "/courses", "/admin/courses"})
    @Operation(summary = "List courses")
    public ResponseEntity<List<Course>> listCourses() {
        return ResponseEntity.ok(courseRepository.findAll());
    }

    @GetMapping({"/academic/courses/{courseId}", "/courses/{courseId}", "/admin/courses/{courseId}"})
    @Operation(summary = "Get course detail")
    public ResponseEntity<?> getCourse(@PathVariable String courseId) {
        return courseRepository.findByCourseId(courseId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "code", "COURSE_NOT_FOUND",
                        "error", "COURSE_NOT_FOUND",
                        "message", "Course " + courseId + " does not exist"
                )));
    }

    @PutMapping({"/academic/courses/{courseId}", "/admin/courses/{courseId}"})
    @Operation(summary = "Update a course")
    public ResponseEntity<?> updateCourse(
            @PathVariable String courseId,
            @RequestBody Course request,
            Authentication authentication
    ) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required"));
        }
        request.setCourseId(courseId);
        return saveCourse(request, authentication);
    }

    /** Full name of the signed-in user, falling back to the email, so the course shows who saved it. */
    private String actorName(String userId) {
        if (isBlank(userId) || userRepository == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(user -> isBlank(user.getFullName()) ? user.getEmail() : user.getFullName().trim())
                .orElse(null);
    }

    @DeleteMapping({"/academic/courses/{courseId}", "/admin/courses/{courseId}"})
    @Operation(summary = "Delete a course; cascade deletion must be explicitly confirmed")
    public ResponseEntity<?> deleteCourse(
            @PathVariable String courseId,
            @RequestParam(value = "cascade", defaultValue = "false") boolean cascade
    ) {
        Course course = courseRepository.findByCourseId(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found"));
        Map<String, Long> dependencies = courseDeletionService.findDependencies(courseId);
        if (!dependencies.isEmpty() && !cascade) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("code", "COURSE_IN_USE");
            response.put("error", "COURSE_IN_USE");
            response.put("message", "Course still contains related data. Confirm cascade deletion to remove it.");
            response.put("cascadeAvailable", true);
            response.put("dependencies", dependencies);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        if (cascade) {
            try {
                Object result = courseDeletionService.deleteCourseCascade(course);
                publishCourseDeleted(courseId);
                return ResponseEntity.ok(result);
            } catch (IOException e) {
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("code", "COURSE_CASCADE_DELETE_FAILED");
                response.put("error", "COURSE_CASCADE_DELETE_FAILED");
                response.put("message", "Could not remove all indexed course material. The course was not deleted.");
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }
        }
        courseRepository.delete(course);
        publishCourseDeleted(courseId);
        return ResponseEntity.ok(Map.of("status", "DELETED", "courseId", courseId));
    }
    @GetMapping({"/academic/mentors/{teacherId}/courses", "/mentors/{teacherId}/courses"})
    @Operation(summary = "List courses taught by one teacher or mentor")
    public ResponseEntity<List<Course>> listTeacherCourses(@PathVariable String teacherId) {
        List<String> courseIds = classSectionRepository.findByTeacherId(teacherId).stream()
                .map(ClassSection::getCourseId)
                .filter(courseId -> courseId != null && !courseId.isBlank())
                .distinct()
                .toList();

        List<Course> courses = courseRepository.findAll().stream()
                .filter(course -> courseIds.contains(course.getCourseId()))
                .toList();

        return ResponseEntity.ok(courses);
    }

    @PatchMapping("/admin/courses/{courseId}/class-sections/{classId}/complete")
    @Operation(summary = "Mark a class section and its enrollments as completed")
    public ResponseEntity<?> completeClassSection(
            @PathVariable String courseId,
            @PathVariable String classId,
            @RequestParam(value = "requesterRole", required = false) String requesterRole
    ) {
        try {
            validateAdminIfProvided(requesterRole);
            ClassSection section = classSectionRepository.findByCourseIdAndClassId(courseId, classId)
                    .orElseThrow(() -> new IllegalArgumentException("Class section not found"));
            LocalDateTime now = LocalDateTime.now();
            section.setStatus("COMPLETED");
            section.setEndedAt(now);
            section.setUpdatedAt(now);
            classSectionRepository.save(section);

            List<CourseEnrollment> enrollments = enrollmentRepository.findByCourseIdAndClassId(courseId, classId);
            for (CourseEnrollment enrollment : enrollments) {
                enrollment.setStatus("COMPLETED");
                enrollment.setCompletedAt(now);
                enrollment.setUpdatedAt(now);
            }
            enrollmentRepository.saveAll(enrollments);
            publishAcademicEvent("CLASS_SECTION_UPDATED", "CLASS_SECTION",
                    courseId + "/" + classId, "COMPLETED", courseId, classId);
            publishAcademicEvent("ENROLLMENT_UPDATED", "ENROLLMENT",
                    courseId + "/" + classId, "COMPLETED", courseId, classId);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "COMPLETED");
            response.put("courseId", courseId);
            response.put("classId", classId);
            response.put("updatedEnrollments", enrollments.size());
            response.put("routingNote", "Future escalations for completed enrollments can use mentor matching");
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        }
    }

    @PatchMapping("/admin/courses/{courseId}/complete")
    @Operation(summary = "Mark a course, its class sections and enrollments as completed")
    public ResponseEntity<?> completeCourse(
            @PathVariable String courseId,
            @RequestParam(value = "requesterRole", required = false) String requesterRole
    ) {
        try {
            validateAdminIfProvided(requesterRole);
            Course course = courseRepository.findByCourseId(courseId)
                    .orElseThrow(() -> new IllegalArgumentException("Course not found"));
            LocalDateTime now = LocalDateTime.now();
            course.setStatus("COMPLETED");
            course.setUpdatedAt(now);
            courseRepository.save(course);

            List<ClassSection> sections = classSectionRepository.findByCourseId(courseId);
            for (ClassSection section : sections) {
                section.setStatus("COMPLETED");
                section.setEndedAt(now);
                section.setUpdatedAt(now);
            }
            classSectionRepository.saveAll(sections);

            List<CourseEnrollment> enrollments = enrollmentRepository.findByCourseId(courseId);
            for (CourseEnrollment enrollment : enrollments) {
                enrollment.setStatus("COMPLETED");
                enrollment.setCompletedAt(now);
                enrollment.setUpdatedAt(now);
            }
            enrollmentRepository.saveAll(enrollments);
            publishAcademicEvent("COURSE_UPDATED", "COURSE", courseId, "COMPLETED", courseId, null);
            publishAcademicEvent("CLASS_SECTION_UPDATED", "CLASS_SECTION", courseId, "COMPLETED", courseId, null);
            publishAcademicEvent("ENROLLMENT_UPDATED", "ENROLLMENT", courseId, "COMPLETED", courseId, null);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "COMPLETED");
            response.put("courseId", courseId);
            response.put("updatedClassSections", sections.size());
            response.put("updatedEnrollments", enrollments.size());
            response.put("routingNote", "Future escalations for completed enrollments can use mentor matching");
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
        }
    }

    private void validateAdminIfProvided(String requesterRole) {
        if (!isBlank(requesterRole) && !"ADMIN".equalsIgnoreCase(requesterRole.trim())) {
            throw new IllegalArgumentException("ADMIN role is required");
        }
    }

    private String defaultStatus(String status) {
        return isBlank(status) ? "ACTIVE" : status.trim().toUpperCase();
    }

    private String trimToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** Deleting a course also removes its class sections and enrollments. */
    private void publishCourseDeleted(String courseId) {
        publishAcademicEvent("COURSE_DELETED", "COURSE", courseId, "DELETED", courseId, null);
        publishAcademicEvent("CLASS_SECTION_DELETED", "CLASS_SECTION", courseId, "DELETED", courseId, null);
        publishAcademicEvent("ENROLLMENT_DELETED", "ENROLLMENT", courseId, "DELETED", courseId, null);
    }

    /** Lets every open admin academic screen refresh without a reload. */
    private void publishAcademicEvent(String eventType, String entityType, String entityId,
                                      String status, String courseId, String classId) {
        if (realtimeEvents == null) return;
        Map<String, Object> data = new LinkedHashMap<>();
        if (courseId != null) data.put("courseId", courseId);
        if (classId != null) data.put("classId", classId);
        realtimeEvents.publishToRoles(List.of("ADMIN"), eventType, entityType, entityId, status, data);
    }
}
