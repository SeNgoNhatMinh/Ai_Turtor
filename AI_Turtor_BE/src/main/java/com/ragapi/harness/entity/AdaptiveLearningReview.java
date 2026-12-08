package com.ragapi.harness.entity;

import com.ragapi.harness.HarnessCollections;
import com.ragapi.dto.TeachingStrategyRecommendation;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Document(collection = HarnessCollections.ADAPTIVE_REVIEWS)
@CompoundIndex(name = "adaptive_review_question_cycle_unique", def = "{'studentId':1,'courseId':1,'questionCount':1}", unique = true)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdaptiveLearningReview {
    @Id
    private String id;
    private String studentId;
    @Transient
    private String studentName;
    @Transient
    private String studentCode;
    @Transient
    private String studentEmail;
    private String courseId;
    private String classId;
    /** CYCLE_10 for a completed 10-question cycle, EARLY_REPEATED_MISTAKES for an early rule-triggered review. */
    private String triggerType;
    /** Total student questions asked in this course when this review cycle triggered. */
    private Integer questionCount;
    /** Legacy session-based cycle counter, kept for reviews created before question-based cycles. */
    private Integer completedSessionCount;
    private List<String> sessionIds;
    private String status;
    private String currentSupportLevel;
    private String suggestedSupportLevel;
    private Integer overallPercent;
    private Integer knowledgePercent;
    private Integer practicePercent;
    private Integer independencePercent;
    private Integer confidencePercent;
    private String summary;
    private List<String> strengths;
    private List<String> knowledgeGaps;
    /** Legacy free-text styles kept for older clients. Prefer strategyRecommendations. */
    private List<String> teachingRecommendations;
    /** Structured AI recommendations keyed by TeachingStrategyCatalog codes. Not active until teacher approval. */
    @Builder.Default
    private List<TeachingStrategyRecommendation> strategyRecommendations = new ArrayList<>();
    /** How this student learns best, as observed by the reviewer. */
    private List<String> learnsBestWith;
    private List<String> struggleSignals;
    /** Recommendations the teacher kept checked, plus the teacher's own "Khác" strategy. */
    private List<String> teacherSelectedStrategies;
    private String teacherCustomStrategy;
    private List<Map<String, Object>> evidence;
    private String teacherId;
    private String teacherFeedback;
    private String teacherDecision;
    private String appliedDirectiveId;
    private String evaluationError;
    /** Prompt version that produced the assessment; null means the pre-budget prompt (v1). */
    private Integer assessmentVersion;
    private LocalDateTime createdAt;
    private LocalDateTime reviewedAt;
    private LocalDateTime updatedAt;
}
