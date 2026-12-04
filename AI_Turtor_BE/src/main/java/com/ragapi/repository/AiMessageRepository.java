package com.ragapi.repository;

import com.ragapi.entity.AiMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;

import java.util.List;
import java.util.Optional;

public interface AiMessageRepository extends MongoRepository<AiMessage, String> {

    /**
     * Chat order: oldest first. Exchanges saved before the millisecond offset fix can
     * share one createdAt for the question and its answer, so ties fall back to role
     * descending, which puts STUDENT before ASSISTANT.
     */
    Sort CHRONOLOGICAL = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.desc("role"));

    Page<AiMessage> findByConversationId(String conversationId, Pageable pageable);

    @Query(value = "{ 'conversationId': ?0 }", sort = "{ 'createdAt': 1, 'role': -1 }")
    List<AiMessage> findByConversationIdOrderByCreatedAtAsc(String conversationId);

    long countByConversationId(String conversationId);

    long countByConversationIdAndRole(String conversationId, String role);

    long countByConversationIdInAndRole(List<String> conversationIds, String role);

    /** Messages with this role per conversation, for many conversations in one round trip. */
    @Aggregation(pipeline = {
            "{ '$match': { 'conversationId': { '$in': ?0 }, 'role': ?1 } }",
            "{ '$group': { '_id': '$conversationId', 'count': { '$sum': 1 } } }"
    })
    List<ConversationMessageCount> countPerConversationByRole(Collection<String> conversationIds, String role);

    /** Student turns (STUDENT or legacy USER), message count and first/last time per conversation. */
    @Aggregation(pipeline = {
            "{ '$match': { 'conversationId': { '$in': ?0 } } }",
            "{ '$group': { '_id': '$conversationId', "
                    + "'studentTurns': { '$sum': { '$cond': [ { '$in': [ '$role', [ 'STUDENT', 'USER' ] ] }, 1, 0 ] } }, "
                    + "'messages': { '$sum': 1 }, "
                    + "'firstAt': { '$min': '$createdAt' }, 'lastAt': { '$max': '$createdAt' } } }"
    })
    List<ConversationActivity> activityPerConversation(Collection<String> conversationIds);

    List<AiMessage> findByConversationIdInAndRoleIn(List<String> conversationIds, List<String> roles);

    @Query(value = "{ 'conversationId': { '$in': ?0 } }", sort = "{ 'createdAt': 1, 'role': -1 }")
    List<AiMessage> findByConversationIdInOrderByCreatedAtAsc(List<String> conversationIds);

    Optional<AiMessage> findByIdAndConversationIdAndUserId(String id, String conversationId, String userId);

    List<AiMessage> findByConversationIdAndPinnedTrueOrderByPinnedAtDesc(String conversationId);

    Page<AiMessage> findByUserIdAndContentContainingIgnoreCase(String userId, String keyword, Pageable pageable);

    void deleteByConversationId(String conversationId);
}