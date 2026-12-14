package com.ragapi.harness.entity;

import com.ragapi.harness.HarnessCollections;
import com.ragapi.dto.RagSourceEvidence;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

@Document(collection = HarnessCollections.ANSWER_CACHE)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CanonicalTutorAnswer {

    @Id
    private String id;
    private String courseId;
    private String classId;
    private String mode;
    private String question;
    private String answer;
    private Double confidence;
    private List<String> sources;
    private List<RagSourceEvidence> sourceEvidence;
    private String groundingType;
    /** Teaching-strategy variant the answer was written for; null = strategy-neutral. */
    private String teachingStrategy;
    /** Strategy prompt revision a strategy variant was written under; null for neutral and older entries. */
    private Integer strategyPromptRevision;
    /**
     * Planned turn pipeline variant (revision, action and activities, e.g. {@code tp1:EXPLAIN+probe})
     * the answer was written for; null for answers of the previous path. The two never mix.
     */
    private String turnVariant;
    /**
     * The grounding policy fingerprint the answer was checked under (RAG answers only). Null for
     * entries stored before answers were checked fail-closed; those are not reused.
     */
    private String groundingPolicy;
    /** What the answer was checked against; null for entries stored before provenance was kept. */
    private CachedAnswerProvenance provenance;
    /**
     * Set on a senior-reviewed answer when course material it may rely on changed after the review;
     * it is not reused until a senior reviews it again.
     */
    private LocalDateTime materialChangedAt;
    private List<Float> questionEmbedding;
    /**
     * ACTIVE, DISABLED, SENIOR_APPROVED, SENIOR_CORRECTED
     */
    private String reviewStatus;
    private String originalAnswer;
    private String seniorReviewerId;
    private String seniorReviewerName;
    private String seniorReviewNotes;
    private String linkedReviewId;
    private LocalDateTime seniorReviewedAt;
    @Builder.Default
    private long reuseCount = 0L;
    private LocalDateTime lastReusedAt;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
