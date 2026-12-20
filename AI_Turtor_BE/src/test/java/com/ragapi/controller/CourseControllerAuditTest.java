package com.ragapi.controller;

import com.ragapi.entity.Course;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.service.course.CourseDeletionService;
import com.ragapi.service.notification.RealtimeEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CourseControllerAuditTest {

    private CourseRepository courseRepository;
    private UserRepository userRepository;
    private CourseController controller;

    @BeforeEach
    void setUp() {
        courseRepository = mock(CourseRepository.class);
        userRepository = mock(UserRepository.class);
        when(courseRepository.save(any(Course.class))).thenAnswer(call -> call.getArgument(0));
        when(userRepository.findById("admin-1"))
                .thenReturn(Optional.of(User.builder().id("admin-1").fullName("Nguyễn Admin").build()));
        when(userRepository.findById("admin-2"))
                .thenReturn(Optional.of(User.builder().id("admin-2").email("second@fpt.edu.vn").build()));
        controller = new CourseController(courseRepository, mock(ClassSectionRepository.class),
                mock(CourseEnrollmentRepository.class), mock(CourseDeletionService.class), null,
                mock(RealtimeEventService.class), userRepository);
    }

    @Test
    void newCourseRecordsWhoCreatedIt() {
        when(courseRepository.findByCourseId("PRF192")).thenReturn(Optional.empty());

        Course saved = (Course) controller.saveCourse(
                Course.builder().courseId("PRF192").courseName("Programming").build(), auth("admin-1")).getBody();

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getCreatedBy()).isEqualTo("admin-1");
        assertThat(saved.getCreatedByName()).isEqualTo("Nguyễn Admin");
        assertThat(saved.getUpdatedByName()).isEqualTo("Nguyễn Admin");
    }

    @Test
    void editKeepsTheCreatorAndRecordsTheEditor() {
        LocalDateTime created = LocalDateTime.of(2026, 9, 1, 8, 30);
        when(courseRepository.findByCourseId("PRF192")).thenReturn(Optional.of(Course.builder()
                .id("c1").courseId("PRF192").createdAt(created)
                .createdBy("admin-1").createdByName("Nguyễn Admin").build()));

        Course saved = (Course) controller.updateCourse("PRF192",
                Course.builder().courseName("Programming Fundamentals").build(), auth("admin-2")).getBody();

        assertThat(saved.getCreatedAt()).isEqualTo(created);
        assertThat(saved.getCreatedByName()).isEqualTo("Nguyễn Admin");
        assertThat(saved.getUpdatedBy()).isEqualTo("admin-2");
        assertThat(saved.getUpdatedByName()).isEqualTo("second@fpt.edu.vn");
    }

    private static UsernamePasswordAuthenticationToken auth(String userId) {
        return new UsernamePasswordAuthenticationToken(userId, null, List.of());
    }
}
