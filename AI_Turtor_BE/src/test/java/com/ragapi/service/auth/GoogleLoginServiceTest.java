package com.ragapi.service.auth;

import com.ragapi.administration.accounts.EnrollmentAccountLinker;
import com.ragapi.entity.User;
import com.ragapi.repository.MentorRepository;
import com.ragapi.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleLoginServiceTest {
    private final GoogleTokenVerifier verifier = mock(GoogleTokenVerifier.class);
    private final UserRepository users = mock(UserRepository.class);
    private final MentorRepository mentors = mock(MentorRepository.class);
    private final EnrollmentAccountLinker linker = mock(EnrollmentAccountLinker.class);
    private final GoogleLoginService service = new GoogleLoginService(verifier, users, mentors, linker);

    @Test
    void verifiedGmailCanLinkExistingStudentWithoutChangingRoleOrPassword() {
        User student = User.builder().id("student-1").email("student@gmail.com")
                .password("existing-hash").role("STUDENT").isActive(true).build();
        when(verifier.verify("credential")).thenReturn(new GoogleTokenVerifier.GoogleIdentity(
                "google-sub", "student@gmail.com", null, "Student"));
        when(users.findByGoogleSubject("google-sub")).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("student@gmail.com")).thenReturn(Optional.of(student));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.login("credential");

        assertThat(response.getUserId()).isEqualTo("student-1");
        assertThat(response.getRole()).isEqualTo("STUDENT");
        assertThat(student.getGoogleSubject()).isEqualTo("google-sub");
        assertThat(student.getPassword()).isEqualTo("existing-hash");
        // An existing account is not new: nothing to link.
        verify(linker, never()).linkNewAccounts(any());
    }

    @Test
    void neverLinksPrivilegedAccountByEmail() {
        User admin = User.builder().id("admin-1").email("admin@gmail.com")
                .role("ADMIN").isActive(true).build();
        when(verifier.verify("credential")).thenReturn(new GoogleTokenVerifier.GoogleIdentity(
                "google-sub", "admin@gmail.com", null, "Admin"));
        when(users.findByEmailIgnoreCase("admin@gmail.com")).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.login("credential"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thirdPartyEmailCannotClaimExistingPasswordAccount() {
        User student = User.builder().id("student-1").email("student@example.com")
                .role("STUDENT").isActive(true).build();
        when(verifier.verify("credential")).thenReturn(new GoogleTokenVerifier.GoogleIdentity(
                "google-sub", "student@example.com", null, "Student"));
        when(users.findByEmailIgnoreCase("student@example.com")).thenReturn(Optional.of(student));

        assertThatThrownBy(() -> service.login("credential"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createsOnlyStudentForNewVerifiedIdentity() {
        when(verifier.verify("credential")).thenReturn(new GoogleTokenVerifier.GoogleIdentity(
                "google-sub", "new@gmail.com", null, "New Student"));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.login("credential");

        assertThat(response.getRole()).isEqualTo("STUDENT");
        assertThat(response.getEmail()).isEqualTo("new@gmail.com");
        verify(mentors).findByEmailIgnoreCase("new@gmail.com");
        verify(linker).linkNewAccounts(any());
    }
}
