package com.ragapi.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiMessageInfo {

    private String messageId;
    private String role;
    private String content;
    private String mode;
    private Double confidence;
    private List<String> sources;
    private List<RagSourceEvidence> sourceEvidence;
    private String groundingType;
    /** {@link AnswerStatus} name; null when not checked against course material, or saved before it existed. */
    private String answerStatus;
    private String questionEscalationId;
    private String tutorSessionId;
    private String sessionPhase;
    private Boolean proactive;
    private Boolean pinned;
    private LocalDateTime pinnedAt;
    private String understandingAttemptId;
    private String understandingSelectedKey;
    private Boolean understandingCorrect;
    private LocalDateTime understandingAnsweredAt;
    private UnderstandingCheckPayload understandingCheck;
    private List<UnderstandingCheckAttempt> understandingCheckAttempts;
    private String teachingStrategy;
    private String teachingStrategyName;
    private String teachingStrategyReason;
    private Boolean teachingStrategyExploring;
    private LocalDateTime createdAt;
}




