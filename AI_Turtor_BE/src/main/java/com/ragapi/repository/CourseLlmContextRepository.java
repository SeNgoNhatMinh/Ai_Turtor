package com.ragapi.repository;

import com.ragapi.entity.CourseLlmContext;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface CourseLlmContextRepository extends MongoRepository<CourseLlmContext, String> {
    Optional<CourseLlmContext> findByCourseId(String courseId);
}
