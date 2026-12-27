package com.ragapi.administration;

import com.ragapi.administration.accounts.DeletedAccountsController;
import com.ragapi.administration.accounts.DeletedAccountsService;
import com.ragapi.administration.accounts.StudentAccountImportController;
import com.ragapi.administration.accounts.StudentAccountImportService;
import com.ragapi.administration.announcement.AnnouncementController;
import com.ragapi.administration.announcement.AnnouncementService;
import com.ragapi.administration.audit.AdminAuditController;
import com.ragapi.administration.audit.AdminAuditLog;
import com.ragapi.administration.audit.AdminAuditService;
import com.ragapi.administration.audit.AdminAuditWriter;
import com.ragapi.administration.common.AdminConflictException;
import com.ragapi.administration.common.AdministrationConfig;
import com.ragapi.administration.common.TooManyRequestsException;
import com.ragapi.administration.outreach.OutreachController;
import com.ragapi.administration.outreach.OutreachModels.Sent;
import com.ragapi.administration.outreach.OutreachService;
import com.ragapi.administration.passwordreset.PasswordResetRequestController;
import com.ragapi.administration.passwordreset.PasswordResetRequestService;
import com.ragapi.administration.semester.SemesterController;
import com.ragapi.administration.semester.SemesterRepository;
import com.ragapi.administration.semester.SemesterService;
import com.ragapi.administration.teaching.TeachingLoadController;
import com.ragapi.administration.teaching.TeachingLoadService;
import com.ragapi.config.JwtAuthenticationFilter;
import com.ragapi.config.SecurityConfig;
import com.ragapi.controller.ClassSectionController;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.service.auth.ActiveSessionService;
import com.ragapi.service.auth.JwtService;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.course.StudentEnrollmentImportService;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.notification.RealtimeEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin management APIs through the real security rules, error advice and audit interceptor. */
@WebMvcTest(controllers = {
        SemesterController.class, AnnouncementController.class, AdminAuditController.class,
        DeletedAccountsController.class, TeachingLoadController.class, StudentAccountImportController.class,
        ClassSectionController.class, PasswordResetRequestController.class, OutreachController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, AdministrationConfig.class})
@TestPropertySource(properties = "security.swagger.password=test-only")
class AdministrationWebTest {

    @Autowired private MockMvc mvc;

    @MockBean private JwtService jwtService;
    @MockBean private ActiveSessionService activeSessions;
    @MockBean private EmbeddingService embeddingService;
    @MockBean private SemesterService semesterService;
    @MockBean private SemesterRepository semesterRepository;
    @MockBean private AnnouncementService announcementService;
    @MockBean private AdminAuditService auditService;
    @MockBean private AdminAuditWriter auditWriter;
    @MockBean private DeletedAccountsService deletedAccountsService;
    @MockBean private TeachingLoadService teachingLoadService;
    @MockBean private StudentAccountImportService importService;
    @MockBean private ClassSectionRepository classSectionRepository;
    @MockBean private CourseEnrollmentRepository courseEnrollmentRepository;
    @MockBean private StudentEnrollmentImportService studentEnrollmentImportService;
    @MockBean private ClassRosterService classRosterService;
    @MockBean private RealtimeEventService realtimeEvents;
    @MockBean private PasswordResetRequestService passwordResetService;
    @MockBean private OutreachService outreachService;

    @BeforeEach
    void tokens() {
        when(activeSessions.isActive(anyString(), any())).thenReturn(true);
        when(jwtService.validateAndParse("student")).thenReturn(Map.of("userId", "student-1", "role", "STUDENT", "sid", "s"));
        when(jwtService.validateAndParse("teacher")).thenReturn(Map.of("userId", "teacher-1", "role", "TEACHER", "sid", "s"));
        when(jwtService.validateAndParse("admin")).thenReturn(Map.of("userId", "admin-1", "role", "ADMIN", "sid", "s"));
        when(auditWriter.person("student-9")).thenReturn(Optional.of(
                User.builder().id("student-9").fullName("Nguyễn Văn An").studentCode("SE123456").build()));
    }

    @Test
    void adminPagesAreClosedToOtherRoles() throws Exception {
        for (String path : List.of("/api/admin/semesters", "/api/admin/announcements", "/api/admin/audit-logs",
                "/api/admin/deleted-accounts", "/api/admin/teaching-load", "/api/admin/outreach",
                "/api/admin/student-accounts/import/template.xlsx")) {
            mvc.perform(get(path).header("Authorization", "Bearer teacher")).andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization", "Bearer student")).andExpect(status().isForbidden());
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void aMessageToAStudentIsAdminOnlyAndLogged() throws Exception {
        String path = "/api/admin/outreach/students/student-9/message";
        String body = "{\"text\":\"Em vào học lại nhé\"}";
        mvc.perform(post(path).header("Authorization", "Bearer teacher")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        verify(outreachService, never()).messageStudent(anyString(), anyString());

        when(outreachService.messageStudent("student-9", "Em vào học lại nhé"))
                .thenReturn(new Sent("student-9", "Em vào học lại nhé", null, null));
        mvc.perform(post(path).header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetId").value("student-9"));
        ArgumentCaptor<AdminAuditLog> log = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(auditWriter, timeout(2000)).write(log.capture());
        assertThat(log.getValue().getLabel()).isEqualTo("Nhắn tin cho sinh viên");
        assertThat(log.getValue().getTargetName()).contains("Nguyễn Văn An");

        when(outreachService.remindTeacher("q1")).thenThrow(new AdminConflictException("Câu hỏi này đã đóng, không cần nhắc nữa."));
        mvc.perform(post("/api/admin/outreach/questions/q1/remind").header("Authorization", "Bearer admin"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Câu hỏi này đã đóng, không cần nhắc nữa."));
    }

    @Test
    void everySignedInUserReadsTheirAnnouncements() throws Exception {
        when(announcementService.forUser(any(), any())).thenReturn(List.of());
        mvc.perform(get("/api/announcements/me").header("Authorization", "Bearer student"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.announcements").isArray());
        mvc.perform(get("/api/announcements/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void conflictAndValidationMessagesReachTheAdmin() throws Exception {
        when(semesterService.create(any(), anyString())).thenThrow(new AdminConflictException("Mã học kỳ FA26 đã tồn tại."));
        mvc.perform(post("/api/admin/semesters").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"FA26\",\"name\":\"Fall 2026\",\"startDate\":\"2026-09-01\",\"endDate\":\"2026-12-31\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Mã học kỳ FA26 đã tồn tại."));

        doThrow(new IllegalArgumentException("Ngày kết thúc phải sau ngày bắt đầu."))
                .when(semesterService).delete("FA26");
        mvc.perform(delete("/api/admin/semesters/FA26").header("Authorization", "Bearer admin"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Ngày kết thúc phải sau ngày bắt đầu."));

        mvc.perform(post("/api/admin/semesters").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"startDate\":\"not a date\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Dữ liệu gửi lên không đúng định dạng."));
    }

    @Test
    void aClassCannotPointToATermThatDoesNotExist() throws Exception {
        when(semesterRepository.existsByCode("FA99")).thenReturn(false);
        when(classSectionRepository.findByCourseIdAndClassId("PRO192", "SE1832")).thenReturn(Optional.empty());
        mvc.perform(post("/api/admin/class-sections").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"PRO192\",\"classId\":\"SE1832\",\"teacherId\":\"t-1\",\"semesterId\":\"FA99\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Học kỳ FA99 không tồn tại."));
        verify(classSectionRepository, never()).save(any());
    }

    @Test
    void anOldTermValueKeptAsItIsStillSaves() throws Exception {
        ClassSection stored = ClassSection.builder().id("c-1").courseId("PRJ301").classId("SE1840")
                .teacherId("t-1").semesterId("SEM5").build();
        when(classSectionRepository.findByCourseIdAndClassId("PRJ301", "SE1840")).thenReturn(Optional.of(stored));
        when(classSectionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        mvc.perform(put("/api/admin/courses/PRJ301/class-sections/SE1840").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teacherId\":\"t-2\",\"semesterId\":\"SEM5\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semesterId").value("SEM5"))
                .andExpect(jsonPath("$.teacherId").value("t-2"));
    }

    @Test
    void anAdminChangeIsWrittenToTheAuditLog() throws Exception {
        mvc.perform(delete("/api/admin/class-sections/PRO192/SE1832/students/student-9")
                        .header("Authorization", "Bearer admin"))
                .andExpect(status().is4xxClientError());

        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(auditWriter, timeout(1000)).write(captor.capture());
        AdminAuditLog entry = captor.getValue();
        assertThat(entry.getLabel()).isEqualTo("Xóa sinh viên khỏi lớp");
        assertThat(entry.getTargetType()).isEqualTo("ENROLLMENT");
        assertThat(entry.getAction()).isEqualTo("DELETE");
        assertThat(entry.getActorId()).isEqualTo("admin-1");
        assertThat(entry.getTargetId()).isEqualTo("PRO192 / SE1832 / student-9");
        assertThat(entry.getTargetName()).isEqualTo("Nguyễn Văn An (SE123456)");
        assertThat(entry.isSuccess()).isFalse();
        assertThat(entry.getStatusCode()).isEqualTo(404);
    }

    @Test
    void aDeletedAnnouncementIsLoggedWithItsTitle() throws Exception {
        when(auditWriter.announcementTitle("n-1")).thenReturn(Optional.of("Bảo trì hệ thống"));
        mvc.perform(delete("/api/admin/announcements/n-1").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk());

        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(auditWriter, timeout(1000)).write(captor.capture());
        assertThat(captor.getValue().getLabel()).isEqualTo("Xóa thông báo");
        assertThat(captor.getValue().getTargetName()).isEqualTo("Bảo trì hệ thống");
        assertThat(captor.getValue().getTargetId()).isEqualTo("n-1");
    }

    @Test
    void anyoneCanSendAForgotPasswordRequestButOnlyTheAdminSeesThem() throws Exception {
        mvc.perform(post("/api/password-reset-requests").header("X-Forwarded-For", "9.9.9.9, 10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"account\":\"SE123456\",\"contact\":\"an@gmail.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(true))
                .andExpect(jsonPath("$.message").value(PasswordResetRequestService.SENT_MESSAGE));
        verify(passwordResetService).submit(any(), org.mockito.ArgumentMatchers.eq("9.9.9.9"));

        mvc.perform(get("/api/password-reset-requests")).andExpect(status().isUnauthorized());
        for (String path : List.of("/api/admin/password-reset-requests", "/api/admin/password-reset-requests/pending-count")) {
            mvc.perform(get(path).header("Authorization", "Bearer student")).andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization", "Bearer teacher")).andExpect(status().isForbidden());
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        mvc.perform(put("/api/admin/password-reset-requests/r-1/reset").header("Authorization", "Bearer teacher"))
                .andExpect(status().isForbidden());
        verify(passwordResetService, never()).reset(anyString(), anyString());
    }

    @Test
    void tooManyForgotPasswordRequestsGetA429WithRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException("Bạn đã gửi nhiều yêu cầu. Vui lòng thử lại sau 12 phút.", 700))
                .when(passwordResetService).submit(any(), anyString());
        mvc.perform(post("/api/password-reset-requests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"account\":\"SE123456\",\"contact\":\"an@gmail.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Retry-After", "700"))
                .andExpect(jsonPath("$.error").value("Bạn đã gửi nhiều yêu cầu. Vui lòng thử lại sau 12 phút."));
    }

    @Test
    void aResetFromARequestIsLoggedWithThePersonsName() throws Exception {
        when(auditWriter.passwordResetUserId("r-1")).thenReturn(Optional.of("student-9"));
        mvc.perform(put("/api/admin/password-reset-requests/r-1/reset").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk());
        verify(passwordResetService).reset("r-1", "admin-1");

        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);
        verify(auditWriter, timeout(1000)).write(captor.capture());
        assertThat(captor.getValue().getLabel()).isEqualTo("Đặt lại mật khẩu theo yêu cầu quên mật khẩu");
        assertThat(captor.getValue().getTargetType()).isEqualTo("ACCOUNT");
        assertThat(captor.getValue().getTargetName()).isEqualTo("Nguyễn Văn An (SE123456)");
    }

    @Test
    void readsAndOtherRolesAreNotAudited() throws Exception {
        when(semesterService.list()).thenReturn(List.of());
        mvc.perform(get("/api/admin/semesters").header("Authorization", "Bearer admin")).andExpect(status().isOk());
        mvc.perform(delete("/api/admin/semesters/FA26").header("Authorization", "Bearer teacher"))
                .andExpect(status().isForbidden());
        verify(auditWriter, never()).write(any());
    }
}
