package com.ragapi.harness.entity;

import com.ragapi.harness.HarnessCollections;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Measured effect of one teaching strategy on one student in one course:
 * how many understanding-check answers given right after an explanation in
 * that strategy were correct. The tutor uses it to choose how to teach next.
 */
@Document(collection = HarnessCollections.STRATEGY_STATS)
@CompoundIndex(name = "student_course_strategy_unique", def = "{'studentId':1,'courseId':1,'strategyCode':1}", unique = true)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentStrategyStats {
    @Id
    private String id;
    private String studentId;
    private String courseId;
    private String strategyCode;
    /** Explanations given in this strategy. */
    private long uses;
    /** Understanding-check answers graded after those explanations. */
    private long checks;
    private long correct;
    private LocalDateTime lastUsedAt;
    private LocalDateTime lastCheckedAt;
}
