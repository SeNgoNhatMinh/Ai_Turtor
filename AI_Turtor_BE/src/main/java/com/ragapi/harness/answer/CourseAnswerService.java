package com.ragapi.harness.answer;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagQueryIntent;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.orchestration.CourseAnswerPipelineService;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.gateway.CourseAnswerGateway;
import com.ragapi.harness.model.CourseAnswerRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
@RequiredArgsConstructor
public class CourseAnswerService implements CourseAnswerGateway {

    public static final String DEFAULT_LEARNING_DETAIL = "learning-detailed";

    private final CourseAnswerGenerationService generationService;
    private final CourseAnswerPipelineService pipelineService;
    private final CourseAnswerRequestPolicyService requestPolicyService;

    public String ask(String question) throws IOException {
        return ask(question, null, null);
    }

    /**
     * Kept only for backward compatibility. The AI Tutor now always answers with
     * a detailed learning-oriented style.
     */
    public String ask(String question, String ignoredDetailLevel) throws IOException {
        return ask(question, null, null);
    }

    public String ask(String question, String courseId, String classId) throws IOException {
        return askWithConfidence(question, courseId, classId).getAnswer();
    }

    /**
     * Kept only for backward compatibility. ignoredDetailLevel is intentionally ignored.
     */
    public String ask(String question, String ignoredDetailLevel, String courseId, String classId) throws IOException {
        return askWithConfidence(question, courseId, classId).getAnswer();
    }

    public CourseRagAnswer askWithConfidence(String question, String courseId, String classId) throws IOException {
        return askWithConfidence(question, courseId, classId, null);
    }

    public CourseRagAnswer askWithConfidence(
            String question, String courseId, String classId, String teachingMode) throws IOException {
        return askWithConfidence(question, courseId, classId, teachingMode, null);
    }

    public CourseRagAnswer askWithConfidence(
            String question, String courseId, String classId, String teachingMode, String retrievalHint)
            throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .teachingMode(teachingMode)
                .retrievalHint(retrievalHint)
                .build());
    }

    @Override
    public CourseRagAnswer askSharedWithStrategy(
            String question, String courseId, String classId, String teachingMode,
            String strategyCode, String strategyInstruction) throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .teachingMode(teachingMode)
                .teachingStrategyCode(strategyCode)
                .teachingStrategyInstruction(strategyInstruction)
                .build());
    }

    public CourseRagAnswer answerTutorInteraction(
            String question,
            String courseId,
            String interactionType,
            String pedagogicalContext,
            String learnerContext,
            String recentHistoryContext
    ) {
        CourseRagAnswer localAnswer = requestPolicyService.buildSensitiveInternalAnswer(question);
        if (localAnswer == null
                && ("OFF_TOPIC".equalsIgnoreCase(interactionType)
                || "CONVERSATIONAL".equalsIgnoreCase(interactionType))) {
            localAnswer = requestPolicyService.buildCasualRedirect(courseId);
        }
        if (localAnswer != null) {
            return localAnswer;
        }
        if ("OFF_TOPIC".equalsIgnoreCase(interactionType)
                || "CONVERSATIONAL".equalsIgnoreCase(interactionType)) {
            return requestPolicyService.buildCasualRedirect(courseId);
        }
        return generationService.generateTutorInteraction(
                question,
                courseId,
                interactionType,
                pedagogicalContext,
                learnerContext,
                recentHistoryContext
        );
    }

    public CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext
    ) throws IOException {
        return askWithPersonalizedTutorContext(
                question, courseId, classId, pedagogicalContext, learnerMemoryContext, null);
    }

    public CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode
    ) throws IOException {
        return askWithPersonalizedTutorContext(
                question, courseId, classId, pedagogicalContext, learnerMemoryContext, teachingMode, null);
    }

    public CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint
    ) throws IOException {
        return askWithPersonalizedTutorContext(
                question, courseId, classId, pedagogicalContext, learnerMemoryContext,
                teachingMode, retrievalHint, null);
    }

    public CourseRagAnswer askWithPersonalizedTutorContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint,
            com.ragapi.harness.behavior.plan.TeachingPlan teachingPlan
    ) throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .pedagogicalContext(pedagogicalContext)
                .learnerMemoryContext(learnerMemoryContext)
                .teachingMode(teachingMode)
                .retrievalHint(retrievalHint)
                .teachingPlan(teachingPlan)
                .build());
    }

    @Override
    public CourseRagAnswer askPlannedTurn(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String teachingMode,
            String retrievalHint,
            com.ragapi.harness.behavior.plan.TeachingPlan teachingPlan,
            com.ragapi.harness.turn.TurnPlan turnPlan
    ) throws IOException {
        boolean shared = turnPlan != null && turnPlan.shareable();
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                // A shareable answer is reused by classmates: it must not be written from this learner's notes.
                .pedagogicalContext(shared ? null : pedagogicalContext)
                .learnerMemoryContext(shared ? null : learnerMemoryContext)
                .teachingMode(teachingMode)
                .retrievalHint(retrievalHint)
                .teachingPlan(shared ? null : teachingPlan)
                .teachingStrategyCode(turnPlan == null ? null : turnPlan.strategyCode())
                .teachingStrategyInstruction(turnPlan == null ? null : turnPlan.strategyInstruction())
                .turnPlan(turnPlan)
                .build());
    }

    public CourseRagAnswer retrieveLearningPath(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            String retrievalHint
    ) throws IOException {
        return pipelineService.retrieveLearningPath(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .teachingMode("LEARNING_PATH")
                .retrievalHint(retrievalHint)
                .pedagogicalContext(pedagogicalContext)
                .learnerMemoryContext(learnerMemoryContext)
                .build());
    }

    public CourseRagAnswer askWithImprovePlanContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent
    ) throws IOException {
        return askWithImprovePlanContext(
                question, courseId, classId, pedagogicalContext, learnerMemoryContext, ragQueryIntent, null);
    }

    public CourseRagAnswer askWithImprovePlanContext(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent,
            com.ragapi.harness.behavior.plan.TeachingPlan teachingPlan
    ) throws IOException {
        String teachingMode = ragQueryIntent == null || ragQueryIntent.getTeachingMode() == null
                ? "EXPLAIN_CONCEPT"
                : ragQueryIntent.getTeachingMode();
        String retrievalHint = ragQueryIntent == null ? null : ragQueryIntent.getRetrievalQuery();
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .pedagogicalContext(pedagogicalContext)
                .learnerMemoryContext(learnerMemoryContext)
                .teachingMode(teachingMode)
                .retrievalHint(retrievalHint)
                .ragQueryIntent(ragQueryIntent)
                .teachingPlan(teachingPlan)
                .build());
    }

    @Override
    public CourseRagAnswer askPlannedProvenanceTurn(
            String question,
            String courseId,
            String classId,
            String pedagogicalContext,
            String learnerMemoryContext,
            RagQueryIntent ragQueryIntent,
            com.ragapi.harness.behavior.plan.TeachingPlan teachingPlan,
            com.ragapi.harness.turn.TurnPlan turnPlan
    ) throws IOException {
        String teachingMode = ragQueryIntent == null || ragQueryIntent.getTeachingMode() == null
                ? "EXPLAIN_CONCEPT"
                : ragQueryIntent.getTeachingMode();
        String retrievalHint = ragQueryIntent == null ? null : ragQueryIntent.getRetrievalQuery();
        // A provenance turn is never shared: it is about this student's plan item, source or mistake.
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .pedagogicalContext(pedagogicalContext)
                .learnerMemoryContext(learnerMemoryContext)
                .teachingMode(teachingMode)
                .retrievalHint(retrievalHint)
                .ragQueryIntent(ragQueryIntent)
                .teachingPlan(teachingPlan)
                .teachingStrategyCode(turnPlan == null ? null : turnPlan.strategyCode())
                .teachingStrategyInstruction(turnPlan == null ? null : turnPlan.strategyInstruction())
                .turnPlan(turnPlan)
                .build());
    }

    public CourseRagAnswer askWithConfidenceFromTextbook(
            String question,
            String courseId,
            String classId
    ) throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .textbookOnly(true)
                .build());
    }

    /**
     * Teacher exam / "Thi lại": textbook retrieval plus a draft teaching note so the answer
     * previews what students would get after Senior indexes TRAINING — without writing to RAG/cache.
     */
    public CourseRagAnswer askWithConfidencePreviewingTrainingNote(
            String question,
            String courseId,
            String classId,
            String chapter,
            String teachingNote
    ) throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .textbookOnly(true)
                .draftChapter(chapter)
                .draftTeachingNote(teachingNote)
                .build());
    }

    /**
     * Teacher retake: merge baseline draft + teacher checklist + textbook into one fuller answer.
     */
    public CourseRagAnswer askWithConfidenceSynthesizingExam(
            String question,
            String courseId,
            String classId,
            String chapter,
            String teachingNote,
            String baselineAnswer
    ) throws IOException {
        return pipelineService.answer(CourseAnswerRequest.builder()
                .question(question)
                .courseId(courseId)
                .classId(classId)
                .textbookOnly(true)
                .draftChapter(chapter)
                .draftTeachingNote(teachingNote)
                .baselineDraftAnswer(baselineAnswer)
                .build());
    }

}
