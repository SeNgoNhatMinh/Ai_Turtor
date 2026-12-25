package com.ragapi.controller;

import com.ragapi.config.JwtAuthenticationFilter;
import com.ragapi.config.SecurityConfig;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.auth.ActiveSessionService;
import com.ragapi.service.auth.JwtService;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.course.StudentEnrollmentImportService;
import com.ragapi.service.notification.RealtimeEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Who may read and change class rosters, through both the /api/admin paths and the
 * /api/courses aliases. Uses the real SecurityConfig and JWT filter; only token parsing
 * and the repositories are mocked, with made-up test IDs.
 */
@WebMvcTest(controllers = ClassSectionController.class, properties = "security.swagger.password=test-only-password")
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, com.ragapi.administration.common.AdministrationConfig.class})
class ClassRosterSecurityTest {

    private static final String COURSE = "TST101";
    private static final String CLASS = "TST-A";
    private static final String OWNER_TEACHER = "teacher-owner";

    @Autowired private MockMvc mvc;

    @MockBean private JwtService jwtService;
    @MockBean private ActiveSessionService activeSessionService;
    @MockBean private EmbeddingService embeddingService;
    @MockBean private ClassSectionRepository classSectionRepository;
    @MockBean private CourseEnrollmentRepository courseEnrollmentRepository;
    @MockBean private StudentEnrollmentImportService studentEnrollmentImportService;
    @MockBean private ClassRosterService classRosterService;
    // The admin audit interceptor is a WebMvcConfigurer, so the slice loads it.
    @MockBean private com.ragapi.administration.audit.AdminAuditWriter adminAuditWriter;
    @MockBean private com.ragapi.administration.semester.SemesterRepository semesterRepository;
    @MockBean private RealtimeEventService realtimeEventService;

    @BeforeEach
    void setUp() {
        for (String[] user : new String[][]{
                {"admin-token", "admin-1", "ADMIN"},
                {"senior-token", "senior-1", "SENIOR_MENTOR"},
                {"owner-token", OWNER_TEACHER, "TEACHER"},
                {"other-teacher-token", "teacher-other", "TEACHER"},
                {"student-token", "student-1", "STUDENT"}}) {
            when(jwtService.validateAndParse(user[0])).thenReturn(Map.of("userId", user[1], "role", user[2], "sid", "s"));
        }
        when(activeSessionService.isActive(anyString(), any())).thenReturn(true);
        when(classSectionRepository.findByCourseIdAndClassId(COURSE, CLASS)).thenReturn(Optional.of(
                ClassSection.builder().courseId(COURSE).classId(CLASS).teacherId(OWNER_TEACHER).build()));
        when(classRosterService.listClassStudents(COURSE, CLASS)).thenReturn(List.of());
        when(classRosterService.readableRoster(anyList())).thenReturn(List.of());
    }

    private String roster() {
        return "/api/courses/" + COURSE + "/class-sections/" + CLASS + "/students";
    }

    @Test
    void guestsGet401AndStudentsGet403OnRosterAliases() throws Exception {
        mvc.perform(get(roster())).andExpect(status().isUnauthorized());
        mvc.perform(get(roster()).header("Authorization", "Bearer student-token")).andExpect(status().isForbidden());
        mvc.perform(post(roster()).header("Authorization", "Bearer student-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"students\":[{\"studentId\":\"student-1\"}]}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(roster() + "/student-2").header("Authorization", "Bearer student-token"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(roster() + "/student-2").header("Authorization", "Bearer owner-token"))
                .andExpect(status().isForbidden());
        verify(courseEnrollmentRepository, never()).delete(any(CourseEnrollment.class));
        verify(courseEnrollmentRepository, never()).save(any(CourseEnrollment.class));
    }

    @Test
    void teachersReadOnlyTheirOwnClassWhateverTeacherIdTheySend() throws Exception {
        mvc.perform(get(roster()).header("Authorization", "Bearer owner-token")).andExpect(status().isOk());
        mvc.perform(get(roster()).header("Authorization", "Bearer other-teacher-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get(roster()).param("teacherId", OWNER_TEACHER)
                        .header("Authorization", "Bearer other-teacher-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get(roster()).header("Authorization", "Bearer senior-token")).andExpect(status().isOk());
        mvc.perform(get(roster()).header("Authorization", "Bearer admin-token")).andExpect(status().isOk());
    }

    @Test
    void adminRemovesByTripleOnBothPathsAndGets404WhenMissing() throws Exception {
        CourseEnrollment row = CourseEnrollment.builder()
                .id("e-1").studentId("student-2").courseId(COURSE).classId(CLASS).build();
        when(classRosterService.findClassEnrollment("student-2", COURSE, CLASS)).thenReturn(Optional.of(row));
        when(classRosterService.findClassEnrollment("missing", COURSE, CLASS)).thenReturn(Optional.empty());

        mvc.perform(delete(roster() + "/student-2").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/admin/class-sections/" + COURSE + "/" + CLASS + "/students/missing")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isNotFound());
        verify(courseEnrollmentRepository).delete(row);
    }

    @Test
    void enrollmentLookupIsAdminOnlyAndNeverWrites() throws Exception {
        when(courseEnrollmentRepository.findByCourseId(COURSE)).thenReturn(List.of(CourseEnrollment.builder()
                .id("e-1").studentId("student-2").courseId(COURSE).classId(CLASS).build()));

        mvc.perform(get("/api/admin/enrollments").param("courseId", COURSE)
                        .header("Authorization", "Bearer owner-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/enrollments").param("courseId", COURSE).param("query", "x")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());

        verify(courseEnrollmentRepository, never()).delete(any(CourseEnrollment.class));
        verify(courseEnrollmentRepository, never()).save(any(CourseEnrollment.class));
    }

    @Test
    void missingEnrollmentOrClassGives404NotA400() throws Exception {
        when(courseEnrollmentRepository.findById("nope")).thenReturn(Optional.empty());
        when(classSectionRepository.findByCourseIdAndClassId(COURSE, "NOPE")).thenReturn(Optional.empty());

        mvc.perform(delete("/api/admin/enrollments/nope").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/admin/courses/" + COURSE + "/class-sections/NOPE")
                        .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isNotFound());
    }
}
