package com.ragapi.statistics;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LearningStatisticsControllerTest {

    private final LearningStatisticsService service = mock(LearningStatisticsService.class);
    private final LearningInsightsService insightsService = mock(LearningInsightsService.class);
    private final PracticeStatisticsService practiceService = mock(PracticeStatisticsService.class);
    private final ClassComparisonService classComparisonService = mock(ClassComparisonService.class);
    private final StudentTimelineService timelineService = mock(StudentTimelineService.class);
    private final ReplyTimeService replyTimeService = mock(ReplyTimeService.class);
    private final LearningStatisticsController controller = new LearningStatisticsController(
            service, insightsService, practiceService, classComparisonService, timelineService, replyTimeService);

    @Test
    void onlyAdminCanOpenStatistics() {
        for (String role : List.of("STUDENT", "TEACHER", "SENIOR_MENTOR")) {
            Authentication user = auth("u1", role);
            assertEquals(HttpStatus.FORBIDDEN, controller.overview(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.courses(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.course("PRF192", null, null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.students(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.student("s1", null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.teachers(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.seniors(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.insights(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.quizzes(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.attention(null, null, user).getStatusCode(), role);
            assertEquals(HttpStatus.FORBIDDEN, controller.courseClasses("PRF192", null, null, user).getStatusCode(), role);
        }
        assertEquals(HttpStatus.UNAUTHORIZED, controller.courseClasses("PRF192", null, null, null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.unusedClasses(null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.unusedClasses(auth("t1", "TEACHER")).getStatusCode());
        verifyNoInteractions(classComparisonService);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.studentTimeline("s1", null, null, null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.studentTimeline("s1", null, null, auth("s1", "STUDENT")).getStatusCode());
        verifyNoInteractions(timelineService);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.replyTimes(null, null, null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.replyTimes(null, null, auth("t1", "TEACHER")).getStatusCode());
        verifyNoInteractions(replyTimeService);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.quizzes(null, null, null).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.attention(null, null, null).getStatusCode());
        verifyNoInteractions(practiceService);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.insights(null, null, null).getStatusCode());
        verifyNoInteractions(insightsService);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.overview(null, null, null).getStatusCode());
        verifyNoInteractions(service);

        Authentication admin = auth("a1", "ADMIN");
        assertEquals(HttpStatus.OK, controller.overview(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.courses(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.students(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.teachers(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.seniors(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.quizzes(null, null, admin).getStatusCode());
        assertEquals(HttpStatus.OK, controller.attention(null, null, admin).getStatusCode());
        verify(practiceService).quizzes(null, null);
        verify(practiceService).attention(null, null);
        assertEquals(HttpStatus.OK, controller.courseClasses("PRF192", null, null, admin).getStatusCode());
        verify(classComparisonService).classes("PRF192", null, null);
        assertEquals(HttpStatus.OK, controller.unusedClasses(admin).getStatusCode());
        verify(classComparisonService).unusedClasses();
        assertEquals(HttpStatus.OK, controller.studentTimeline("s1", null, null, admin).getStatusCode());
        verify(timelineService).timeline("s1", null, null);
        assertEquals(HttpStatus.OK, controller.replyTimes(null, null, admin).getStatusCode());
        verify(replyTimeService).replyTimes(null, null);
        verify(service).overview(null, null);
        verify(service, never()).studentDetail(any(), any(), any());
    }

    @Test
    void errorsBecomeHttpStatuses() {
        Authentication admin = auth("a1", "ADMIN");
        when(service.courseDetail(eq("XXX"), any(), any(), any())).thenThrow(new NoSuchElementException("x"));
        when(service.courseDetail(eq("BAD"), any(), any(), any())).thenThrow(new IllegalArgumentException("x"));

        assertEquals(HttpStatus.NOT_FOUND, controller.course("XXX", null, null, null, admin).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.course("BAD", null, null, null, admin).getStatusCode());
    }

    private static Authentication auth(String userId, String role) {
        return new UsernamePasswordAuthenticationToken(userId, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
