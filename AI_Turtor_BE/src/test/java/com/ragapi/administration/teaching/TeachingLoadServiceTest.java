package com.ragapi.administration.teaching;

import com.ragapi.administration.teaching.TeachingLoadService.Problem;
import com.ragapi.entity.ClassSection;
import com.ragapi.entity.User;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TeachingLoadServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final TeachingLoadService service = new TeachingLoadService(mongo);

    private static ClassSection section(String classId, String teacherId, String email, String status) {
        return ClassSection.builder().courseId("PRO192").classId(classId).teacherId(teacherId).teacherEmail(email)
                .status(status).build();
    }

    private static User user(String id, String role, Boolean active) {
        return User.builder().id(id).fullName(id).email(id + "@school.vn").role(role).isActive(active).build();
    }

    @Test
    void countsClassesAndStudentsAndFindsClassesWithoutAUsableTeacher() {
        when(mongo.find(any(Query.class), eq(ClassSection.class))).thenReturn(List.of(
                section("SE1", "t-1", null, "ACTIVE"),
                section("SE2", "legacy", "T-1@SCHOOL.VN", null),
                section("SE3", "t-locked", null, "ACTIVE"),
                section("SE4", "gone", null, "ACTIVE"),
                section("SE5", "s-1", null, "ACTIVE"),
                section("SE6", " ", null, "ACTIVE"),
                section("SE7", "t-1", null, "COMPLETED")));
        when(mongo.find(any(Query.class), eq(User.class))).thenReturn(List.of(
                user("t-1", "TEACHER", true), user("t-2", "MENTOR", null), user("t-locked", "TEACHER", false),
                user("s-1", "STUDENT", true), user("admin", "ADMIN", true)));
        when(mongo.aggregate(any(Aggregation.class), eq("course_enrollments"), eq(Document.class)))
                .thenReturn(new AggregationResults<>(List.of(
                        new Document("_id", new Document("courseId", "PRO192").append("classId", "SE1")).append("count", 30),
                        new Document("_id", new Document("courseId", "PRO192").append("classId", "SE2")).append("count", 25),
                        new Document("_id", new Document("courseId", "PRO192").append("classId", "SE4")).append("count", 5)),
                        new Document()));

        var load = service.load(null, false);

        assertThat(load.teachers()).extracting("teacherId", "classCount", "studentCount")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("t-1", 2, 55L),
                        org.assertj.core.groups.Tuple.tuple("t-2", 0, 0L));
        assertThat(load.classesWithoutTeacher()).extracting("classId", "problem").containsExactly(
                org.assertj.core.groups.Tuple.tuple("SE3", Problem.TEACHER_LOCKED),
                org.assertj.core.groups.Tuple.tuple("SE4", Problem.TEACHER_NOT_FOUND),
                org.assertj.core.groups.Tuple.tuple("SE5", Problem.NOT_A_TEACHER),
                org.assertj.core.groups.Tuple.tuple("SE6", Problem.NO_TEACHER));
        var summary = load.summary();
        assertThat(summary.classCount()).isEqualTo(6);
        assertThat(summary.classesWithoutTeacher()).isEqualTo(4);
        assertThat(summary.teachersWithoutClass()).isEqualTo(1);
        assertThat(summary.studentSeats()).isEqualTo(60);
        assertThat(summary.classesPerTeacher()).isEqualTo(2.0);

        var withClosed = service.load(null, true);
        assertThat(withClosed.teachers().get(0).classCount()).isEqualTo(3);
    }

    @Test
    void semesterFilter() {
        assertThat(TeachingLoadService.classCriteria("FA26").getCriteriaObject().toJson()).contains("FA26");
        assertThat(TeachingLoadService.classCriteria("none").getCriteriaObject().toJson()).contains("$exists");
        assertThat(TeachingLoadService.classCriteria(" ").getCriteriaObject()).isEmpty();
    }
}
