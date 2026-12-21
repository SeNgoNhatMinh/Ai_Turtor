package com.ragapi.administration.announcement;

import com.ragapi.administration.announcement.AnnouncementModels.AnnouncementRequest;
import com.ragapi.administration.announcement.AnnouncementModels.AnnouncementView;
import com.ragapi.administration.announcement.AnnouncementModels.Audience;
import com.ragapi.administration.announcement.AnnouncementModels.ShownAnnouncement;
import com.ragapi.administration.announcement.AnnouncementModels.Status;
import com.ragapi.administration.common.PeopleDirectory;
import com.ragapi.administration.common.Text;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AnnouncementService {

    static final Set<String> ROLES = Set.of("STUDENT", "TEACHER", "SENIOR_MENTOR", "ADMIN");
    static final int SHOWN_LIMIT = 20;

    private final AnnouncementRepository repository;
    private final CourseRepository courseRepository;
    private final ClassSectionRepository classSectionRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final MongoTemplate mongoTemplate;
    private final PeopleDirectory people;
    private final Clock clock;

    public List<AnnouncementView> list() {
        List<Announcement> all = repository.findAll();
        Map<String, String> names = people.names(all.stream()
                .flatMap(a -> Stream.of(a.getCreatedBy(), a.getUpdatedBy())).toList());
        LocalDateTime now = LocalDateTime.now(clock);
        return all.stream()
                .sorted(Comparator.comparing(Announcement::getPublishAt,
                        Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder())))
                .map(a -> view(a, now, names))
                .toList();
    }

    public AnnouncementView create(AnnouncementRequest request, String actorId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Announcement announcement = Announcement.builder()
                .id(UUID.randomUUID().toString())
                .createdAt(now)
                .createdBy(actorId)
                .build();
        apply(announcement, request, now, actorId);
        repository.save(announcement);
        return view(announcement, now, people.names(List.of(actorId)));
    }

    public AnnouncementView update(String id, AnnouncementRequest request, String actorId) {
        Announcement announcement = find(id);
        LocalDateTime now = LocalDateTime.now(clock);
        apply(announcement, request, now, actorId);
        repository.save(announcement);
        return view(announcement, now,
                people.names(java.util.Arrays.asList(announcement.getCreatedBy(), actorId)));
    }

    public void delete(String id) {
        repository.delete(find(id));
    }

    /** Announcements in their display window that are meant for this user, newest first. */
    public List<ShownAnnouncement> forUser(String userId, Collection<String> roles) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Announcement> active = repository.findAll().stream()
                .filter(a -> status(a, now) == Status.ACTIVE)
                .toList();
        if (active.isEmpty()) return List.of();
        Set<String> courses = new HashSet<>();
        Set<String> classes = new HashSet<>();
        boolean needsClasses = active.stream().anyMatch(a -> !"ALL".equals(a.getAudience()) && !"ROLE".equals(a.getAudience()));
        if (needsClasses && userId != null) {
            for (CourseEnrollment enrollment : enrollmentRepository.findByStudentId(userId)) {
                if ("DROPPED".equalsIgnoreCase(enrollment.getStatus())) continue;
                courses.add(enrollment.getCourseId());
                classes.add(enrollment.getCourseId() + "/" + enrollment.getClassId());
            }
            for (ClassSection section : classSectionRepository.findByTeacherId(userId)) {
                courses.add(section.getCourseId());
                classes.add(section.getCourseId() + "/" + section.getClassId());
            }
        }
        return active.stream()
                .filter(a -> switch (audience(a)) {
                    case ALL -> true;
                    case ROLE -> a.getRoles() != null && a.getRoles().stream().anyMatch(roles::contains);
                    case COURSE -> courses.contains(a.getCourseId());
                    case CLASS -> classes.contains(a.getCourseId() + "/" + a.getClassId());
                })
                .sorted(Comparator.comparing(Announcement::getPublishAt, Comparator.reverseOrder()))
                .limit(SHOWN_LIMIT)
                .map(a -> new ShownAnnouncement(a.getId(), a.getTitle(), a.getContent(), a.getPublishAt(),
                        a.getExpireAt()))
                .toList();
    }

    private void apply(Announcement target, AnnouncementRequest request, LocalDateTime now, String actorId) {
        if (request == null) throw new IllegalArgumentException("Thiếu dữ liệu thông báo.");
        target.setTitle(Text.required(request.title(), "Tiêu đề", 150));
        target.setContent(Text.required(request.content(), "Nội dung", 5000));
        Audience audience = parseAudience(request.audience());
        target.setAudience(audience.name());
        target.setRoles(null);
        target.setCourseId(null);
        target.setClassId(null);
        switch (audience) {
            case ROLE -> target.setRoles(parseRoles(request.roles()));
            case COURSE -> target.setCourseId(requireCourse(request.courseId()));
            case CLASS -> {
                String courseId = requireCourse(request.courseId());
                String classId = Text.required(request.classId(), "Lớp", 50);
                if (classSectionRepository.findByCourseIdAndClassId(courseId, classId).isEmpty()) {
                    throw new IllegalArgumentException("Không tìm thấy lớp " + classId + " của môn " + courseId + ".");
                }
                target.setCourseId(courseId);
                target.setClassId(classId);
            }
            default -> {
            }
        }
        LocalDateTime publishAt = request.publishAt() == null ? now : request.publishAt();
        if (request.expireAt() != null && !request.expireAt().isAfter(publishAt)) {
            throw new IllegalArgumentException("Thời điểm hết hạn phải sau thời điểm đăng.");
        }
        target.setPublishAt(publishAt);
        target.setExpireAt(request.expireAt());
        target.setUpdatedAt(now);
        target.setUpdatedBy(actorId);
    }

    private static Audience parseAudience(String value) {
        String audience = Text.trim(value);
        if (audience == null) throw new IllegalArgumentException("Chọn người nhận.");
        try {
            return Audience.valueOf(audience.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Người nhận không hợp lệ.");
        }
    }

    private static List<String> parseRoles(List<String> values) {
        Set<String> roles = new LinkedHashSet<>();
        for (String value : values == null ? List.<String>of() : values) {
            String role = Text.upper(Text.trim(value));
            if (role == null) continue;
            if (!ROLES.contains(role)) throw new IllegalArgumentException("Vai trò không hợp lệ: " + value + ".");
            roles.add(role);
        }
        if (roles.isEmpty()) throw new IllegalArgumentException("Chọn ít nhất một vai trò.");
        return List.copyOf(roles);
    }

    private String requireCourse(String value) {
        String courseId = Text.required(value, "Môn học", 50);
        if (courseRepository.findByCourseId(courseId).isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy môn " + courseId + ".");
        }
        return courseId;
    }

    private Announcement find(String id) {
        return repository.findById(id == null ? "" : id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy thông báo."));
    }

    static Status status(Announcement a, LocalDateTime now) {
        if (a.getPublishAt() != null && a.getPublishAt().isAfter(now)) return Status.SCHEDULED;
        if (a.getExpireAt() != null && !a.getExpireAt().isAfter(now)) return Status.EXPIRED;
        return Status.ACTIVE;
    }

    private static Audience audience(Announcement a) {
        try {
            return Audience.valueOf(String.valueOf(a.getAudience()));
        } catch (IllegalArgumentException e) {
            return Audience.ALL;
        }
    }

    private AnnouncementView view(Announcement a, LocalDateTime now, Map<String, String> names) {
        return new AnnouncementView(a.getId(), a.getTitle(), a.getContent(), audience(a), a.getRoles(),
                a.getCourseId(), a.getClassId(), a.getPublishAt(), a.getExpireAt(), status(a, now),
                recipientCount(a), a.getCreatedAt(), a.getCreatedBy(), PeopleDirectory.nameOf(names, a.getCreatedBy()),
                a.getUpdatedAt(), a.getUpdatedBy(), PeopleDirectory.nameOf(names, a.getUpdatedBy()));
    }

    /** Active, not deleted accounts the announcement reaches. */
    long recipientCount(Announcement a) {
        Criteria active = Criteria.where("deletedAt").is(null).and("isActive").ne(false);
        return switch (audience(a)) {
            case ALL -> mongoTemplate.count(new Query(active), User.class);
            case ROLE -> {
                List<String> roles = new ArrayList<>(a.getRoles() == null ? List.of() : a.getRoles());
                if (roles.contains("TEACHER")) roles.add("MENTOR");
                yield mongoTemplate.count(new Query(active.and("role").in(roles)), User.class);
            }
            case COURSE, CLASS -> {
                Set<String> ids = new HashSet<>();
                List<CourseEnrollment> enrollments = audience(a) == Audience.CLASS
                        ? enrollmentRepository.findByCourseIdAndClassId(a.getCourseId(), a.getClassId())
                        : enrollmentRepository.findByCourseId(a.getCourseId());
                enrollments.stream()
                        .filter(e -> !"DROPPED".equalsIgnoreCase(e.getStatus()))
                        .map(CourseEnrollment::getStudentId)
                        .filter(Objects::nonNull)
                        .forEach(ids::add);
                classSectionRepository.findByCourseId(a.getCourseId()).stream()
                        .filter(s -> audience(a) == Audience.COURSE || Objects.equals(s.getClassId(), a.getClassId()))
                        .map(ClassSection::getTeacherId)
                        .filter(Objects::nonNull)
                        .forEach(ids::add);
                yield ids.isEmpty() ? 0 : mongoTemplate.count(new Query(active.and("_id").in(ids)), User.class);
            }
        };
    }
}
