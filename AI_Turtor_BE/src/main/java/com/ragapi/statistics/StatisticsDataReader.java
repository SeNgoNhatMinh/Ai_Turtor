package com.ragapi.statistics;

import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.ChatMessage;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.AiAnswerReview;
import com.ragapi.harness.entity.ExpertTask;
import com.ragapi.harness.entity.KnowledgeCandidate;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.QuizSession;
import com.ragapi.harness.entity.TutorSession;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only access for the statistics pages. It reads only the fields the
 * statistics need (never message text) and changes no data. Kept apart from the
 * main repositories so the statistics feature does not touch them.
 */
@Component
@RequiredArgsConstructor
public class StatisticsDataReader {

    private static final int IN_CHUNK = 500;

    private final MongoTemplate mongoTemplate;

    /** courseIds == null means every course; studentId == null means every student. */
    public List<AiConversation> conversations(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "userId", studentId);
        query.fields().include("userId", "courseId", "classId");
        return mongoTemplate.find(query, AiConversation.class);
    }

    /** Role, time and recorded understanding-check answers of the given conversations. */
    public List<AiMessage> messages(Collection<String> conversationIds) {
        List<AiMessage> result = new ArrayList<>();
        List<String> ids = new ArrayList<>(conversationIds);
        for (int start = 0; start < ids.size(); start += IN_CHUNK) {
            Query query = new Query(Criteria.where("conversationId").in(ids.subList(start, Math.min(ids.size(), start + IN_CHUNK))));
            query.fields().include("conversationId", "role", "createdAt",
                    "understandingCheckAttempts.selectedKey", "understandingCheckAttempts.correct",
                    "understandingCheckAttempts.answeredAt", "understandingSelectedKey",
                    "understandingCorrect", "understandingAnsweredAt");
            result.addAll(mongoTemplate.find(query, AiMessage.class));
        }
        return result;
    }

    public List<TutorSession> sessions(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "studentId", studentId);
        query.fields().include("studentId", "courseId", "status", "supportLevel", "startedAt", "updatedAt");
        return mongoTemplate.find(query, TutorSession.class);
    }

    public List<QuestionEscalation> escalations(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "userId", studentId);
        query.fields().include("userId", "userName", "courseId", "classId", "status", "assignedMentorId", "assignedMentorName",
                "chatRoomId", "mentorAssignedAt", "createdAt");
        return mongoTemplate.find(query, QuestionEscalation.class);
    }

    /** Time of the first message a teacher (sender role MENTOR) wrote in each chat room; no message text. */
    public Map<String, LocalDateTime> firstStaffReplies(Collection<String> chatRoomIds) {
        Map<String, LocalDateTime> first = new HashMap<>();
        List<String> ids = new ArrayList<>(chatRoomIds);
        for (int start = 0; start < ids.size(); start += IN_CHUNK) {
            Query query = new Query(Criteria.where("chatRoomId").in(ids.subList(start, Math.min(ids.size(), start + IN_CHUNK)))
                    .and("senderRole").is("MENTOR"));
            query.fields().include("chatRoomId", "sentAt");
            for (ChatMessage message : mongoTemplate.find(query, ChatMessage.class)) {
                if (message.getChatRoomId() == null || message.getSentAt() == null) continue;
                first.merge(message.getChatRoomId(), message.getSentAt(), (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        return first;
    }

    /** Status of every question assigned to one teacher. */
    public List<String> escalationStatusesOf(String teacherId) {
        Query query = new Query(Criteria.where("assignedMentorId").is(teacherId));
        query.fields().include("status");
        return mongoTemplate.find(query, QuestionEscalation.class).stream().map(QuestionEscalation::getStatus).toList();
    }

    public List<CourseEnrollment> enrollments(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "studentId", studentId);
        query.fields().include("studentId", "studentCode", "studentName", "studentEmail", "courseId", "classId");
        return mongoTemplate.find(query, CourseEnrollment.class);
    }

    /** Answer reviews a senior has decided. */
    public List<AiAnswerReview> seniorAnswerReviews() {
        Query query = new Query(Criteria.where("seniorReviewerId").ne(null));
        query.fields().include("seniorReviewerId", "seniorReviewDecision", "seniorReviewedAt", "status");
        return mongoTemplate.find(query, AiAnswerReview.class);
    }

    /** Knowledge candidates that have a reviewer. */
    public List<KnowledgeCandidate> reviewedKnowledgeCandidates() {
        Query query = new Query(Criteria.where("reviewedBy").ne(null));
        query.fields().include("reviewedBy", "status", "reviewedAt");
        return mongoTemplate.find(query, KnowledgeCandidate.class);
    }

    /** Ratings that students gave to AI answers (no question or answer text). */
    public List<AiAnswerReview> answerRatings() {
        Query query = new Query();
        query.fields().include("studentId", "courseId", "reviewType", "rating", "helpful", "accurate",
                "reviewerRole", "createdAt");
        return mongoTemplate.find(query, AiAnswerReview.class);
    }

    /** Quiz attempts: who, which course, status, score and times (no questions or answers). */
    /** Quizzes of one student (same fields as {@link #quizzes()}). */
    public List<QuizSession> quizzesOf(String studentId) {
        Query query = new Query(Criteria.where("studentId").is(studentId));
        query.fields().include("studentId", "courseId", "classId", "quizType", "status", "score", "maxScore",
                "percentage", "createdAt", "submittedAt", "updatedAt");
        return mongoTemplate.find(query, QuizSession.class);
    }

    public List<QuizSession> quizzes() {
        Query query = new Query();
        query.fields().include("studentId", "courseId", "classId", "quizType", "status", "score", "maxScore",
                "percentage", "createdAt", "submittedAt", "updatedAt");
        return mongoTemplate.find(query, QuizSession.class);
    }

    public List<ExpertTask> expertTasks() {
        Query query = new Query(Criteria.where("createdBy").ne(null));
        query.fields().include("createdBy", "status", "createdAt");
        return mongoTemplate.find(query, ExpertTask.class);
    }

    private static Query scope(Collection<String> courseIds, String studentField, String studentId) {
        Query query = new Query();
        if (courseIds != null) query.addCriteria(Criteria.where("courseId").in(courseIds));
        if (studentId != null) query.addCriteria(Criteria.where(studentField).is(studentId));
        return query;
    }
}
