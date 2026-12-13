package com.ragapi.harness.gateway;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagQueryIntent;
import com.ragapi.harness.behavior.plan.TeachingPlan;
import com.ragapi.harness.turn.TurnPlan;

import java.io.IOException;

public interface CourseAnswerGateway {

    CourseRagAnswer askWithConfidence(String question, String courseId, String classId) throws IOException;

    CourseRagAnswer askWithConfidence(
            String question,
            String courseId,
            String classId,
            String teachingMode,
            String retrievalHint
    ) throws IOException;

    /** Shared answer written in one teaching strategy; the answer cache keeps one entry per strategy. */
    default CourseRagAnswer askSharedWithStrategy(
            String question,
            String courseId,
            String classId,
            String teachingMode,
            String strategyCode,
            String strategyInstruction
    ) throws IOException {
        return askWithConfidence(question, courseId, classId, teachingMode, null);
    }

    /**
     * A turn of the planned pipeline: the plan travels with the request. A shareable plan carries
     * no learner context, so its answer may be reused by classmates. Gateways that do not know the
     * pipeline answer on the personalized path and ignore the plan.
     */
    default CourseRagAnswer askPlannedTurn(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint,
            TeachingPlan teachingPlan,
            TurnPlan turnPlan
    ) throws IOException {
        return askWithPersonalizedTutorContext(question, courseId, classId, pedagogicalContext,
                learnerMemoryContext, teachingMode, retrievalHint, teachingPlan);
    }

    /**
     * {@link #askWithImprovePlanContext(String, String, String, String, String, RagQueryIntent, TeachingPlan)}
     * for a planned turn (an improve-plan item, a clicked source, or re-learning after a wrong check
     * answer): the plan travels with the request. Gateways that do not know the pipeline ignore it.
     */
    default CourseRagAnswer askPlannedProvenanceTurn(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent,
            TeachingPlan teachingPlan,
            TurnPlan turnPlan
    ) throws IOException {
        return askWithImprovePlanContext(question, courseId, classId, pedagogicalContext, learnerMemoryContext,
                ragQueryIntent, teachingPlan);
    }

    CourseRagAnswer answerTutorInteraction(
            String question,
            String courseId,
            String interactionType,
            String pedagogicalContext,
            String learnerContext,
            String recentHistoryContext
    );

    CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint
    ) throws IOException;

    CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint,
            TeachingPlan teachingPlan
    ) throws IOException;

    CourseRagAnswer retrieveLearningPath(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String retrievalHint
    ) throws IOException;

    CourseRagAnswer askWithImprovePlanContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent
    ) throws IOException;

    CourseRagAnswer askWithImprovePlanContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent,
            TeachingPlan teachingPlan
    ) throws IOException;

    CourseRagAnswer askWithConfidenceFromTextbook(
            String question,
            String courseId,
            String classId
    ) throws IOException;

    CourseRagAnswer askWithConfidenceSynthesizingExam(
            String question,
            String courseId,
            String classId,
            String chapter,
            String teachingNote,
            String baselineAnswer
    ) throws IOException;
}
