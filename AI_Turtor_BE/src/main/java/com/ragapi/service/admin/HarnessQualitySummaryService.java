package com.ragapi.service.admin;

import com.ragapi.harness.HarnessCollections;
import com.ragapi.harness.entity.AiAnswerReview;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The three numbers a school admin needs about the tutor: how many questions students
 * asked, how many reviewed answers were correct, and how many questions were off-topic.
 */
@Service
@RequiredArgsConstructor
public class HarnessQualitySummaryService {
    static final String CORRECT_RULE =
            "A reviewed answer is correct when the reviewer marked it accurate, "
                    + "or gave 4-5 stars without an accuracy mark.";

    private final MongoTemplate mongoTemplate;

    public Map<String, Object> summary(int days, String courseId) {
        int safeDays = Math.min(Math.max(days, 1), 365);
        LocalDateTime from = LocalDateTime.now().minusDays(safeDays);
        String course = courseId == null || courseId.isBlank() ? null : courseId.trim();

        long questions = countStudentQuestions(from, course);
        long offTopic = countOffTopic(from, course);
        List<AiAnswerReview> reviews = reviews(from, course);
        long rated = reviews.stream().filter(HarnessQualitySummaryService::isRated).count();
        long correct = reviews.stream().filter(HarnessQualitySummaryService::isCorrect).count();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("days", safeDays);
        body.put("courseId", course);
        body.put("totalQuestions", questions);
        body.put("offTopicQuestions", offTopic);
        body.put("offTopicRate", rate(offTopic, questions));
        body.put("reviewedAnswers", rated);
        body.put("correctAnswers", correct);
        body.put("correctRate", rate(correct, rated));
        body.put("correctRule", CORRECT_RULE);
        return body;
    }

    private long countStudentQuestions(LocalDateTime from, String courseId) {
        Criteria criteria = Criteria.where("role").is("STUDENT").and("createdAt").gte(from);
        if (courseId != null) {
            List<String> conversationIds = mongoTemplate.find(
                            new Query(Criteria.where("courseId").is(courseId)).limit(50_000),
                            org.bson.Document.class, "ai_conversations")
                    .stream().map(doc -> String.valueOf(doc.get("_id"))).toList();
            if (conversationIds.isEmpty()) return 0;
            criteria = criteria.and("conversationId").in(conversationIds);
        }
        return mongoTemplate.count(new Query(criteria), "ai_messages");
    }

    private long countOffTopic(LocalDateTime from, String courseId) {
        Criteria criteria = Criteria.where("createdAt").gte(from);
        if (courseId != null) criteria = criteria.and("courseId").is(courseId);
        return mongoTemplate.count(new Query(criteria), HarnessCollections.OFF_TOPIC_QUESTIONS);
    }

    private List<AiAnswerReview> reviews(LocalDateTime from, String courseId) {
        Criteria criteria = Criteria.where("createdAt").gte(from);
        if (courseId != null) criteria = criteria.and("courseId").is(courseId);
        return mongoTemplate.find(new Query(criteria), AiAnswerReview.class);
    }

    static boolean isRated(AiAnswerReview review) {
        return review.getAccurate() != null || review.getRating() != null;
    }

    static boolean isCorrect(AiAnswerReview review) {
        if (review.getAccurate() != null) return review.getAccurate();
        return review.getRating() != null && review.getRating() >= 4;
    }

    /** Percent with one decimal, or null when there is nothing to divide by. */
    static Double rate(long part, long whole) {
        if (whole <= 0) return null;
        return Math.round(part * 1000.0 / whole) / 10.0;
    }
}
