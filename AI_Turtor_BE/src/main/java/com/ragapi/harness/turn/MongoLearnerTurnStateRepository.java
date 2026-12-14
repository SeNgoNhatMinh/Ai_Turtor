package com.ragapi.harness.turn;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Learner turn states in MongoDB; a write replaces the document only while its version is unchanged. */
@Component
public class MongoLearnerTurnStateRepository implements LearnerTurnStateRepository {

    private final MongoTemplate mongoTemplate;

    public MongoLearnerTurnStateRepository(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public Optional<LearnerTurnState> find(String conversationId) {
        return Optional.ofNullable(mongoTemplate.findById(conversationId, LearnerTurnStateDocument.class))
                .map(LearnerTurnStateDocument::toState);
    }

    @Override
    public boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next) {
        LearnerTurnStateDocument replacement = LearnerTurnStateDocument.from(conversationId, next);
        if (expectedVersion == 0L) {
            // First write: the unique _id lets exactly one concurrent insert win.
            try {
                mongoTemplate.insert(replacement);
                return true;
            } catch (DuplicateKeyException taken) {
                return false;
            }
        }
        Query sameVersion = Query.query(Criteria.where("_id").is(conversationId).and("version").is(expectedVersion));
        return mongoTemplate.findAndReplace(sameVersion, replacement) != null;
    }
}
