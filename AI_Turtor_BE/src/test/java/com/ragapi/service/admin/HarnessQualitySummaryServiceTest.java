package com.ragapi.service.admin;

import com.ragapi.harness.entity.AiAnswerReview;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class HarnessQualitySummaryServiceTest {

    @Test
    void correctMeansAccurateOrFourStarsWithoutAnAccuracyMark() {
        assertTrue(HarnessQualitySummaryService.isCorrect(review(true, 1)));
        assertFalse(HarnessQualitySummaryService.isCorrect(review(false, 5)));
        assertTrue(HarnessQualitySummaryService.isCorrect(review(null, 4)));
        assertFalse(HarnessQualitySummaryService.isCorrect(review(null, 3)));
        assertFalse(HarnessQualitySummaryService.isRated(review(null, null)));
    }

    @Test
    void rateIsNullWithoutData() {
        assertNull(HarnessQualitySummaryService.rate(0, 0));
        assertEquals(33.3, HarnessQualitySummaryService.rate(1, 3));
    }

    @Test
    void summaryCountsQuestionsOffTopicAndCorrectAnswers() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        when(mongo.count(any(Query.class), eq("ai_messages"))).thenReturn(40L);
        when(mongo.count(any(Query.class), eq("harness_off_topic_questions"))).thenReturn(4L);
        when(mongo.find(any(Query.class), eq(AiAnswerReview.class)))
                .thenReturn(List.of(review(true, null), review(false, null), review(null, 5), review(null, null)));

        Map<String, Object> summary = new HarnessQualitySummaryService(mongo).summary(30, null);

        assertEquals(40L, summary.get("totalQuestions"));
        assertEquals(4L, summary.get("offTopicQuestions"));
        assertEquals(10.0, summary.get("offTopicRate"));
        assertEquals(3L, summary.get("reviewedAnswers"));
        assertEquals(2L, summary.get("correctAnswers"));
        assertEquals(66.7, summary.get("correctRate"));
    }

    private static AiAnswerReview review(Boolean accurate, Integer rating) {
        AiAnswerReview review = new AiAnswerReview();
        review.setAccurate(accurate);
        review.setRating(rating);
        return review;
    }
}
