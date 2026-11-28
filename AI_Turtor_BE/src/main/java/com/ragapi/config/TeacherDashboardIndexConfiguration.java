package com.ragapi.config;

import com.ragapi.entity.AiMessage;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.StudentCourseMemory;
import com.ragapi.harness.entity.TutorSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Indexes for the teacher "AI Tutor monitoring" page, which reads a whole class
 * at once: its enrollments, tutor sessions, memories, and the student message
 * count of every session conversation. Without these each read scans the full
 * collection. ensureIndex is idempotent; a failure is logged, never fatal.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeacherDashboardIndexConfiguration implements ApplicationRunner {

    private final MongoTemplate mongoTemplate;

    @Override
    public void run(ApplicationArguments args) {
        ensure(AiMessage.class, new Index()
                .on("conversationId", Sort.Direction.ASC)
                .on("role", Sort.Direction.ASC)
                .named("conversation_role_idx"));
        ensure(TutorSession.class, new Index()
                .on("courseId", Sort.Direction.ASC)
                .on("classId", Sort.Direction.ASC)
                .on("updatedAt", Sort.Direction.DESC)
                .named("course_class_updated_idx"));
        ensure(CourseEnrollment.class, new Index()
                .on("courseId", Sort.Direction.ASC)
                .on("classId", Sort.Direction.ASC)
                .named("course_class_idx"));
        ensure(StudentCourseMemory.class, new Index()
                .on("courseId", Sort.Direction.ASC)
                .on("classId", Sort.Direction.ASC)
                .named("course_class_idx"));
        // One evidence row per student, course and strategy (atomic upserts rely on it).
        ensure(com.ragapi.harness.entity.StudentStrategyStats.class, new Index()
                .on("studentId", Sort.Direction.ASC)
                .on("courseId", Sort.Direction.ASC)
                .on("strategyCode", Sort.Direction.ASC)
                .unique()
                .named("student_course_strategy_unique"));
    }

    private void ensure(Class<?> entity, Index index) {
        try {
            mongoTemplate.indexOps(entity).ensureIndex(index);
        } catch (Exception error) {
            log.warn("Could not ensure index on {}: {}", entity.getSimpleName(), error.getMessage());
        }
    }
}
