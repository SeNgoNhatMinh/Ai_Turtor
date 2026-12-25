package com.ragapi.service.student;

import com.ragapi.entity.User;
import com.ragapi.repository.MentorRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.auth.ActiveSessionService;
import com.ragapi.service.auth.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Admin reset: a random temporary password, stored only as a hash, and every session ends. */
class UserServicePasswordResetTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final ActiveSessionService sessions = mock(ActiveSessionService.class);
    private final UserService service = new UserService(
            users, mock(MentorRepository.class), null, refreshTokens, encoder, sessions, null);

    @Test
    void setsAHashedTemporaryPasswordAndSignsTheUserOut() {
        User user = User.builder().id("u1").email("sv@fpt.edu.vn").password(encoder.encode("old-pass")).build();
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        String temporary = service.resetPasswordByAdmin("u1");

        assertEquals(10, temporary.length());
        assertNotEquals(temporary, user.getPassword());
        assertTrue(encoder.matches(temporary, user.getPassword()));
        verify(users).save(user);
        verify(refreshTokens).revokeAllForUser("u1");
        // The open session ends at once, not when its access token expires.
        verify(sessions).endSession("u1");
    }

    @Test
    void eachResetGivesADifferentPassword() {
        when(users.findById("u1")).thenReturn(Optional.of(User.builder().id("u1").build()));
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertNotEquals(service.resetPasswordByAdmin("u1"), service.resetPasswordByAdmin("u1"));
    }

    @Test
    void deletedAccountIsRefused() {
        when(users.findById("gone")).thenReturn(Optional.of(User.builder().id("gone").deletedAt(java.time.LocalDateTime.now()).build()));

        assertThrows(IllegalArgumentException.class, () -> service.resetPasswordByAdmin("gone"));
        verify(users, never()).save(any(User.class));
        verify(refreshTokens, never()).revokeAllForUser("gone");
        verify(sessions, never()).endSession("gone");
    }

    @Test
    void unknownUserIsNotFound() {
        when(users.findById("missing")).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> service.resetPasswordByAdmin("missing"));
        verify(users, never()).save(any(User.class));
    }
}
