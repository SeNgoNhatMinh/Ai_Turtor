package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.behavior.TeachingStrategyCatalog;
import com.ragapi.harness.behavior.plan.TeachingPlan;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.util.TextSanitizer;
import java.util.List;

/** Selects the activities to schedule for this turn using the existing teaching mode and plan. */
record LessonActivities(boolean quiz, boolean guidedPractice, boolean deepStudy) {
    static final LessonActivities NONE = new LessonActivities(false, false, false);

    static LessonActivities forTurn(CourseAnswerPreparation prepared, boolean workReview) {
        CourseAnswerRequest request = prepared.request();
        String mode = request.teachingMode();
        if (request.textbookOnly() || "LEARNING_PATH".equalsIgnoreCase(mode)) return NONE;
        if (workReview) return new LessonActivities(true, true, false);
        if (prepared.understandingRemediation()) return new LessonActivities(true, false, false);
        if ("LESSON_DEEP_PATH".equalsIgnoreCase(mode)) return new LessonActivities(false, false, true);
        if ("LESSON_TEACH".equalsIgnoreCase(mode)) return new LessonActivities(true, true, true);

        // Some existing curriculum starters reach this stage as EXPLAIN_CONCEPT.
        String question = TextSanitizer.normalizeAccentInsensitive(prepared.question());
        boolean studyRequest = "EXAM_PRACTICE".equalsIgnoreCase(mode)
                || question.startsWith("toi muon tim hieu ve ")
                || question.startsWith("huong dan toi thuc hanh ")
                || question.startsWith("cho toi bai tap ")
                || question.startsWith("kiem tra kien thuc cua toi ");
        TeachingPlan plan = request.teachingPlan();
        List<String> required = plan == null || plan.requiredTeachingSections() == null
                ? List.of() : plan.requiredTeachingSections();
        boolean guidedPractice = studyRequest || required.contains("GUIDED_PRACTICE")
                || TeachingStrategyCatalog.GUIDED_PRACTICE.name().equals(request.teachingStrategyCode());
        // Every explained concept ends with an understanding check, as before the grounding check
        // was added; the quiz is written from the checked lesson and checked again before delivery.
        return new LessonActivities(true, guidedPractice, false);
    }
}
