package com.ragapi.service.course;

import com.ragapi.dto.SubjectGroupRequest;
import com.ragapi.entity.Course;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.SubjectGroup;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.harness.repository.TutorSessionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.SubjectGroupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * CRUD for subject groups ("nhóm môn") and their learning statistics.
 *
 * <p>Statistics come from data the tutor already stores:
 * <ul>
 *   <li>learning sessions ("lượt học") = harness_sessions rows (TutorSession) of the group's courses;</li>
 *   <li>learners = distinct students with at least one session;</li>
 *   <li>enrolled = distinct students in course_enrollments of the group's courses;</li>
 *   <li>students per level = each learner counted once, at the support level of
 *       their latest session (HIGH_SUPPORT, STANDARD, CHALLENGE; UNKNOWN when empty).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SubjectGroupService {

    public static final String HIGH_SUPPORT = "HIGH_SUPPORT";
    public static final String STANDARD = "STANDARD";
    public static final String CHALLENGE = "CHALLENGE";
    public static final String UNKNOWN = "UNKNOWN";
    static final List<String> LEVELS = List.of(HIGH_SUPPORT, STANDARD, CHALLENGE, UNKNOWN);

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z0-9_-]{2,40}");
    private static final int NAME_MAX = 120;
    private static final int DESCRIPTION_MAX = 1000;

    private final SubjectGroupRepository groupRepository;
    private final CourseRepository courseRepository;
    private final TutorSessionRepository sessionRepository;
    private final CourseEnrollmentRepository enrollmentRepository;

    // ---------------------------------------------------------------- CRUD

    public List<SubjectGroup> list() {
        return groupRepository.findAllByOrderByCodeAsc();
    }

    public SubjectGroup get(String id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy nhóm môn: " + id));
    }

    public SubjectGroup create(SubjectGroupRequest request, String actor) {
        String code = normalizeCode(request == null ? null : request.getCode());
        if (groupRepository.findByCode(code).isPresent()) {
            throw new IllegalArgumentException("Mã nhóm môn đã tồn tại: " + code);
        }
        LocalDateTime now = LocalDateTime.now();
        SubjectGroup group = SubjectGroup.builder()
                .code(code)
                .name(requireName(request.getName()))
                .description(cleanDescription(request.getDescription()))
                .courseIds(resolveCourseIds(request.getCourseIds()))
                .createdBy(actor)
                .updatedBy(actor)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return groupRepository.save(group);
    }

    public SubjectGroup update(String id, SubjectGroupRequest request, String actor) {
        if (request == null) {
            throw new IllegalArgumentException("Thiếu dữ liệu nhóm môn");
        }
        SubjectGroup group = get(id);
        String code = normalizeCode(request.getCode());
        Optional<SubjectGroup> sameCode = groupRepository.findByCode(code);
        if (sameCode.isPresent() && !Objects.equals(sameCode.get().getId(), group.getId())) {
            throw new IllegalArgumentException("Mã nhóm môn đã tồn tại: " + code);
        }
        group.setCode(code);
        group.setName(requireName(request.getName()));
        group.setDescription(cleanDescription(request.getDescription()));
        group.setCourseIds(resolveCourseIds(request.getCourseIds()));
        group.setUpdatedBy(actor);
        group.setUpdatedAt(LocalDateTime.now());
        return groupRepository.save(group);
    }

    public void delete(String id) {
        SubjectGroup group = get(id);
        groupRepository.delete(group);
    }

    // ---------------------------------------------------------- Statistics

    /** One group: totals plus one row per course. */
    public GroupStatistics statistics(String id, LocalDate from, LocalDate to) {
        SubjectGroup group = get(id);
        return statisticsFor(List.of(group), from, to).get(0);
    }

    /** Every group, with totals and per-course rows, read with one session query. */
    public List<GroupStatistics> statisticsForAll(LocalDate from, LocalDate to) {
        return statisticsFor(list(), from, to);
    }

    List<GroupStatistics> statisticsFor(List<SubjectGroup> groups, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        Set<String> allCourses = new LinkedHashSet<>();
        groups.forEach(group -> allCourses.addAll(safeList(group.getCourseIds())));
        if (allCourses.isEmpty()) {
            return groups.stream().map(group -> buildGroup(group, Map.of(), Map.of(), Map.of(), from, to)).toList();
        }

        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);
        Map<String, List<TutorSession>> sessionsByCourse = new HashMap<>();
        for (TutorSession session : sessionRepository.findStatisticRowsByCourseIdIn(allCourses)) {
            if (isBlank(session.getStudentId()) || !inRange(sessionTime(session), start, end)) {
                continue;
            }
            sessionsByCourse.computeIfAbsent(session.getCourseId(), key -> new ArrayList<>()).add(session);
        }
        Map<String, Set<String>> enrolledByCourse = new HashMap<>();
        for (CourseEnrollment enrollment : enrollmentRepository.findByCourseIdIn(allCourses)) {
            if (!isBlank(enrollment.getStudentId())) {
                enrolledByCourse.computeIfAbsent(enrollment.getCourseId(), key -> new HashSet<>())
                        .add(enrollment.getStudentId());
            }
        }
        Map<String, String> courseNames = courseNames(allCourses);
        return groups.stream()
                .map(group -> buildGroup(group, sessionsByCourse, enrolledByCourse, courseNames, from, to))
                .toList();
    }

    private GroupStatistics buildGroup(
            SubjectGroup group,
            Map<String, List<TutorSession>> sessionsByCourse,
            Map<String, Set<String>> enrolledByCourse,
            Map<String, String> courseNames,
            LocalDate from,
            LocalDate to) {
        List<CourseStatistics> courses = new ArrayList<>();
        List<TutorSession> groupSessions = new ArrayList<>();
        Set<String> groupEnrolled = new HashSet<>();
        for (String courseId : safeList(group.getCourseIds())) {
            List<TutorSession> sessions = sessionsByCourse.getOrDefault(courseId, List.of());
            Set<String> enrolled = enrolledByCourse.getOrDefault(courseId, Set.of());
            groupSessions.addAll(sessions);
            groupEnrolled.addAll(enrolled);
            Totals totals = totals(sessions);
            courses.add(new CourseStatistics(
                    courseId,
                    courseNames.getOrDefault(courseId, courseId),
                    totals.sessions(),
                    totals.completed(),
                    totals.learners(),
                    enrolled.size(),
                    totals.levels(),
                    totals.lastSessionAt()));
        }
        Totals totals = totals(groupSessions);
        return new GroupStatistics(
                group.getId(),
                group.getCode(),
                group.getName(),
                courses.size(),
                totals.sessions(),
                totals.completed(),
                totals.learners(),
                groupEnrolled.size(),
                totals.levels(),
                totals.lastSessionAt(),
                from,
                to,
                courses);
    }

    /** Counts for a set of sessions; each student is counted once at the level of the latest session. */
    private Totals totals(List<TutorSession> sessions) {
        Map<String, TutorSession> latestByStudent = new HashMap<>();
        long completed = 0;
        LocalDateTime last = null;
        for (TutorSession session : sessions) {
            if ("COMPLETED".equalsIgnoreCase(session.getStatus())) {
                completed++;
            }
            LocalDateTime time = sessionTime(session);
            if (time != null && (last == null || time.isAfter(last))) {
                last = time;
            }
            latestByStudent.merge(session.getStudentId(), session,
                    (current, next) -> LATEST_FIRST.compare(next, current) < 0 ? next : current);
        }
        Map<String, Long> levels = emptyLevels();
        latestByStudent.values().forEach(session -> levels.merge(level(session.getSupportLevel()), 1L, Long::sum));
        return new Totals(sessions.size(), completed, latestByStudent.size(), levels, last);
    }

    private static final Comparator<TutorSession> LATEST_FIRST = Comparator.comparing(
            SubjectGroupService::latestTime, Comparator.nullsLast(Comparator.reverseOrder()));

    private static LocalDateTime latestTime(TutorSession session) {
        return session.getUpdatedAt() != null ? session.getUpdatedAt() : session.getStartedAt();
    }

    private static LocalDateTime sessionTime(TutorSession session) {
        return session.getStartedAt() != null ? session.getStartedAt() : session.getUpdatedAt();
    }

    private static boolean inRange(LocalDateTime time, LocalDateTime start, LocalDateTime end) {
        if (start == null && end == null) {
            return true;
        }
        if (time == null) {
            return false;
        }
        return (start == null || !time.isBefore(start)) && (end == null || !time.isAfter(end));
    }

    static String level(String value) {
        if (value == null || value.isBlank()) {
            return UNKNOWN;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return LEVELS.contains(normalized) ? normalized : UNKNOWN;
    }

    private static Map<String, Long> emptyLevels() {
        Map<String, Long> levels = new LinkedHashMap<>();
        LEVELS.forEach(level -> levels.put(level, 0L));
        return levels;
    }

    private Map<String, String> courseNames(Collection<String> courseIds) {
        Map<String, String> names = new HashMap<>();
        for (String courseId : courseIds) {
            courseRepository.findByCourseId(courseId)
                    .map(Course::getCourseName)
                    .filter(name -> !isBlank(name))
                    .ifPresent(name -> names.put(courseId, name));
        }
        return names;
    }

    // ----------------------------------------------------------- Validation

    static String normalizeCode(String value) {
        String code = value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new IllegalArgumentException("Mã nhóm môn phải có 2-40 ký tự: chữ, số, '_' hoặc '-'");
        }
        return code;
    }

    private static String requireName(String value) {
        String name = value == null ? "" : value.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Tên nhóm môn không được để trống");
        }
        if (name.length() > NAME_MAX) {
            throw new IllegalArgumentException("Tên nhóm môn tối đa " + NAME_MAX + " ký tự");
        }
        return name;
    }

    private static String cleanDescription(String value) {
        String description = value == null ? "" : value.trim();
        if (description.length() > DESCRIPTION_MAX) {
            throw new IllegalArgumentException("Mô tả tối đa " + DESCRIPTION_MAX + " ký tự");
        }
        return description;
    }

    /** Keeps the order given, drops duplicates and rejects course codes that do not exist. */
    private List<String> resolveCourseIds(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        List<String> missing = new ArrayList<>();
        for (String raw : safeList(values)) {
            String value = raw == null ? "" : raw.trim();
            if (value.isEmpty()) {
                continue;
            }
            Optional<Course> course = courseRepository.findByCourseId(value);
            if (course.isEmpty()) {
                course = courseRepository.findByCourseId(value.toUpperCase(Locale.ROOT));
            }
            if (course.isPresent()) {
                result.add(course.get().getCourseId());
            } else {
                missing.add(value);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Không tìm thấy môn học: " + String.join(", ", missing));
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Nhóm môn phải có ít nhất 1 môn học");
        }
        return new ArrayList<>(result);
    }

    private static <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // -------------------------------------------------------------- Results

    private record Totals(long sessions, long completed, long learners, Map<String, Long> levels,
                          LocalDateTime lastSessionAt) {
    }

    public record CourseStatistics(
            String courseId,
            String courseName,
            long totalSessions,
            long completedSessions,
            long learnerCount,
            long enrolledCount,
            Map<String, Long> studentsByLevel,
            LocalDateTime lastSessionAt) {
    }

    public record GroupStatistics(
            String groupId,
            String code,
            String name,
            int courseCount,
            long totalSessions,
            long completedSessions,
            long learnerCount,
            long enrolledCount,
            Map<String, Long> studentsByLevel,
            LocalDateTime lastSessionAt,
            LocalDate from,
            LocalDate to,
            List<CourseStatistics> courses) {
    }
}
