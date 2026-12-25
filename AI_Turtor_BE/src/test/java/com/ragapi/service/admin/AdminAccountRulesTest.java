package com.ragapi.service.admin;

import com.ragapi.dto.AdminUserUpdateRequest;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.repository.QuestionEscalationRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.MentorRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.auth.ActiveSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Account changes from the admin pages, on made-up test accounts. */
@ExtendWith(MockitoExtension.class)
class AdminAccountRulesTest {

    @Mock UserRepository userRepository;
    @Mock MentorRepository mentorRepository;
    @Mock QuestionEscalationRepository escalationRepository;
    @Mock UserOwnedRecordCleanup cleanup;
    @Mock MongoTemplate mongoTemplate;
    @Mock CourseRepository courseRepository;
    @Mock ActiveSessionService activeSessionService;

    @InjectMocks AdminDashboardService service;

    private static AdminUserUpdateRequest request(Boolean active, String role) {
        AdminUserUpdateRequest request = new AdminUserUpdateRequest();
        request.setIsActive(active);
        request.setRole(role);
        return request;
    }

    private User account(String id, String role, String email) {
        User user = User.builder().id(id).role(role).email(email).isActive(true).build();
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void lockingAnAccountEndsItsSession() {
        User user = account("stu-1", "STUDENT", "stu-1@test.local");
        when(userRepository.save(user)).thenReturn(user);

        service.updateUser("stu-1", request(false, null), "admin-1");

        assertThat(user.getIsActive()).isFalse();
        verify(activeSessionService).endSession("stu-1");
    }

    @Test
    void unknownRoleIsRejectedAndNothingIsSaved() {
        account("stu-2", "STUDENT", "stu-2@test.local");

        assertThatThrownBy(() -> service.updateUser("stu-2", request(null, "SUPERADMIN"), "admin-1"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userRepository, never()).save(any());
        verify(activeSessionService, never()).endSession(anyString());
    }

    @Test
    void roleIsStoredUppercaseAndChangingItEndsTheSession() {
        User user = account("tch-1", "TEACHER", "tch-1@test.local");
        when(userRepository.save(user)).thenReturn(user);

        service.updateUser("tch-1", request(null, "senior_mentor"), "admin-1");

        assertThat(user.getRole()).isEqualTo("SENIOR_MENTOR");
        verify(activeSessionService).endSession("tch-1");
    }

    @Test
    void adminCannotLockOrDemoteTheSystemAdminOrThemselves() {
        account("sys-admin", "ADMIN", "admin@system.local");
        account("admin-1", "ADMIN", "admin-1@test.local");

        assertThatThrownBy(() -> service.updateUser("sys-admin", request(false, null), "admin-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.updateUser("admin-1", request(null, "TEACHER"), "admin-1"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void missingAccountIsNotFoundNotABadRequest() {
        when(userRepository.findById("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateUser("ghost", request(false, null), "admin-1"))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.deleteUser("ghost", "admin-1"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void dashboardCountsMatchTheListsTheCardsOpen() {
        when(mongoTemplate.count(any(Query.class), eq(User.class))).thenReturn(7L);
        User student = User.builder().id("s1").role("STUDENT").isActive(true).build();
        when(userRepository.findAll()).thenReturn(java.util.List.of(student));
        when(escalationRepository.findAll()).thenReturn(java.util.List.of(
                QuestionEscalation.builder().id("e1").userId("s1").status("OFFERED").build(),
                QuestionEscalation.builder().id("e2").userId("s1").status("IN_CHAT").build(),
                QuestionEscalation.builder().id("e3").userId("s1").status("COMPLETED").build()));
        when(mentorRepository.count()).thenReturn(2L);
        when(courseRepository.count()).thenReturn(0L);

        Map<String, Object> stats = service.getDashboardStats();

        assertThat(stats).containsEntry("users", 7L).containsEntry("mentors", 2L)
                .containsEntry("courses", 0L).containsEntry("escalations", 3L);
        verify(userRepository, never()).count();
    }
}
