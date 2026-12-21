package com.ragapi.config;

import com.ragapi.administration.audit.AdminAuditWriter;
import com.ragapi.administration.common.AdministrationConfig;
import com.ragapi.administration.semester.SemesterRepository;
import com.ragapi.controller.ClassSectionController;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.course.StudentEnrollmentImportService;
import com.ragapi.service.auth.ActiveSessionService;
import com.ragapi.service.auth.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Adding or removing students in a class is an admin task. The /api/courses/... aliases of
 * those endpoints used to be open to any signed-in user (a student could remove anyone).
 */
@WebMvcTest(controllers = ClassSectionController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, AdministrationConfig.class})
@TestPropertySource(properties = "security.swagger.password=test-only")
class ClassRosterSecurityTest {

    private static final String REMOVE = "/api/courses/PRO192/class-sections/SE1832/students/student-9";
    private static final String ADD = "/api/courses/PRO192/class-sections/SE1832/students";
    private static final String IMPORT = "/api/courses/PRO192/class-sections/SE1832/students/import";

    @Autowired
    private MockMvc mvc;

    @MockBean private JwtService jwtService;
    @MockBean private ActiveSessionService activeSessions;
    @MockBean private EmbeddingService embeddingService;
    @MockBean private ClassSectionRepository classSectionRepository;
    @MockBean private CourseEnrollmentRepository courseEnrollmentRepository;
    @MockBean private StudentEnrollmentImportService studentEnrollmentImportService;
    @MockBean private ClassRosterService classRosterService;
    @MockBean private RealtimeEventService realtimeEvents;
    @MockBean private SemesterRepository semesterRepository;
    @MockBean private AdminAuditWriter auditWriter;

    @BeforeEach
    void tokens() {
        when(activeSessions.isActive(anyString(), any())).thenReturn(true);
        when(jwtService.validateAndParse("student")).thenReturn(Map.of("userId", "student-1", "role", "STUDENT", "sid", "s"));
        when(jwtService.validateAndParse("teacher")).thenReturn(Map.of("userId", "teacher-1", "role", "TEACHER", "sid", "s"));
        when(jwtService.validateAndParse("admin")).thenReturn(Map.of("userId", "admin-1", "role", "ADMIN", "sid", "s"));
    }

    @Test
    void studentAndTeacherCannotChangeAClassRoster() throws Exception {
        for (String token : new String[]{"student", "teacher"}) {
            mvc.perform(delete(REMOVE).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mvc.perform(post(ADD).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"studentIds\":[\"student-9\"]}"))
                    .andExpect(status().isForbidden());
            mvc.perform(multipart(IMPORT)
                            .file(new MockMultipartFile("file", "s.xlsx", "application/octet-stream", new byte[]{1}))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void signedOutCallIsUnauthorized() throws Exception {
        mvc.perform(delete(REMOVE)).andExpect(status().isUnauthorized());
    }

    @Test
    void adminPassesTheSecurityRule() throws Exception {
        int code = mvc.perform(delete(REMOVE).header("Authorization", "Bearer admin"))
                .andReturn().getResponse().getStatus();
        if (code == 401 || code == 403) {
            throw new AssertionError("admin was blocked with " + code);
        }
    }
}
