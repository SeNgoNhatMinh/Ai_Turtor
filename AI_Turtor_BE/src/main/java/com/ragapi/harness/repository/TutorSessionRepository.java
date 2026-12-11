package com.ragapi.harness.repository;

import com.ragapi.harness.entity.TutorSession;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TutorSessionRepository extends MongoRepository<TutorSession, String> {
    Optional<TutorSession> findFirstByStudentIdAndCourseIdAndStatusOrderByUpdatedAtDesc(
            String studentId, String courseId, String status);
    List<TutorSession> findByStudentIdAndCourseIdOrderByStartedAtDesc(String studentId, String courseId);
    List<TutorSession> findByCourseIdAndClassIdOrderByUpdatedAtDesc(String courseId, String classId);

    /** Light rows for subject group statistics: only the fields the report reads. */
    @Query(value = "{ 'courseId': { $in: ?0 } }",
            fields = "{ 'studentId': 1, 'courseId': 1, 'status': 1, 'supportLevel': 1, 'startedAt': 1, 'updatedAt': 1 }")
    List<TutorSession> findStatisticRowsByCourseIdIn(Collection<String> courseIds);
}
