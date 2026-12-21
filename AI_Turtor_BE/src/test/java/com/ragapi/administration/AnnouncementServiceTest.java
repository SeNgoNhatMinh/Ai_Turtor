package com.ragapi.administration;

import com.ragapi.administration.announcement.Announcement;
import com.ragapi.administration.announcement.AnnouncementModels.AnnouncementRequest;
import com.ragapi.administration.announcement.AnnouncementModels.Status;
import com.ragapi.administration.announcement.AnnouncementRepository;
import com.ragapi.administration.announcement.AnnouncementService;
import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnnouncementServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-21T10:00:00");
    private final AnnouncementRepository repository = mock(AnnouncementRepository.class);
    private final CourseRepository courses = mock(CourseRepository.class);
    private final ClassSectionRepository classes = mock(ClassSectionRepository.class);
    private final CourseEnrollmentRepository enrollments = mock(CourseEnrollmentRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final PeopleDirectory people = mock(PeopleDirectory.class);
    private final List<Announcement> stored = new ArrayList<>();
    private AnnouncementService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new AnnouncementService(repository, courses, classes, enrollments, mongo, people, clock);
        when(repository.findAll()).thenReturn(stored);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(people.names(any())).thenReturn(Map.of());
        when(courses.findByCourseId("PRO192")).thenReturn(Optional.of(new Course()));
        when(classes.findByCourseIdAndClassId("PRO192", "SE1832"))
                .thenReturn(Optional.of(ClassSection.builder().courseId("PRO192").classId("SE1832").build()));
        when(mongo.count(any(Query.class), eq(User.class))).thenReturn(42L);
    }

    private static AnnouncementRequest request(String audience, List<String> roles, String course, String clazz) {
        return new AnnouncementRequest("Nghỉ lễ", "Hệ thống bảo trì tối nay.", audience, roles, course, clazz, null, null);
    }

    @Test
    void createsWithDefaultsAndCountsRecipients() {
        var view = service.create(request("all", null, null, null), "admin-1");
        assertThat(view.publishAt()).isEqualTo(NOW);
        assertThat(view.status()).isEqualTo(Status.ACTIVE);
        assertThat(view.recipientCount()).isEqualTo(42);

        var roleView = service.create(request("ROLE", List.of("student", "TEACHER", "STUDENT"), "PRO192", null), "a");
        assertThat(roleView.roles()).containsExactly("STUDENT", "TEACHER");
        assertThat(roleView.courseId()).isNull();
    }

    @Test
    void rejectsIncompleteAnnouncements() {
        assertThatThrownBy(() -> service.create(new AnnouncementRequest(" ", "x", "ALL", null, null, null, null, null), "a"))
                .hasMessageContaining("Tiêu đề");
        assertThatThrownBy(() -> service.create(new AnnouncementRequest("t", "x".repeat(5001), "ALL", null, null, null, null, null), "a"))
                .hasMessageContaining("5000");
        assertThatThrownBy(() -> service.create(request("SOMEONE", null, null, null), "a"))
                .hasMessageContaining("Người nhận không hợp lệ");
        assertThatThrownBy(() -> service.create(request("ROLE", List.of(), null, null), "a"))
                .hasMessageContaining("ít nhất một vai trò");
        assertThatThrownBy(() -> service.create(request("ROLE", List.of("GUEST"), null, null), "a"))
                .hasMessageContaining("Vai trò không hợp lệ");
        assertThatThrownBy(() -> service.create(request("COURSE", null, "XYZ101", null), "a"))
                .hasMessageContaining("Không tìm thấy môn XYZ101");
        assertThatThrownBy(() -> service.create(request("CLASS", null, "PRO192", "SE0000"), "a"))
                .hasMessageContaining("Không tìm thấy lớp SE0000");
        assertThatThrownBy(() -> service.create(new AnnouncementRequest("t", "c", "ALL", null, null, null,
                NOW.plusDays(2), NOW.plusDays(1)), "a"))
                .hasMessageContaining("hết hạn phải sau");
    }

    private Announcement stored(String id, String audience, List<String> roles, String course, String clazz,
                                LocalDateTime publishAt, LocalDateTime expireAt) {
        Announcement a = Announcement.builder().id(id).title(id).content("c").audience(audience).roles(roles)
                .courseId(course).classId(clazz).publishAt(publishAt).expireAt(expireAt).build();
        stored.add(a);
        return a;
    }

    @Test
    void eachUserSeesOnlyActiveAnnouncementsMeantForThem() {
        LocalDateTime past = NOW.minusDays(1);
        stored("all", "ALL", null, null, null, past, null);
        stored("students", "ROLE", List.of("STUDENT"), null, null, past.plusHours(1), null);
        stored("teachers", "ROLE", List.of("TEACHER"), null, null, past, null);
        stored("course", "COURSE", null, "PRO192", null, past.plusHours(2), null);
        stored("class", "CLASS", null, "PRO192", "SE1832", past.plusHours(3), null);
        stored("other-class", "CLASS", null, "PRO192", "SE1833", past, null);
        stored("later", "ALL", null, null, null, NOW.plusHours(1), null);
        stored("expired", "ALL", null, null, null, past, NOW);

        when(enrollments.findByStudentId("s-1")).thenReturn(List.of(
                CourseEnrollment.builder().courseId("PRO192").classId("SE1832").status("ACTIVE").build()));
        when(classes.findByTeacherId("s-1")).thenReturn(List.of());
        assertThat(service.forUser("s-1", List.of("STUDENT")))
                .extracting("id").containsExactly("class", "course", "students", "all");

        when(enrollments.findByStudentId("s-2")).thenReturn(List.of(
                CourseEnrollment.builder().courseId("PRO192").classId("SE1832").status("DROPPED").build()));
        assertThat(service.forUser("s-2", List.of("STUDENT"))).extracting("id").containsExactly("students", "all");

        when(enrollments.findByStudentId("t-1")).thenReturn(List.of());
        when(classes.findByTeacherId("t-1")).thenReturn(List.of(
                ClassSection.builder().courseId("PRO192").classId("SE1833").build()));
        assertThat(service.forUser("t-1", List.of("MENTOR", "TEACHER")))
                .extracting("id").containsExactly("course", "all", "teachers", "other-class");
    }

    @Test
    void statusComesFromTheDates() {
        Announcement scheduled = stored("a", "ALL", null, null, null, NOW.plusMinutes(1), null);
        Announcement expired = stored("b", "ALL", null, null, null, NOW.minusDays(2), NOW.minusSeconds(1));
        assertThat(service.list()).extracting("id", "status")
                .contains(org.assertj.core.groups.Tuple.tuple("a", Status.SCHEDULED),
                        org.assertj.core.groups.Tuple.tuple("b", Status.EXPIRED));
        assertThat(scheduled.getId()).isNotNull();
        assertThat(expired.getId()).isNotNull();
    }
}
