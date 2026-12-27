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
import jakarta.annotation.PreDestroy;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Read-only access for the statistics pages. It reads only the fields the
 * statistics need (never message text) and changes no data. Kept apart from the
 * main repositories so the statistics feature does not touch them.
 *
 * Speed: the database may be far away (Atlas), and one statistics page calls several APIs that read the same
 * whole collections. Reads of a whole collection are therefore shared for {@link #SHARED_FOR_MS} ms: requests in
 * that time (also at the same moment) use one read. {@link #prefetch()} starts these reads side by side. Reads of
 * one course or one student are not shared. The statistics code only reads these lists and never changes them.
 */
@Component
public class StatisticsDataReader {

    private static final int IN_CHUNK = 500;
    /** How long a read of a whole collection is shared. Statistics may be this much behind the database. */
    static final long SHARED_FOR_MS = 30_000;
    /** Above this many conversations, messages are taken from the shared read of all messages. */
    private static final int SHARED_MESSAGES_FROM = 100;

    private final MongoTemplate mongoTemplate;
    private final ExecutorService loader = Executors.newFixedThreadPool(4, task -> {
        Thread thread = new Thread(task, "statistics-reader");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Shared> shared = new ConcurrentHashMap<>();

    public StatisticsDataReader(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @PreDestroy
    void stop() {
        loader.shutdownNow();
    }

    /** Starts the shared reads side by side, so a request does not wait for them one after the other. */
    public void prefetch() {
        conversationsAsync();
        messagesAsync();
        sessionsAsync();
        escalationsAsync();
        enrollmentsAsync();
        quizzesAsync();
        answerRatingsAsync();
    }

    private record Shared(CompletableFuture<List<?>> future, long startedAt) {
    }

    @SuppressWarnings("unchecked")
    private <T> CompletableFuture<List<T>> share(String key, Supplier<List<T>> read) {
        long now = System.currentTimeMillis();
        Shared entry = shared.compute(key, (name, current) -> current != null
                && now - current.startedAt() < SHARED_FOR_MS && !current.future().isCompletedExceptionally()
                ? current
                : new Shared(CompletableFuture.supplyAsync(() -> List.copyOf(read.get()), loader), now));
        return (CompletableFuture<List<T>>) (CompletableFuture<?>) entry.future();
    }

    private static <T> List<T> join(CompletableFuture<List<T>> future) {
        try {
            return future.join();
        } catch (CompletionException error) {
            if (error.getCause() instanceof RuntimeException cause) throw cause;
            throw error;
        }
    }

    private CompletableFuture<List<AiConversation>> conversationsAsync() {
        return share("conversations", () -> readConversations(null, null));
    }

    private CompletableFuture<List<AiMessage>> messagesAsync() {
        return share("messages", () -> mongoTemplate.find(messageQuery(new Query()), AiMessage.class));
    }

    private CompletableFuture<List<TutorSession>> sessionsAsync() {
        return share("sessions", () -> readSessions(null, null));
    }

    private CompletableFuture<List<QuestionEscalation>> escalationsAsync() {
        return share("escalations", () -> readEscalations(null, null));
    }

    private CompletableFuture<List<CourseEnrollment>> enrollmentsAsync() {
        return share("enrollments", () -> readEnrollments(null, null));
    }

    private CompletableFuture<List<QuizSession>> quizzesAsync() {
        return share("quizzes", this::readQuizzes);
    }

    private CompletableFuture<List<AiAnswerReview>> answerRatingsAsync() {
        return share("answerRatings", this::readAnswerRatings);
    }

    /** courseIds == null means every course; studentId == null means every student. */
    public List<AiConversation> conversations(Collection<String> courseIds, String studentId) {
        return courseIds == null && studentId == null ? join(conversationsAsync()) : readConversations(courseIds, studentId);
    }

    private List<AiConversation> readConversations(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "userId", studentId);
        query.fields().include("userId", "courseId", "classId");
        return mongoTemplate.find(query, AiConversation.class);
    }

    /** Role, time and recorded understanding-check answers of the given conversations. */
    public List<AiMessage> messages(Collection<String> conversationIds) {
        if (conversationIds.size() > SHARED_MESSAGES_FROM) {
            // Many conversations: one shared read of all messages, kept to the asked conversations.
            Set<String> wanted = new HashSet<>(conversationIds);
            return join(messagesAsync()).stream().filter(message -> wanted.contains(message.getConversationId())).toList();
        }
        List<AiMessage> result = new ArrayList<>();
        List<String> ids = new ArrayList<>(conversationIds);
        for (int start = 0; start < ids.size(); start += IN_CHUNK) {
            Query query = new Query(Criteria.where("conversationId").in(ids.subList(start, Math.min(ids.size(), start + IN_CHUNK))));
            result.addAll(mongoTemplate.find(messageQuery(query), AiMessage.class));
        }
        return result;
    }

    private static Query messageQuery(Query query) {
        query.fields().include("conversationId", "role", "createdAt",
                "understandingCheckAttempts.selectedKey", "understandingCheckAttempts.correct",
                "understandingCheckAttempts.answeredAt", "understandingSelectedKey",
                "understandingCorrect", "understandingAnsweredAt");
        return query;
    }

    public List<TutorSession> sessions(Collection<String> courseIds, String studentId) {
        return courseIds == null && studentId == null ? join(sessionsAsync()) : readSessions(courseIds, studentId);
    }

    private List<TutorSession> readSessions(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "studentId", studentId);
        query.fields().include("studentId", "courseId", "status", "supportLevel", "startedAt", "updatedAt");
        return mongoTemplate.find(query, TutorSession.class);
    }

    public List<QuestionEscalation> escalations(Collection<String> courseIds, String studentId) {
        return courseIds == null && studentId == null ? join(escalationsAsync()) : readEscalations(courseIds, studentId);
    }

    private List<QuestionEscalation> readEscalations(Collection<String> courseIds, String studentId) {
        Query query = scope(courseIds, "userId", studentId);
        query.fields().include("userId", "userName", "courseId", "classId", "status", "assignedMentorId", "assignedMentorName",
                "chatRoomId", "mentorAssignedAt", "createdAt", "hiddenFromAdminAt", "hiddenFromMentorInboxAt");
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
        return courseIds == null && studentId == null ? join(enrollmentsAsync()) : readEnrollments(courseIds, studentId);
    }

    private List<CourseEnrollment> readEnrollments(Collection<String> courseIds, String studentId) {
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
        return join(answerRatingsAsync());
    }

    private List<AiAnswerReview> readAnswerRatings() {
        Query query = new Query();
        query.fields().include("studentId", "courseId", "reviewType", "rating", "helpful", "accurate",
                "reviewerRole", "createdAt");
        return mongoTemplate.find(query, AiAnswerReview.class);
    }

    /** Quizzes of one student (same fields as {@link #quizzes()}). */
    public List<QuizSession> quizzesOf(String studentId) {
        Query query = new Query(Criteria.where("studentId").is(studentId));
        query.fields().include("studentId", "courseId", "classId", "quizType", "status", "score", "maxScore",
                "percentage", "createdAt", "submittedAt", "updatedAt");
        return mongoTemplate.find(query, QuizSession.class);
    }

    /** Quiz attempts: who, which course, status, score and times (no questions or answers). */
    public List<QuizSession> quizzes() {
        return join(quizzesAsync());
    }

    private List<QuizSession> readQuizzes() {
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
