package com.ragapi.harness.model;

import com.ragapi.dto.RagQueryIntent;
import com.ragapi.harness.behavior.plan.TeachingPlan;
import com.ragapi.harness.turn.TurnPlan;
import lombok.Builder;

@Builder
public record CourseAnswerRequest(
        String question,
        String courseId,
        String classId,
        boolean textbookOnly,
        String draftChapter,
        String draftTeachingNote,
        String baselineDraftAnswer,
        String pedagogicalContext,
        String learnerMemoryContext,
        String teachingMode,
        String retrievalHint,
        RagQueryIntent ragQueryIntent,
        TeachingPlan teachingPlan,
        /* Strategy chosen for a shared answer: shapes the prompt and the cache variant, not personalization. */
        String teachingStrategyCode,
        String teachingStrategyInstruction,
        /* The turn plan of the planned pipeline; null on the previous path. */
        TurnPlan turnPlan
) {
}
