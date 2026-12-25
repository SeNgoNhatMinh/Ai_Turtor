package com.ragapi.entity;

import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.UnderstandingCheckAttempt;
import com.ragapi.dto.UnderstandingCheckPayload;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

@Document(collection = "ai_messages")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiMessage {

    @Id
    private String id;

    private String conversationId;
    private String userId;
    private String role;
    private String content;
    private String mode;
    private Double confidence;
    private List<String> sources;
    private List<RagSourceEvidence> sourceEvidence;
    private String groundingType;
    private String questionEscalationId;
    private String tutorSessionId;
    private String sessionPhase;
    private Boolean proactive;
    private Boolean pinned;
    private LocalDateTime pinnedAt;
    private UnderstandingCheckPayload understandingCheck;
    private List<UnderstandingCheckAttempt> understandingCheckAttempts;
    private String understandingAttemptId;
    private String understandingSelectedKey;
    private Boolean understandingCorrect;
    private LocalDateTime understandingAnsweredAt;
    /**
     * Encoded answer key of this message's guided practice, written from the lesson
     * (see PracticeAnswerKey). Server-side only: no student projection maps it.
     */
    private String practiceAnswerKey;
    /** Primary teaching strategy (TeachingStrategyCatalog code) used for this explanation. */
    private String teachingStrategy;
    private String teachingStrategyName;
    /** Student-facing reason: still being tried, or proven for this student. */
    private String teachingStrategyReason;
    private Boolean teachingStrategyExploring;
    private LocalDateTime createdAt;
}
