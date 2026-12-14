package com.ragapi.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ragapi.util.TextSanitizer;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
public class CourseRagAnswer {
    private String answer;
    private Double confidence;
    private List<String> sources;
    private List<RagSourceEvidence> sourceEvidence;
    private String groundingType;
    private Boolean escalationRecommended;
    private String escalationReason;
    @JsonIgnore
    private TutorCacheHitMetadata cacheHitMetadata;
    /** Set only on an answer whose lesson passed the grounding check; internal, never sent to clients. */
    @JsonIgnore
    private AnswerProvenance provenance;
    /** Set where the outcome is decided; null for an answer not checked against course material. */
    private AnswerStatus answerStatus;
    /**
     * True only for a lesson written from a prompt that carried the chosen teaching strategy (or a
     * cached copy of one). Only such an answer is tagged with the strategy and counted for it.
     */
    @JsonIgnore
    private boolean teachingStrategyApplied;
    /** What a planned turn did (writer prompt, check, repairs); null on the previous path. Internal. */
    @JsonIgnore
    private TurnPipelineTrace turnTrace;

    @Builder
    public CourseRagAnswer(
            String answer,
            Double confidence,
            List<String> sources,
            List<RagSourceEvidence> sourceEvidence,
            String groundingType,
            Boolean escalationRecommended,
            String escalationReason,
            TutorCacheHitMetadata cacheHitMetadata,
            AnswerStatus answerStatus
    ) {
        setAnswer(answer);
        this.confidence = confidence;
        setSources(sources);
        this.sourceEvidence = sourceEvidence == null ? List.of() : sourceEvidence;
        this.groundingType = groundingType;
        this.escalationRecommended = escalationRecommended;
        setEscalationReason(escalationReason);
        this.cacheHitMetadata = cacheHitMetadata;
        this.answerStatus = answerStatus;
    }

    public void setAnswer(String answer) {
        this.answer = TextSanitizer.cleanForStudentAnswer(answer);
    }

    public void setSources(List<String> sources) {
        this.sources = TextSanitizer.cleanList(sources);
    }

    public void setEscalationReason(String escalationReason) {
        this.escalationReason = TextSanitizer.clean(escalationReason);
    }
}
