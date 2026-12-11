package com.ragapi.statistics;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Arrays;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LearningStatisticsControllerTest {

    private final LearningStatisticsService service = mock(LearningStatisticsService.class);
    private final LearningStatisticsController controller = new LearningStatisticsController(service);

    @Test
    void rolesDecideWhatEachUserCanOpen() {
        Authentication student = auth("s1", "STUDENT");
        Authentication teacher = auth("t1", "TEACHER");
        Authentication senior = auth("sm1", "SENIOR_MENTOR");
        Authentication admin = auth("a1", "ADMIN");

        assertEquals(HttpStatus.OK, controller.me(null, null, student).getStatusCode());
        verify(service).studentDetail("s1", null, null);

        assertEquals(HttpStatus.FORBIDDEN, controller.courses(null, null, student).getStatusCode());
        assertEquals(HttpStatus.OK, controller.courses(null, null, teacher).getStatusCode());
        assertEquals(HttpStatus.OK, controller.courses(null, null, senior).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, controller.students(null, null, teacher).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.teachers(null, null, senior).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.student("s1", null, null, student).getStatusCode());
        verify(service, never()).students(any(), any());

        assertEquals(HttpStatus.OK, controller.overview(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.seniors(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.overview(null, null, null).getStatusCode());
    }

    @Test
    void viewerScopeFollowsRole() {
        assertTrue(LearningStatisticsController.viewer(auth("a1", "ADMIN")).fullAccess());
        assertTrue(LearningStatisticsController.viewer(auth("s1", "SENIOR_MENTOR")).fullAccess());
        assertFalse(LearningStatisticsController.viewer(auth("t1", "TEACHER")).fullAccess());
        // A legacy MENTOR token also carries ROLE_TEACHER.
        assertEquals("MENTOR", LearningStatisticsController.viewer(auth("m1", "MENTOR", "TEACHER")).role());
    }

    @Test
    void errorsBecomeHttpStatuses() {
        Authentication admin = auth("a1", "ADMIN");
        when(service.courseDetail(any(), eq("XXX"), any(), any(), any())).thenThrow(new NoSuchElementException("x"));
        when(service.courseDetail(any(), eq("PRF192"), eq("SE02"), any(), any())).thenThrow(new SecurityException("x"));
        when(service.courseDetail(any(), eq("BAD"), any(), any(), any())).thenThrow(new IllegalArgumentException("x"));

        assertEquals(HttpStatus.NOT_FOUND, controller.course("XXX", null, null, null, admin).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.course("PRF192", "SE02", null, null, admin).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.course("BAD", null, null, null, admin).getStatusCode());
    }

    private static Authentication auth(String userId, String... roles) {
        return new UsernamePasswordAuthenticationToken(userId, null,
                Arrays.stream(roles).map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList());
    }
}
