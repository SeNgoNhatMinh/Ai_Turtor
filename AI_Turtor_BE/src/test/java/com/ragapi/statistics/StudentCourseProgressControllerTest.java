package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.CourseProgress;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StudentCourseProgressControllerTest {

    private final LearningStatisticsService service = mock(LearningStatisticsService.class);
    private final StudentCourseProgressController controller = new StudentCourseProgressController(service);

    @Test
    void studentSeesOnlyTheirOwnCourses() {
        List<CourseProgress> rows = List.of(new CourseProgress("PRF192", "Programming", 2, 3, 2, 66.7));
        when(service.courseProgress("s1")).thenReturn(rows);

        assertEquals(Map.of("courses", rows), controller.courseProgress("s1", auth("s1", "STUDENT")).getBody());
        assertEquals(HttpStatus.OK, controller.courseProgress("s1", auth("a1", "ADMIN")).getStatusCode());
    }

    @Test
    void otherAccountsAreRejected() {
        for (String role : List.of("STUDENT", "TEACHER", "SENIOR_MENTOR")) {
            assertEquals(HttpStatus.FORBIDDEN, controller.courseProgress("s1", auth("u2", role)).getStatusCode(), role);
        }
        assertEquals(HttpStatus.UNAUTHORIZED, controller.courseProgress("s1", null).getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void unknownStudentIsNotFound() {
        when(service.courseProgress("x")).thenThrow(new NoSuchElementException("x"));
        assertEquals(HttpStatus.NOT_FOUND, controller.courseProgress("x", auth("a1", "ADMIN")).getStatusCode());
    }

    private static Authentication auth(String userId, String role) {
        return new UsernamePasswordAuthenticationToken(userId, null, AuthorityUtils.createAuthorityList("ROLE_" + role));
    }
}
