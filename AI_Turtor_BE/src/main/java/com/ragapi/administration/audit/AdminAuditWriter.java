package com.ragapi.administration.audit;

import com.ragapi.entity.User;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Saves audit rows on one background thread, so an admin request never waits for it and a
 * failed write never fails the request. If 1000 rows are waiting, new rows are dropped with a warning.
 */
@Slf4j
@Component
public class AdminAuditWriter {

    private final MongoTemplate mongoTemplate;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1000), runnable -> {
                Thread thread = new Thread(runnable, "admin-audit-writer");
                thread.setDaemon(true);
                return thread;
            });

    public AdminAuditWriter(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void write(AdminAuditLog entry) {
        try {
            executor.execute(() -> save(entry));
        } catch (RejectedExecutionException e) {
            log.warn("Audit queue full; dropped {} {}", entry.getMethod(), entry.getPath());
        }
    }

    /** Name and email of an account, read before a change (a deleted account loses both). */
    public Optional<User> person(String userId) {
        if (userId == null || userId.isBlank()) return Optional.empty();
        try {
            Query query = new Query(Criteria.where("_id").is(userId));
            query.fields().include("fullName").include("email").include("studentCode");
            return Optional.ofNullable(mongoTemplate.findOne(query, User.class));
        } catch (RuntimeException e) {
            log.warn("Audit could not read user {}: {}", userId, e.getMessage());
            return Optional.empty();
        }
    }

    /** Title of an announcement, read before it is changed or deleted, so the log says which one. */
    public Optional<String> announcementTitle(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        try {
            Query query = new Query(Criteria.where("_id").is(id));
            query.fields().include("title");
            Document row = mongoTemplate.findOne(query, Document.class, "announcements");
            return Optional.ofNullable(row == null ? null : row.getString("title"));
        } catch (RuntimeException e) {
            log.warn("Audit could not read announcement {}: {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    /** users.id behind a forgot-password request, so the log names the account, not the request id. */
    public Optional<String> passwordResetUserId(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        try {
            Query query = new Query(Criteria.where("_id").is(id));
            query.fields().include("userId");
            Document row = mongoTemplate.findOne(query, Document.class, "password_reset_requests");
            return Optional.ofNullable(row == null ? null : row.getString("userId"));
        } catch (RuntimeException e) {
            log.warn("Audit could not read password reset request {}: {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    private void save(AdminAuditLog entry) {
        try {
            person(entry.getActorId()).ifPresent(actor -> {
                entry.setActorName(actor.getFullName());
                entry.setActorEmail(actor.getEmail());
            });
            mongoTemplate.save(entry);
        } catch (RuntimeException e) {
            log.warn("Audit write failed for {} {}: {}", entry.getMethod(), entry.getPath(), e.getMessage());
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }
}
