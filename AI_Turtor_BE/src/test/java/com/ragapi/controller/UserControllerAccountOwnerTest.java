package com.ragapi.controller;

import com.ragapi.entity.User;
import com.ragapi.service.auth.GoogleLoginService;
import com.ragapi.service.auth.JwtService;
import com.ragapi.service.auth.RefreshTokenCookieService;
import com.ragapi.service.auth.RefreshTokenService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.security.RateLimiter;
import com.ragapi.service.student.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Account endpoints answer only the account owner or an admin. */
class UserControllerAccountOwnerTest {

    private final UserService userService = mock(UserService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new UserController(
            userService,
            mock(RealtimeEventService.class),
            mock(RefreshTokenService.class),
            new RefreshTokenCookieService(true, 30),
            mock(JwtService.class),
            new RateLimiter(),
            mock(GoogleLoginService.class)
    )).build();

    @BeforeEach
    void student() {
        User user = new User();
        user.setId("sv1");
        user.setEmail("sv1@example.com");
        user.setFullName("Student One");
        user.setRole("STUDENT");
        when(userService.getUserById("sv1")).thenReturn(user);
        when(userService.updateProfile(eq("sv1"), any())).thenReturn(user);
    }

    @Test
    void ownerReadsAndChangesTheirAccount() throws Exception {
        assertAllowed("sv1", "ROLE_STUDENT");
    }

    @Test
    void adminReadsAndChangesAnyAccount() throws Exception {
        assertAllowed("admin1", "ROLE_ADMIN");
    }

    @Test
    void everyoneElseIsRejectedBeforeAnyDataIsTouched() throws Exception {
        assertForbidden("sv2", "ROLE_STUDENT");
        assertForbidden("gv1", "ROLE_TEACHER");
        assertForbidden("senior1", "ROLE_SENIOR_MENTOR");
        verifyNoInteractions(userService);
    }

    @Test
    void missingAuthenticationIsRejected() throws Exception {
        mvc.perform(get("/api/users/sv1/profile")).andExpect(status().isForbidden());
        verifyNoInteractions(userService);
    }

    private void assertAllowed(String callerId, String role) throws Exception {
        mvc.perform(as(callerId, role, get("/api/users/sv1/profile"))).andExpect(status().isOk());
        mvc.perform(as(callerId, role, get("/api/users/profile").param("userId", "sv1"))).andExpect(status().isOk());
        mvc.perform(as(callerId, role, updateProfile())).andExpect(status().isOk());
        mvc.perform(as(callerId, role, changePassword())).andExpect(status().isOk());
        verify(userService).changePassword("sv1", "old-pass", "new-pass");
    }

    private void assertForbidden(String callerId, String role) throws Exception {
        mvc.perform(as(callerId, role, get("/api/users/sv1/profile"))).andExpect(status().isForbidden());
        mvc.perform(as(callerId, role, get("/api/users/profile").param("userId", "sv1")))
                .andExpect(status().isForbidden());
        mvc.perform(as(callerId, role, updateProfile())).andExpect(status().isForbidden());
        mvc.perform(as(callerId, role, changePassword())).andExpect(status().isForbidden());
    }

    private static MockHttpServletRequestBuilder updateProfile() {
        return put("/api/users/sv1/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"0912345678\"}");
    }

    private static MockHttpServletRequestBuilder changePassword() {
        return put("/api/users/sv1/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"old-pass\",\"newPassword\":\"new-pass\"}");
    }

    private static MockHttpServletRequestBuilder as(String userId, String role, MockHttpServletRequestBuilder request) {
        return request.principal(new UsernamePasswordAuthenticationToken(
                userId, null, AuthorityUtils.createAuthorityList(role)));
    }
}
