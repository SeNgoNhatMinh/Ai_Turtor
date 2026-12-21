package com.ragapi.administration.teaching;

import com.ragapi.administration.common.Text;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.User;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How many classes and students each teacher has, and which classes have no usable teacher
 * (none set, the account is gone, or it is locked).
 */
@Service
@RequiredArgsConstructor
public class TeachingLoadService {

    /** Semester filter value for classes that are in no term. */
    public static final String NO_SEMESTER = "NONE";
    static final Set<String> TEACHING_ROLES = Set.of("TEACHER", "MENTOR", "SENIOR_MENTOR");
    static final Set<String> CLOSED = Set.of("COMPLETED", "INACTIVE");

    private final MongoTemplate mongoTemplate;

    public enum Problem { NO_TEACHER, TEACHER_NOT_FOUND, TEACHER_LOCKED, NOT_A_TEACHER }

    public record LoadClass(String courseId, String courseName, String classId, String status, String semesterId,
                            long studentCount, String teacherId, String teacherName, Problem problem) {
    }

    public record TeacherLoad(String teacherId, String name, String email, String code, String role,
                              int classCount, long studentCount, List<LoadClass> classes) {
    }

    public record Summary(int teacherCount, int teachersWithoutClass, int classCount, int classesWithoutTeacher,
                          long studentSeats, double classesPerTeacher) {
    }

    public record TeachingLoad(List<TeacherLoad> teachers, List<LoadClass> classesWithoutTeacher, Summary summary) {
    }

    public TeachingLoad load(String semester, boolean includeClosed) {
        List<ClassSection> classes = mongoTemplate.find(new Query(classCriteria(semester)), ClassSection.class)
                .stream()
                .filter(c -> includeClosed || !CLOSED.contains(upper(c.getStatus())))
                .toList();
        Map<String, Long> students = studentCounts();

        Query userQuery = new Query(Criteria.where("deletedAt").is(null));
        userQuery.fields().include("fullName").include("email").include("studentCode").include("role")
                .include("isActive");
        Map<String, User> byId = new HashMap<>();
        Map<String, User> byEmail = new HashMap<>();
        for (User user : mongoTemplate.find(userQuery, User.class)) {
            byId.put(user.getId(), user);
            if (user.getEmail() != null) byEmail.put(user.getEmail().toLowerCase(Locale.ROOT), user);
        }

        Map<String, List<LoadClass>> byTeacher = new LinkedHashMap<>();
        List<LoadClass> withoutTeacher = new ArrayList<>();
        for (ClassSection section : classes) {
            long count = students.getOrDefault(key(section.getCourseId(), section.getClassId()), 0L);
            User teacher = findTeacher(section, byId, byEmail);
            Problem problem = problem(section, teacher);
            LoadClass row = new LoadClass(section.getCourseId(), section.getCourseName(), section.getClassId(),
                    section.getStatus(), section.getSemesterId(), count, section.getTeacherId(),
                    section.getTeacherName(), problem);
            if (problem == null) {
                byTeacher.computeIfAbsent(teacher.getId(), id -> new ArrayList<>()).add(row);
            } else {
                withoutTeacher.add(row);
            }
        }

        List<TeacherLoad> teachers = new ArrayList<>();
        for (User user : byId.values()) {
            boolean teaches = byTeacher.containsKey(user.getId());
            boolean activeTeacher = Boolean.TRUE.equals(user.getIsActive()) || user.getIsActive() == null;
            boolean teacherRole = "TEACHER".equals(upper(user.getRole())) || "MENTOR".equals(upper(user.getRole()));
            if (!teaches && !(activeTeacher && teacherRole)) continue;
            List<LoadClass> own = byTeacher.getOrDefault(user.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(LoadClass::courseId, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(LoadClass::classId, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
            teachers.add(new TeacherLoad(user.getId(), user.getFullName(), user.getEmail(), user.getStudentCode(),
                    "MENTOR".equals(upper(user.getRole())) ? "TEACHER" : upper(user.getRole()),
                    own.size(), own.stream().mapToLong(LoadClass::studentCount).sum(), own));
        }
        teachers.sort(Comparator.comparingInt(TeacherLoad::classCount).reversed()
                .thenComparing(Comparator.comparingLong(TeacherLoad::studentCount).reversed())
                .thenComparing(TeacherLoad::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        withoutTeacher.sort(Comparator.comparing(LoadClass::courseId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(LoadClass::classId, Comparator.nullsLast(Comparator.naturalOrder())));

        int withClass = (int) teachers.stream().filter(t -> t.classCount() > 0).count();
        int assigned = classes.size() - withoutTeacher.size();
        Summary summary = new Summary(
                teachers.size(),
                teachers.size() - withClass,
                classes.size(),
                withoutTeacher.size(),
                teachers.stream().mapToLong(TeacherLoad::studentCount).sum()
                        + withoutTeacher.stream().mapToLong(LoadClass::studentCount).sum(),
                withClass == 0 ? 0 : Math.round(assigned * 10.0 / withClass) / 10.0);
        return new TeachingLoad(teachers, withoutTeacher, summary);
    }

    static Criteria classCriteria(String semester) {
        String value = Text.trim(semester);
        if (value == null) return new Criteria();
        if (NO_SEMESTER.equalsIgnoreCase(value)) {
            return new Criteria().orOperator(Criteria.where("semesterId").exists(false),
                    Criteria.where("semesterId").is(null), Criteria.where("semesterId").is(""));
        }
        return Criteria.where("semesterId").is(value);
    }

    private static User findTeacher(ClassSection section, Map<String, User> byId, Map<String, User> byEmail) {
        User teacher = section.getTeacherId() == null ? null : byId.get(section.getTeacherId());
        if (teacher == null && section.getTeacherEmail() != null) {
            teacher = byEmail.get(section.getTeacherEmail().toLowerCase(Locale.ROOT));
        }
        return teacher;
    }

    static Problem problem(ClassSection section, User teacher) {
        boolean noneSet = Text.trim(section.getTeacherId()) == null && Text.trim(section.getTeacherEmail()) == null;
        if (noneSet) return Problem.NO_TEACHER;
        if (teacher == null) return Problem.TEACHER_NOT_FOUND;
        if (Boolean.FALSE.equals(teacher.getIsActive())) return Problem.TEACHER_LOCKED;
        if (!TEACHING_ROLES.contains(upper(teacher.getRole()))) return Problem.NOT_A_TEACHER;
        return null;
    }

    /** Students per class, not counting dropped enrollments. */
    private Map<String, Long> studentCounts() {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("status").ne("DROPPED")),
                Aggregation.group("courseId", "classId").count().as("count"));
        Map<String, Long> counts = new HashMap<>();
        for (Document row : mongoTemplate.aggregate(aggregation, "course_enrollments", Document.class)) {
            Object id = row.get("_id");
            if (id instanceof Document group && row.get("count") instanceof Number n) {
                counts.put(key(group.getString("courseId"), group.getString("classId")), n.longValue());
            }
        }
        return counts;
    }

    private static String key(String courseId, String classId) {
        return courseId + "/" + classId;
    }

    private static String upper(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT);
    }
}
