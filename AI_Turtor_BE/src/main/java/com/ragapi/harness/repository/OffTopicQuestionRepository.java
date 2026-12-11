package com.ragapi.harness.repository;

import com.ragapi.harness.entity.OffTopicQuestion;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface OffTopicQuestionRepository extends MongoRepository<OffTopicQuestion, String> {
    List<OffTopicQuestion> findByCourseIdOrderByCreatedAtDesc(String courseId);

    List<OffTopicQuestion> findByCourseIdAndStatusOrderByCreatedAtDesc(String courseId, String status);
}
