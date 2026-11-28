package com.ragapi.repository;

import com.ragapi.entity.AiMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;

import java.util.List;
import java.util.Optional;

public interface AiMessageRepository extends MongoRepository<AiMessage, String> {

    Page<AiMessage> findByConversationId(String conversationId, Pageable pageable);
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

    List<AiMessage> findByConversationIdInAndRoleIn(List<String> conversationIds, List<String> roles);

    List<AiMessage> findByConversationIdInOrderByCreatedAtAsc(List<String> conversationIds);

    Optional<AiMessage> findByIdAndConversationIdAndUserId(String id, String conversationId, String userId);

    List<AiMessage> findByConversationIdAndPinnedTrueOrderByPinnedAtDesc(String conversationId);

    Page<AiMessage> findByUserIdAndContentContainingIgnoreCase(String userId, String keyword, Pageable pageable);

    void deleteByConversationId(String conversationId);
}