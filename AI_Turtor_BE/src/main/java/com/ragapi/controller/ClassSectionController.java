package com.ragapi.controller;

import com.ragapi.util.ErrorStatus;
import static com.ragapi.util.ValidationUtils.requireEnum;
import static com.ragapi.util.ValidationUtils.requireText;
import static com.ragapi.util.ValidationUtils.optionalMaxLength;
import static com.ragapi.util.ValidationUtils.SHORT_TEXT_MAX_LENGTH;
import static com.ragapi.util.TextSanitizer.normalizeAccentInsensitive;

import com.ragapi.dto.EnrollStudentsRequest;
import com.ragapi.dto.MentorImportResponse;
import com.ragapi.dto.StudentEnrollmentItem;
import com.ragapi.dto.PageResponse;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.administration.semester.SemesterRepository;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.course.StudentEnrollmentImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;


@RestController
@RequestMapping("/api")
@AllArgsConstructor
@Tag(name = "Class Sections", description = "Class section and student enrollment management APIs")
public class ClassSectionController {

    private final ClassSectionRepository classSectionRepository;
    private final CourseEnrollmentRepository courseEnrollmentRepository;
    private final StudentEnrollmentImportService studentEnrollmentImportService;
    private final ClassRosterService classRosterService;
    private final RealtimeEventService realtimeEvents;
    private final SemesterRepository semesterRepository;

    @PostMapping({"/academic/class-sections", "/admin/class-sections"})
    @Operation(summary = "Create or update a class section for one teacher")
    public ResponseEntity<?> saveClassSection(@RequestBody ClassSection request) {
        String validationError = validateClassSection(request);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(Map.of("error", validationError));
        }

        var existing = classSectionRepository
                .findByCourseIdAndClassId(request.getCourseId().trim(), request.getClassId().trim());
        boolean exists = existing.isPresent();
        String semesterError = validateSemester(request.getSemesterId(),
                existing.map(ClassSection::getSemesterId).orElse(null));
        if (semesterError != null) {
            return ResponseEntity.badRequest().body(Map.of("error", semesterError));
        }
        ClassSection saved = classSectionRepository.save(upsertClassSection(request));
        publishClassSectionEvent(exists ? "CLASS_SECTION_UPDATED" : "CLASS_SECTION_CREATED", saved.getCourseId(),
                saved.getClassId(), saved.getStatus());
        return ResponseEntity.ok(saved);
    }

    @PostMapping("/admin/courses/{courseId}/class-sections")
    @Operation(summary = "Create or update a class section for one course")
    public ResponseEntity<?> saveCourseClassSection(
            @PathVariable String courseId,
            @RequestBody ClassSection request
    ) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required"));
        }
        request.setCourseId(courseId);
        return saveClassSection(request);
    }
    @GetMapping({"/academic/courses/{courseId}/class-sections", "/courses/{courseId}/class-sections"})
    @Operation(summary = "List class sections by course")
    public ResponseEntity<List<ClassSection>> listCourseClassSections(@PathVariable String courseId) {
        return ResponseEntity.ok(classSectionRepository.findByCourseId(courseId));
    }

    @GetMapping({"/academic/courses/{courseId}/class-sections/{classId}", "/courses/{courseId}/class-sections/{classId}", "/admin/courses/{courseId}/class-sections/{classId}"})
    @Operation(summary = "Get class section detail")
    public ResponseEntity<?> getClassSection(
            @PathVariable String courseId,
            @PathVariable String classId
    ) {
        return classSectionRepository.findByCourseIdAndClassId(courseId, classId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "code", "CLASS_SECTION_NOT_FOUND",
                        "error", "CLASS_SECTION_NOT_FOUND",
                        "message", "Class section " + courseId + "/" + classId + " does not exist",
                        "courseId", courseId,
                        "classId", classId
                )));
    }

    @PutMapping({"/academic/courses/{courseId}/class-sections/{classId}", "/admin/courses/{courseId}/class-sections/{classId}"})
    @Operation(summary = "Update class section detail")
    public ResponseEntity<?> updateClassSection(
            @PathVariable String courseId,
            @PathVariable String classId,
            @RequestBody ClassSection request
    ) {
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Request body is required"));
        }
        request.setCourseId(courseId);
        request.setClassId(classId);
        return saveClassSection(request);
    }

    @DeleteMapping({"/academic/courses/{courseId}/class-sections/{classId}", "/admin/courses/{courseId}/class-sections/{classId}"})
    @Operation(summary = "Delete a class section when no students are enrolled")
    public ResponseEntity<?> deleteClassSection(
            @PathVariable String courseId,
            @PathVariable String classId
    ) {
        var found = classSectionRepository.findByCourseIdAndClassId(courseId, classId);
        if (found.isEmpty()) {
            return notFound("CLASS_SECTION_NOT_FOUND", "Class section " + courseId + "/" + classId + " does not exist");
        }
        ClassSection section = found.get();
        List<CourseEnrollment> enrollments = courseEnrollmentRepository.findByCourseIdAndClassId(courseId, classId);
        if (!enrollments.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "code", "CLASS_SECTION_HAS_STUDENTS",
                    "error", "CLASS_SECTION_HAS_STUDENTS",
                    "message", "Cannot delete class section because students are enrolled",
                    "studentCount", enrollments.size()
            ));
        }
        classSectionRepository.delete(section);
        publishClassSectionEvent("CLASS_SECTION_DELETED", courseId, classId, "DELETED");
        return ResponseEntity.ok(Map.of("status", "DELETED", "courseId", courseId, "classId", classId));
    }
    @GetMapping({"/academic/mentors/{teacherId}/class-sections", "/mentors/{teacherId}/class-sections", "/teachers/{teacherId}/classes"})
    @Operation(summary = "List class sections managed by one teacher or mentor")
    public ResponseEntity<List<ClassSection>> listTeacherClassSections(@PathVariable String teacherId) {
        return ResponseEntity.ok(classSectionRepository.findByTeacherId(teacherId));
    }

    @GetMapping({"/academic/courses/{courseId}/class-sections/{classId}/students", "/courses/{courseId}/class-sections/{classId}/students"})
    @Operation(summary = "List students enrolled in a class section")
    public ResponseEntity<?> listClassStudents(
            @PathVariable String courseId,
            @PathVariable String classId,
            @RequestParam(value = "teacherId", required = false) String teacherId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "query", required = false) String query,
            Authentication authentication
    ) {
        var section = classSectionRepository.findByCourseIdAndClassId(courseId, classId);
        if (section.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                    "success", false,
                    "status", "FAILED",
                    "code", "CLASS_SECTION_NOT_FOUND",
                    "error", "CLASS_SECTION_NOT_FOUND",
                    "message", "Class section " + courseId + "/" + classId + " does not exist. Please create class section and enroll students first.",
                    "courseId", courseId,
                    "classId", classId
            ));
        }
        // A teacher sees only their own class: the signed-in account decides, not the
        // teacherId query parameter, which is still honoured as an extra filter.
        String requesterId = authentication == null ? null : authentication.getName();
        boolean requesterIsTeacher = hasRole(authentication, "TEACHER") && !hasRole(authentication, "ADMIN")
                && !hasRole(authentication, "SENIOR_MENTOR");
        String sectionTeacherId = section.get().getTeacherId();
        if ((requesterIsTeacher && (isBlank(requesterId) || !requesterId.equals(sectionTeacherId)))
                || (!isBlank(teacherId) && !teacherId.equals(sectionTeacherId))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "This teacher is not assigned to the requested class section"));
        }

        List<CourseEnrollment> students = classRosterService.listClassStudents(courseId, classId);
        String safeQuery = normalizeAccentInsensitive(optionalMaxLength(query, "query", SHORT_TEXT_MAX_LENGTH));
        if (!safeQuery.isBlank()) {
            students = students.stream()
                    .filter(student -> Stream.of(
                                    student.getStudentId(),
                                    student.getStudentName(),
                                    student.getStudentEmail()
                            )
                            .filter(value -> value != null && !value.isBlank())
                            .anyMatch(value -> normalizeAccentInsensitive(value).contains(safeQuery)))
                    .toList();
        }
        PageResponse<CourseEnrollment> studentPage = page == null && size == null && safeQuery.isBlank()
                ? PageResponse.unpaged(students)
                : PageResponse.from(students, page, size);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("courseId", courseId);
        response.put("classId", classId);
        response.put("teacherId", section.get().getTeacherId());
        response.put("count", studentPage.getTotalElements());
        response.put("students", studentPage.getContent());
        response.put("page", studentPage.getPage());
        response.put("size", studentPage.getSize());
        response.put("totalElements", studentPage.getTotalElements());
        response.put("totalPages", studentPage.getTotalPages());
        return ResponseEntity.ok(response);
    }

    @PostMapping({"/academic/enrollments", "/admin/enrollments"})
    @Operation(summary = "Create or update one student enrollment")
    public ResponseEntity<?> saveEnrollment(@RequestBody CourseEnrollment request) {
        String validationError = validateEnrollment(request);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(Map.of("error", validationError));
        }
        try {
            return ResponseEntity.ok(saveEnrollmentEntity(request));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
        }
    }

    @PostMapping({"/admin/class-sections/{courseId}/{classId}/students", "/courses/{courseId}/class-sections/{classId}/students"})
    @Operation(summary = "Enroll multiple students into a class section from JSON")
    public ResponseEntity<?> enrollStudents(
            @PathVariable String courseId,
            @PathVariable String classId,
            @RequestBody EnrollStudentsRequest request
    ) {
        if (request == null || request.getStudents() == null || request.getStudents().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "students must not be empty"));
        }

        List<CourseEnrollment> saved = new ArrayList<>();
        Set<String> seenStudentIds = new HashSet<>();
        for (StudentEnrollmentItem student : request.getStudents()) {
            if (student == null || isBlank(student.getStudentId())) {
                return ResponseEntity.badRequest().body(Map.of("error", "studentId is required for every student"));
            }
            String safeStudentId = requireText(student.getStudentId(), "studentId");
            if (!seenStudentIds.add(safeStudentId)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Duplicate studentId in request: " + safeStudentId));
            }
            CourseEnrollment enrollment = CourseEnrollment.builder()
                    .studentId(safeStudentId)
                    .studentCode(trimToNull(student.getStudentCode()))
                    .studentName(trimToNull(student.getStudentName()))
                    .studentEmail(trimToNull(student.getStudentEmail()))
                    .studentPhone(trimToNull(student.getStudentPhone()))
                    .courseId(courseId)
                    .courseName(trimToNull(request.getCourseName()))
                    .classId(classId)
                    .className(trimToNull(request.getClassName()))
                    .status(defaultStatus(request.getStatus()))
                    .build();
            saved.add(saveEnrollmentEntity(enrollment));
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("courseId", courseId);
        response.put("classId", classId);
        response.put("count", saved.size());
        response.put("students", saved);
        return ResponseEntity.ok(response);
    }

    @PostMapping(
            value = {"/admin/class-sections/{courseId}/{classId}/students/import", "/courses/{courseId}/class-sections/{classId}/students/import"},
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @Operation(summary = "Import students into a class section from Excel .xlsx")
    public ResponseEntity<?> importStudentsFromExcel(
            @PathVariable String courseId,
            @PathVariable String classId,
            @Parameter(description = "Excel file (.xlsx or .xls)", required = true, schema = @Schema(type = "string", format = "binary"))
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "courseName", required = false) String courseName,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "dryRun", defaultValue = "false") boolean dryRun
    ) {
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.endsWith(".xlsx") && !filename.endsWith(".xls"))) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "Only Excel files are supported (.xlsx or .xls)"));
        }
        if (file.getSize() > 5 * 1024 * 1024) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", "File is too large. Maximum size is 5MB"));
        }

        MentorImportResponse response = studentEnrollmentImportService.importStudents(
                file,
                courseId,
                classId,
                courseName,
                status,
                dryRun
        );
        if (Boolean.TRUE.equals(response.getSuccess())
                && !dryRun
                && response.getSuccessCount() != null
                && response.getSuccessCount() > 0) {
            publishEnrollmentImport(courseId, classId, response.getSuccessCount());
        }
        return Boolean.TRUE.equals(response.getSuccess())
                ? ResponseEntity.ok(response)
                : ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @GetMapping({"/admin/class-sections/students/import/template", "/courses/class-sections/students/import/template"})
    @Operation(summary = "Get student enrollment Excel template specification")
    public ResponseEntity<?> getStudentImportTemplateSpec() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("format", "Excel format (.xlsx)");
        response.put("downloadUrl", "/api/admin/class-sections/students/import/template.xlsx");
        response.put("columns", studentEnrollmentImportService.getTemplateColumns());
        response.put("note", "Student ID should match the studentId used by AI Tutor. If Student ID is blank, Email must match an existing registered user.");
        return ResponseEntity.ok(response);
    }

    @GetMapping(value = {"/admin/class-sections/students/import/template.xlsx", "/courses/class-sections/students/import/template.xlsx"})
    @Operation(summary = "Download generated student enrollment Excel template")
    public ResponseEntity<?> downloadStudentImportTemplate() {
        try {
            byte[] workbook = studentEnrollmentImportService.buildTemplateWorkbook();
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                            .filename("student-enrollment-template.xlsx")
                            .build()
                            .toString())
                    .body(workbook);
        } catch (Exception e) {
            return ResponseEntity.status(ErrorStatus.of(e))
                    .body(Map.of("error", "Cannot generate template: " + e.getMessage()));
        }
    }

    @GetMapping({"/academic/enrollments/{enrollmentId}", "/admin/enrollments/{enrollmentId}"})
    @Operation(summary = "Get one student enrollment")
    public ResponseEntity<?> getEnrollment(@PathVariable String enrollmentId) {
        return courseEnrollmentRepository.findById(enrollmentId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "code", "ENROLLMENT_NOT_FOUND",
                        "error", "ENROLLMENT_NOT_FOUND",
                        "message", "Enrollment " + enrollmentId + " does not exist"
                )));
    }

    @PutMapping({"/academic/enrollments/{enrollmentId}", "/admin/enrollments/{enrollmentId}"})
    @Operation(summary = "Update one student enrollment")
    public ResponseEntity<?> updateEnrollment(
            @PathVariable String enrollmentId,
            @RequestBody CourseEnrollment request
    ) {
        String validationError = validateEnrollment(request);
        if (validationError != null) {
            return ResponseEntity.badRequest().body(Map.of("error", validationError));
        }
        var found = courseEnrollmentRepository.findById(enrollmentId);
        if (found.isEmpty()) {
            return notFound("ENROLLMENT_NOT_FOUND", "Enrollment " + enrollmentId + " does not exist");
        }
        CourseEnrollment enrollment = found.get();
        applyEnrollmentUpdate(enrollment, request);
        CourseEnrollment saved = courseEnrollmentRepository.save(enrollment);
        publishEnrollmentEvent("ENROLLMENT_UPDATED", saved);
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping({"/academic/enrollments/{enrollmentId}", "/admin/enrollments/{enrollmentId}"})
    @Operation(summary = "Delete one student enrollment")
    public ResponseEntity<?> deleteEnrollment(@PathVariable String enrollmentId) {
        var found = courseEnrollmentRepository.findById(enrollmentId);
        if (found.isEmpty()) {
            return notFound("ENROLLMENT_NOT_FOUND", "Enrollment " + enrollmentId + " does not exist");
        }
        CourseEnrollment enrollment = found.get();
        courseEnrollmentRepository.delete(enrollment);
        publishEnrollmentEvent("ENROLLMENT_DELETED", enrollment);
        return ResponseEntity.ok(Map.of("status", "DELETED", "enrollmentId", enrollmentId));
    }

    private static ResponseEntity<Map<String, Object>> notFound(String code, String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                "code", code,
                "error", code,
                "message", message
        ));
    }

    @DeleteMapping({"/admin/class-sections/{courseId}/{classId}/students/{studentId}", "/courses/{courseId}/class-sections/{classId}/students/{studentId}"})
    @Operation(summary = "Remove one student from a class section")
    public ResponseEntity<?> removeStudentFromClass(
            @PathVariable String courseId,
            @PathVariable String classId,
            @PathVariable String studentId
    ) {
        var found = classRosterService.findClassEnrollment(studentId, courseId, classId);
        if (found.isEmpty()) {
            return notFound("ENROLLMENT_NOT_FOUND",
                    "Student " + studentId + " is not enrolled in " + courseId + "/" + classId);
        }
        CourseEnrollment enrollment = found.get();
        courseEnrollmentRepository.delete(enrollment);
        publishEnrollmentEvent("ENROLLMENT_DELETED", enrollment);
        return ResponseEntity.ok(Map.of(
                "status", "DELETED",
                "studentId", studentId,
                "courseId", courseId,
                "classId", classId
        ));
    }
    @GetMapping({"/admin/enrollments", "/academic/enrollments"})
    @Operation(summary = "Admin lookup of enrollments, optionally filtered by course, class, status or student text")
    public ResponseEntity<List<CourseEnrollment>> listEnrollments(
            @RequestParam(value = "courseId", required = false) String courseId,
            @RequestParam(value = "classId", required = false) String classId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "query", required = false) String query
    ) {
        String safeCourseId = trimToNull(courseId);
        String safeClassId = trimToNull(classId);
        List<CourseEnrollment> enrollments;
        if (safeCourseId != null && safeClassId != null) {
            enrollments = courseEnrollmentRepository.findByCourseIdAndClassId(safeCourseId, safeClassId);
        } else if (safeCourseId != null) {
            enrollments = courseEnrollmentRepository.findByCourseId(safeCourseId);
        } else {
            enrollments = courseEnrollmentRepository.findAll();
        }

        String safeStatus = trimToNull(status);
        String safeQuery = normalizeAccentInsensitive(optionalMaxLength(query, "query", SHORT_TEXT_MAX_LENGTH));
        // Read only: rows of deleted or staff accounts are hidden, never deleted here.
        List<CourseEnrollment> matching = enrollments.stream()
                .filter(item -> safeClassId == null || safeClassId.equalsIgnoreCase(item.getClassId()))
                .filter(item -> safeStatus == null || safeStatus.equalsIgnoreCase(isBlank(item.getStatus()) ? "ACTIVE" : item.getStatus().trim()))
                .toList();
        List<CourseEnrollment> result = classRosterService.readableRoster(matching).stream()
                .filter(item -> safeQuery.isBlank() || Stream.of(
                                item.getStudentId(),
                                item.getStudentCode(),
                                item.getStudentName(),
                                item.getStudentEmail()
                        )
                        .filter(value -> value != null && !value.isBlank())
                        .anyMatch(value -> normalizeAccentInsensitive(value).contains(safeQuery)))
                .sorted(Comparator
                        .comparing((CourseEnrollment item) -> String.valueOf(item.getStudentName()).toLowerCase())
                        .thenComparing(item -> String.valueOf(item.getCourseId()))
                        .thenComparing(item -> String.valueOf(item.getClassId())))
                .toList();
        return ResponseEntity.ok(result);
    }

    @GetMapping({"/academic/students/{studentId}/enrollments", "/students/{studentId}/enrollments", "/students/{studentId}/courses"})
    @Operation(summary = "List courses and class sections enrolled by one student")
    public ResponseEntity<List<CourseEnrollment>> listStudentEnrollments(@PathVariable String studentId) {
        return ResponseEntity.ok(courseEnrollmentRepository.findByStudentId(studentId));
    }

    private ClassSection upsertClassSection(ClassSection request) {
        ClassSection section = classSectionRepository
                .findByCourseIdAndClassId(request.getCourseId().trim(), request.getClassId().trim())
                .orElseGet(() -> ClassSection.builder()
                        .id(UUID.randomUUID().toString())
                        .createdAt(LocalDateTime.now())
                        .build());

        section.setCourseId(request.getCourseId().trim());
        section.setCourseName(trimToNull(request.getCourseName()));
        section.setClassId(request.getClassId().trim());
        section.setClassName(trimToNull(request.getClassName()));
        section.setTeacherId(request.getTeacherId().trim());
        section.setTeacherName(trimToNull(request.getTeacherName()));
        section.setTeacherEmail(trimToNull(request.getTeacherEmail()));
        section.setSemesterId(trimToNull(request.getSemesterId()));
        section.setStatus(defaultStatus(request.getStatus()));
        section.setStartedAt(request.getStartedAt());
        section.setEndedAt(request.getEndedAt());
        section.setUpdatedAt(LocalDateTime.now());
        return section;
    }

    private CourseEnrollment saveEnrollmentEntity(CourseEnrollment request) {
        var existing = courseEnrollmentRepository.findByStudentIdAndCourseIdAndClassId(
                request.getStudentId().trim(),
                request.getCourseId().trim(),
                request.getClassId().trim()
        );
        CourseEnrollment enrollment = existing.orElseGet(() -> CourseEnrollment.builder()
                        .id(UUID.randomUUID().toString())
                        .createdAt(LocalDateTime.now())
                        .enrolledAt(LocalDateTime.now())
                        .build());

        enrollment.setStudentId(request.getStudentId().trim());
        enrollment.setStudentCode(trimToNull(request.getStudentCode()));
        enrollment.setStudentName(trimToNull(request.getStudentName()));
        enrollment.setStudentEmail(trimToNull(request.getStudentEmail()));
        enrollment.setStudentPhone(trimToNull(request.getStudentPhone()));
        classRosterService.copyProfileOnto(enrollment);
        classRosterService.rejectIfStaffAccount(enrollment);
        enrollment.setCourseId(request.getCourseId().trim());
        enrollment.setCourseName(trimToNull(request.getCourseName()));
        enrollment.setClassId(request.getClassId().trim());
        enrollment.setClassName(trimToNull(request.getClassName()));
        enrollment.setStatus(defaultStatus(request.getStatus()));
        enrollment.setCompletedAt(request.getCompletedAt());
        enrollment.setUpdatedAt(LocalDateTime.now());
        CourseEnrollment saved = courseEnrollmentRepository.save(enrollment);
        publishEnrollmentEvent(existing.isPresent() ? "ENROLLMENT_UPDATED" : "ENROLLMENT_CREATED", saved);
        return saved;
    }

    private void publishClassSectionEvent(String eventType, String courseId, String classId, String status) {
        Map<String, Object> data = new LinkedHashMap<>();
        putIfPresent(data, "courseId", courseId);
        putIfPresent(data, "classId", classId);
        realtimeEvents.publishToRoles(
                List.of("ADMIN"),
                eventType,
                "CLASS_SECTION",
                courseId + "/" + classId,
                status,
                data
        );
    }

    private void publishEnrollmentEvent(String eventType, CourseEnrollment enrollment) {
        if (enrollment == null) return;
        Map<String, Object> data = new LinkedHashMap<>();
        putIfPresent(data, "studentId", enrollment.getStudentId());
        putIfPresent(data, "courseId", enrollment.getCourseId());
        putIfPresent(data, "classId", enrollment.getClassId());
        realtimeEvents.publishToRoles(
                List.of("ADMIN"),
                eventType,
                "ENROLLMENT",
                enrollment.getId(),
                enrollment.getStatus(),
                data
        );
    }

    private void publishEnrollmentImport(String courseId, String classId, int count) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("courseId", courseId);
        data.put("classId", classId);
        data.put("count", count);
        realtimeEvents.publishToRoles(
                List.of("ADMIN"),
                "ENROLLMENT_CREATED",
                "ENROLLMENT_IMPORT",
                UUID.randomUUID().toString(),
                "IMPORTED",
                data
        );
    }

    private void putIfPresent(Map<String, Object> data, String key, String value) {
        if (value != null && !value.isBlank()) data.put(key, value);
    }


    private void applyEnrollmentUpdate(CourseEnrollment enrollment, CourseEnrollment request) {
        enrollment.setStudentId(request.getStudentId().trim());
        enrollment.setStudentCode(trimToNull(request.getStudentCode()));
        enrollment.setStudentName(trimToNull(request.getStudentName()));
        enrollment.setStudentEmail(trimToNull(request.getStudentEmail()));
        enrollment.setStudentPhone(trimToNull(request.getStudentPhone()));
        classRosterService.copyProfileOnto(enrollment);
        classRosterService.rejectIfStaffAccount(enrollment);
        enrollment.setCourseId(request.getCourseId().trim());
        enrollment.setCourseName(trimToNull(request.getCourseName()));
        enrollment.setClassId(request.getClassId().trim());
        enrollment.setClassName(trimToNull(request.getClassName()));
        enrollment.setStatus(defaultStatus(request.getStatus()));
        enrollment.setCompletedAt(request.getCompletedAt());
        enrollment.setUpdatedAt(LocalDateTime.now());
    }
    private String validateClassSection(ClassSection request) {
        try {
            if (request == null) return "Request body is required";
            requireText(request.getCourseId(), "courseId");
            requireText(request.getClassId(), "classId");
            requireText(request.getTeacherId(), "teacherId");
            defaultStatus(request.getStatus());
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    /** A new or changed term must exist; an old value kept as it is (data from before 19/11) is accepted. */
    private String validateSemester(String requested, String stored) {
        String semesterId = trimToNull(requested);
        if (semesterId == null || semesterId.equals(stored) || semesterRepository.existsByCode(semesterId)) {
            return null;
        }
        return "Học kỳ " + semesterId + " không tồn tại.";
    }

    private String validateEnrollment(CourseEnrollment request) {
        try {
            if (request == null) return "Request body is required";
            requireText(request.getStudentId(), "studentId");
            requireText(request.getCourseId(), "courseId");
            requireText(request.getClassId(), "classId");
            defaultStatus(request.getStatus());
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    private String defaultStatus(String status) {
        if (isBlank(status)) {
            return "ACTIVE";
        }
        return requireEnum(status, "status", "ACTIVE", "INACTIVE", "COMPLETED", "DROPPED");
    }

    private String trimToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
