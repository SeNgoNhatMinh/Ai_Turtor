package com.ragapi.harness.repository;

import com.ragapi.harness.entity.KnowledgeCandidate;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface KnowledgeCandidateRepository extends MongoRepository<KnowledgeCandidate, String> {

    List<KnowledgeCandidate> findByStatus(String status);

    List<KnowledgeCandidate> findByCourseId(String courseId);

    List<KnowledgeCandidate> findByCourseIdAndStatus(String courseId, String status);

    /** Scope checks need only the reviewed question, never the teacher's answer body. */
    @Query(value = "{ 'courseId': ?0, 'status': 'INDEXED' }", fields = "{ 'question': 1, 'indexedAt': 1 }")
    List<KnowledgeCandidate> findIndexedQuestionSummaries(String courseId);

    List<KnowledgeCandidate> findByStatusInOrderByIndexedAtDesc(Collection<String> statuses);

    List<KnowledgeCandidate> findByCourseIdAndStatusInOrderByIndexedAtDesc(String courseId, Collection<String> statuses);

    Optional<KnowledgeCandidate> findByMentorAnswerId(String mentorAnswerId);

    List<KnowledgeCandidate> findByQuestionEscalationId(String questionEscalationId);

    Optional<KnowledgeCandidate> findByMaterialId(String materialId);
}

