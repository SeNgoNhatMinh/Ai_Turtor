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
 * A student question the harness refused as outside the course. It is kept so the
 * teacher can check the refusal and, when the question belongs to the course after all,
 * write the answer that becomes course data.
 */
@Document(collection = HarnessCollections.OFF_TOPIC_QUESTIONS)
@CompoundIndex(name = "course_status_created", def = "{'courseId': 1, 'status': 1, 'createdAt': -1}")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OffTopicQuestion {
    public static final String STATUS_NEW = "NEW";
    /** The teacher agrees the question is outside the course. */
    public static final String STATUS_CONFIRMED_OFF_TOPIC = "CONFIRMED_OFF_TOPIC";
    /** The question belongs to the course: the refusal was wrong and the teacher wrote an answer. */
    public static final String STATUS_IN_COURSE = "IN_COURSE";
    public static final String STATUS_IGNORED = "IGNORED";

    @Id
    private String id;
    private String studentId;
    private String courseId;
    private String classId;
    private String conversationId;
    private String assistantMessageId;
    private String question;
    /** What the tutor told the student. */
    private String reply;
    /** Why the harness judged the question off-topic. */
    private String reason;
    /** SCOPE_GATE or INTENT_CLASSIFIER. */
    private String source;
    private String status;
    private String teacherNote;
    /** The teacher's answer when the question belongs to the course; exported as course data. */
    private String teacherAnswer;
    private String reviewedBy;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
}
