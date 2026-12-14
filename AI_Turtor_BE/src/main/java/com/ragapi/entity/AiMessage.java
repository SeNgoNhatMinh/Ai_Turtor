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
    /** {@link com.ragapi.dto.AnswerStatus} name; absent on messages saved before it existed. */
    private String answerStatus;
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
    /** Primary teaching strategy (TeachingStrategyCatalog code) used for this explanation. */
    private String teachingStrategy;
    private String teachingStrategyName;
    /** Student-facing reason: still being tried, or proven for this student. */
    private String teachingStrategyReason;
    private Boolean teachingStrategyExploring;
    /*
     * Planned turn pipeline (absent on messages from the previous path). The four strategy states
     * are kept apart: the student-facing fields above are set only when the strategy was selected,
     * reached the prompt and the answer was delivered.
     */
    /** The turn (AI trace) id that wrote this answer. */
    private String turnId;
    /** {@link com.ragapi.harness.turn.TutorAction} name of that turn. */
    private String turnAction;
    /** Strategy code chosen for the turn, even when it was not shown. */
    private String teachingStrategySelected;
    /** The strategy directive was in the prompt the answering provider received. */
    private Boolean teachingStrategyDirectiveIncluded;
    /** The student received a usable answer. */
    private Boolean teachingStrategyDelivered;
    /** The answer shows the strategy's structure; null when no detector exists for it. */
    private Boolean teachingStrategyAdherence;
    private LocalDateTime createdAt;
}
