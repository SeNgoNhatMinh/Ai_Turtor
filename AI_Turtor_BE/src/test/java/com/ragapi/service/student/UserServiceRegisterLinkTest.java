package com.ragapi.service.student;

import com.ragapi.administration.accounts.EnrollmentAccountLinker;
import com.ragapi.dto.UserRegisterRequest;
import com.ragapi.entity.User;
import com.ragapi.repository.MentorRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.auth.JwtService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A self-registered student whose email was already put in a class gets that enrollment linked. */
class UserServiceRegisterLinkTest {

    private final UserRepository users = mock(UserRepository.class);
    private final EnrollmentAccountLinker linker = mock(EnrollmentAccountLinker.class);
    private final UserService service = new UserService(
            users, mock(MentorRepository.class), mock(JwtService.class), null, new BCryptPasswordEncoder(), null, linker);

    @Test
    @SuppressWarnings("unchecked")
    void linksEnrollmentsOfTheNewAccount() {
        when(users.existsByEmail("sv@fpt.edu.vn")).thenReturn(false);
        when(users.existsByStudentCode(anyString())).thenReturn(false);
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UserRegisterRequest request = new UserRegisterRequest();
        request.setEmail("sv@fpt.edu.vn");
        request.setPassword("secret-1");
        request.setFullName("Sinh Viên");

        service.register(request);

        ArgumentCaptor<Collection<User>> linked = ArgumentCaptor.forClass(Collection.class);
        verify(linker).linkNewAccounts(linked.capture());
        assertThat(linked.getValue()).singleElement().satisfies(user -> {
            assertThat(user.getEmail()).isEqualTo("sv@fpt.edu.vn");
            assertThat(user.getRole()).isEqualTo("STUDENT");
        });
    }
}
