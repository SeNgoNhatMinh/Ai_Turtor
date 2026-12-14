package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudentChatIntentDetectorTest {

    @Test
    void lessonStartIsDetectedFromNumberedBai() {
        assertTrue(StudentChatIntentDetector.isLessonStart("Bắt đầu bài 1: Servlet là gì?"));
        assertTrue(StudentChatIntentDetector.isLessonStart("Bài 2: Request và Response"));
        assertFalse(StudentChatIntentDetector.isLessonStart("Nay mình học Java Servlet"));
        assertFalse(StudentChatIntentDetector.isLessonStart(
                "Gợi ý học chuyên sâu bài 3: Cache"));
        assertFalse(StudentChatIntentDetector.isLessonStart(
                "Đào sâu bài 3: Cache miss khi CPU không tìm thấy dữ liệu"));
    }

    @Test
    void lessonDeepPathIsNotANewRoadmapOrNextBai() {
        assertTrue(StudentChatIntentDetector.isLessonDeepPath(
                "Gợi ý học chuyên sâu bài 3: Cache"));
        assertTrue(StudentChatIntentDetector.isLessonDeepPath(
                "Học chuyên sâu bài 1: Servlet là gì?"));
        assertFalse(StudentChatIntentDetector.isLessonDeepPath(
                "Bắt đầu bài 3: Cache"));
        assertFalse(StudentChatIntentDetector.isLessonDeepPath(
                "Đào sâu bài 3: Cache miss"));
    }

    @Test
    void lessonDeepTeachStaysOnCurrentNumberedLesson() {
        assertTrue(StudentChatIntentDetector.isLessonDeepTeach(
                "Đào sâu bài 3: Cache miss khi CPU không tìm thấy dữ liệu"));
        assertFalse(StudentChatIntentDetector.isLessonDeepTeach(
                "Gợi ý học chuyên sâu bài 3: Cache"));
        assertFalse(StudentChatIntentDetector.isLessonStart(
                "Đào sâu bài 3: Cache miss"));
    }

    @Test
    void exerciseFollowUpIsNotARequestForAnotherLearningPath() {
        assertTrue(StudentChatIntentDetector.isPracticeRequest("cho tôi bài tập luyện tập"));
        assertTrue(StudentChatIntentDetector.isPracticeRequest("Cho mình bài tập về cache memory"));
        assertTrue(StudentChatIntentDetector.isPracticeRequest("Give me exercises on cache memory"));
        assertFalse(StudentChatIntentDetector.isPracticeRequest("Bắt đầu bài 2: Cache memory"));
        assertFalse(StudentChatIntentDetector.isPracticeRequest("Giải thích cấu trúc dữ liệu"));
        org.junit.jupiter.api.Assertions.assertEquals("cache memory",
                StudentChatIntentDetector.explicitPracticeTopic("Cho mình bài tập về cache memory"));
    }

}
