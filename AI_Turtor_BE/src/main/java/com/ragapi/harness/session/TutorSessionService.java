package com.ragapi.harness.session;
import static com.ragapi.util.ValidationUtils.requireText;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.curriculum.CourseCurriculumOverviewService;
import com.ragapi.harness.directive.PedagogicalDirectiveService;
import com.ragapi.harness.entity.StudentCourseMemory;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.harness.entity.TutorSessionSummary;
import com.ragapi.harness.repository.StudentCourseMemoryRepository;
import com.ragapi.harness.repository.TutorSessionRepository;
import com.ragapi.harness.repository.TutorSessionSummaryRepository;
import com.ragapi.harness.review.AdaptiveLearningReviewService;
import com.ragapi.service.chat.AiConversationService;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.notification.RealtimeEventService;

import com.ragapi.dto.AiConversationSummary;
import com.ragapi.dto.CourseCurriculumOverview;
import com.ragapi.dto.OpenTutorSessionRequest;
import com.ragapi.dto.SuggestionItem;
import com.ragapi.dto.UpdateTutorSessionRequest;
import com.ragapi.entity.*;
import com.ragapi.repository.*;
import com.ragapi.harness.util.LearningPathParser;
import com.ragapi.harness.util.TutorStudySuggestionUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;


@Service
@RequiredArgsConstructor
public class TutorSessionService {
    private static final Set<String> PHASES =
            Set.of("OPEN", "DIAGNOSTIC", "TEACH", "PRACTICE", "REFLECT", "CLOSED");
    private final TutorSessionRepository sessionRepository;
    private final TutorSessionSummaryRepository summaryRepository;
    private final StudentCourseMemoryRepository memoryRepository;
    private final AiMessageRepository messageRepository;
    private final com.ragapi.repository.AiConversationRepository conversationRepository;
    private final AiConversationService conversationService;
    private final ChapterOutlineService chapterOutlineService;
    private final CourseCurriculumOverviewService curriculumOverviewService;
    private final RealtimeEventService realtimeEvents;
    private final ClassRosterService classRosterService;
    private final PedagogicalDirectiveService directiveService;
    private final AdaptiveLearningReviewService adaptiveLearningReviewService;

    public Map<String, Object> openOrResume(OpenTutorSessionRequest request) {
        if (request == null) throw new IllegalArgumentException("request is required");
        String studentId = requireText(request.getStudentId(), "studentId");
        String courseId = requireText(request.getCourseId(), "courseId");
        Optional<TutorSession> active = sessionRepository
                .findFirstByStudentIdAndCourseIdAndStatusOrderByUpdatedAtDesc(studentId, courseId, "ACTIVE");
        if (active.isPresent()) {
            TutorSession session = active.get();
            refreshTeacherControlledSupport(session, request.getClassId());
            boolean suggestionsChanged = refreshOpeningSuggestions(session);
            AiConversationSummary conversation = ensureTutorConversation(
                    session, studentId, courseId, request.getClassId());
            AiMessage openingMessage = ensureOpeningMessage(
                    session, studentId, conversation.getConversationId(), suggestionsChanged);
            String eventType = openingMessage == null ? "TUTOR_SESSION_UPDATED" : "TUTOR_SESSION_OPENED";
            publishTutorSession(eventType, session, conversation.getConversationId(), openingMessage);
            return response(session, conversation.getConversationId(), openingMessage, true);
        }

        LocalDateTime now = LocalDateTime.now();
        List<String> suggestions = suggestedTopics(studentId, courseId);
        String supportLevel = resolveSupportLevel(studentId, courseId, request.getClassId());
        TutorSession session = sessionRepository.save(TutorSession.builder()
                .id(UUID.randomUUID().toString())
                .studentId(studentId)
                .courseId(courseId)
                .classId(trimToNull(request.getClassId()))
                .topic(trimToNull(request.getTopic()))
                .goal(trimToNull(request.getGoal()))
                .status("ACTIVE")
                .phase("OPEN")
                .supportLevel(supportLevel)
                .suggestedTopics(suggestions)
                .startedAt(now)
                .updatedAt(now)
                .build());

        AiConversationSummary conversation = conversationService.createTutorConversation(
                studentId, courseId, request.getClassId(), session.getId());
        ensureConversationIds(session).add(conversation.getConversationId());
        sessionRepository.save(session);
        AiMessage message = appendOpening(session, studentId, conversation.getConversationId());
        publishTutorSession("TUTOR_SESSION_OPENED", session, conversation.getConversationId(), message);
        return response(session, conversation.getConversationId(), message, false);
    }

    public TutorSession update(String sessionId, UpdateTutorSessionRequest request) {
        TutorSession session = requireSession(sessionId);
        if (request == null) throw new IllegalArgumentException("request is required");
        if (request.getTopic() != null) session.setTopic(trimToNull(request.getTopic()));
        if (request.getGoal() != null) session.setGoal(trimToNull(request.getGoal()));
        if (request.getPhase() != null && !request.getPhase().isBlank()) {
            String phase = request.getPhase().trim().toUpperCase(Locale.ROOT);
            if (!PHASES.contains(phase)) throw new IllegalArgumentException("Unsupported tutor phase");
            session.setPhase(phase);
        }
        if (request.getSupportLevel() != null) {
            throw new IllegalArgumentException("supportLevel is teacher-controlled and cannot be changed by a student session");
        }
        session.setUpdatedAt(LocalDateTime.now());
        return sessionRepository.save(session);
    }

    public TutorSessionSummary close(String sessionId) {
        TutorSession session = requireSession(sessionId);
        TutorSessionSummary existing = summaryRepository.findBySessionId(sessionId).orElse(null);
        if (existing != null) return existing;

        List<AiMessage> messages = session.getConversationIds().stream()
                .filter(Objects::nonNull)
                .flatMap(id -> messageRepository.findByConversationIdOrderByCreatedAtAsc(id).stream())
                .sorted(Comparator.comparing(AiMessage::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        List<String> questions = messages.stream()
                .filter(message -> "STUDENT".equalsIgnoreCase(message.getRole()))
                .map(AiMessage::getContent)
                .filter(Objects::nonNull)
                .toList();
        StudentCourseMemory memory = memoryRepository
                .findByStudentIdAndCourseId(session.getStudentId(), session.getCourseId())
                .orElse(null);
        List<String> nextSteps = memory == null ? List.of() :
                firstNonEmpty(memory.getImproveSuggestions(), memory.getWeakTopics(), 4);
        List<String> covered = new ArrayList<>();
        if (session.getTopic() != null) covered.add(session.getTopic());
        questions.stream().limit(4).forEach(question -> {
            if (!covered.contains(question)) covered.add(question);
        });
        String summaryText = questions.isEmpty()
                ? "Sinh viên đã mở buổi học nhưng chưa thực hiện lượt học nào."
                : "Sinh viên đã thực hiện " + questions.size() + " lượt học"
                + (session.getTopic() == null ? "." : " về chủ đề " + session.getTopic() + ".");
        TutorSessionSummary summary = summaryRepository.save(TutorSessionSummary.builder()
                .id(UUID.randomUUID().toString())
                .sessionId(session.getId())
                .studentId(session.getStudentId())
                .courseId(session.getCourseId())
                .classId(session.getClassId())
                .topic(session.getTopic())
                .supportLevel(session.getSupportLevel())
                .summaryText(summaryText)
                .topicsCovered(covered)
                .misconceptions(memory == null ? List.of() : limit(memory.getWeakTopics(), 4))
                .strengths(memory == null ? List.of() : limit(memory.getLearnedTopics(), 4))
                .recommendedNextSteps(nextSteps)
                .conversationIds(new ArrayList<>(session.getConversationIds()))
                .studentTurnCount(questions.size())
                .generationMethod("STRUCTURED_V1")
                .createdAt(LocalDateTime.now())
                .sharedWithTeacherAt(LocalDateTime.now())
                .build());
        session.setStatus("COMPLETED");
        session.setPhase("CLOSED");
        session.setSummaryId(summary.getId());
        session.setCompletedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        return summary;
    }

    /**
     * Summaries the teacher can open, backed by real messages: a summary whose conversations
     * hold no student turn is not listed, and turns/times come from the messages themselves.
     */
    public List<TutorSessionSummary> listTeacherSummaries(String courseId, String classId) {
        String safeCourseId = requireText(courseId, "courseId");
        String safeClassId = requireText(classId, "classId");
        List<TutorSessionSummary> summaries = summaryRepository.findByCourseIdAndClassIdOrderByCreatedAtDesc(
                safeCourseId, safeClassId);
        Map<String, CourseEnrollment> roster = classRosterService.indexClassStudents(safeCourseId, safeClassId);
        Map<String, com.ragapi.repository.ConversationActivity> activity = activityOf(
                summaries.stream().map(TutorSessionSummary::getConversationIds).toList());
        List<TutorSessionSummary> real = new ArrayList<>();
        for (TutorSessionSummary summary : summaries) {
            ChatActivity chat = ChatActivity.of(summary.getConversationIds(), activity);
            if (chat.studentTurns() == 0) continue;
            attachStudentIdentity(summary, roster);
            summary.setStudentTurnCount(chat.studentTurns());
            summary.setFirstMessageAt(chat.firstAt());
            summary.setLastMessageAt(chat.lastAt());
            real.add(summary);
        }
        real.sort(java.util.Comparator.comparing(TutorSessionSummary::getLastMessageAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return real;
    }

    /**
     * Study sessions the teacher can open, as they are in the chat history: sessions with no
     * student turn (empty or deleted conversations) are dropped, sessions over the same
     * conversations are listed once, and turns/times come from the real messages — never from
     * updatedAt, which a later summary run moves to "now".
     */
    public List<TutorSession> listTeacherSessions(String courseId, String classId) {
        String safeCourseId = requireText(courseId, "courseId");
        String safeClassId = requireText(classId, "classId");
        List<TutorSession> sessions = sessionRepository.findByCourseIdAndClassIdOrderByUpdatedAtDesc(
                safeCourseId, safeClassId);
        Map<String, CourseEnrollment> roster = classRosterService.indexClassStudents(safeCourseId, safeClassId);
        Map<String, com.ragapi.repository.ConversationActivity> activity = activityOf(
                sessions.stream().map(TutorSession::getConversationIds).toList());
        Map<String, TutorSession> byChat = new java.util.LinkedHashMap<>();
        for (TutorSession session : sessions) {
            ChatActivity chat = ChatActivity.of(session.getConversationIds(), activity);
            if (chat.studentTurns() == 0) continue;
            attachStudentIdentity(session, roster);
            session.setStudentTurnCount(chat.studentTurns());
            session.setFirstMessageAt(chat.firstAt());
            session.setLastMessageAt(chat.lastAt());
            String key = session.getStudentId() + "|" + String.join(",", chat.conversationIds());
            TutorSession kept = byChat.get(key);
            if (kept == null || isNewer(session, kept)) {
                byChat.put(key, session);
            }
        }
        List<TutorSession> real = new ArrayList<>(byChat.values());
        real.addAll(conversationsOutsideSessions(safeCourseId, safeClassId, roster, real));
        real.sort(java.util.Comparator.comparing(TutorSession::getLastMessageAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return real;
    }

    /** Prefix of a listed chat that is a plain conversation, not a recorded study session. */
    public static final String CONVERSATION_PREFIX = "conv:";
    public static final String STATUS_CONVERSATION = "CONVERSATION";

    /**
     * The student's real conversations in this class that no listed session covers. Most chats
     * never get a study session, so without these the teacher missed most of the history.
     */
    private List<TutorSession> conversationsOutsideSessions(
            String courseId, String classId, Map<String, CourseEnrollment> roster, List<TutorSession> listed) {
        if (conversationRepository == null) return List.of();
        java.util.Set<String> covered = new java.util.HashSet<>();
        listed.forEach(session -> covered.addAll(session.getConversationIds()));
        List<com.ragapi.entity.AiConversation> conversations = conversationRepository.findByCourseId(courseId).stream()
                .filter(conversation -> conversation.getId() != null && !covered.contains(conversation.getId()))
                .filter(conversation -> inClass(conversation, classId, roster))
                .toList();
        Map<String, com.ragapi.repository.ConversationActivity> activity = activityOf(
                conversations.stream().map(conversation -> List.of(conversation.getId())).toList());
        List<TutorSession> extra = new ArrayList<>();
        for (com.ragapi.entity.AiConversation conversation : conversations) {
            ChatActivity chat = ChatActivity.of(List.of(conversation.getId()), activity);
            if (chat.studentTurns() == 0) continue;
            TutorSession session = conversationSession(conversation, classId);
            attachStudentIdentity(session, roster);
            session.setStudentTurnCount(chat.studentTurns());
            session.setFirstMessageAt(chat.firstAt());
            session.setLastMessageAt(chat.lastAt());
            extra.add(session);
        }
        return extra;
    }

    private static boolean inClass(com.ragapi.entity.AiConversation conversation, String classId,
                                   Map<String, CourseEnrollment> roster) {
        String own = conversation.getClassId();
        if (own != null && !own.isBlank()) return own.trim().equalsIgnoreCase(classId);
        return conversation.getUserId() != null && roster.containsKey(conversation.getUserId());
    }

    /** A read-only session view of one conversation; never saved. */
    private static TutorSession conversationSession(com.ragapi.entity.AiConversation conversation, String classId) {
        TutorSession session = new TutorSession();
        session.setId(CONVERSATION_PREFIX + conversation.getId());
        session.setStudentId(conversation.getUserId());
        session.setCourseId(conversation.getCourseId());
        session.setClassId(conversation.getClassId() == null || conversation.getClassId().isBlank()
                ? classId : conversation.getClassId());
        session.setTopic(conversation.getTitle());
        session.setStatus(STATUS_CONVERSATION);
        session.setConversationIds(new ArrayList<>(List.of(conversation.getId())));
        session.setStartedAt(conversation.getCreatedAt());
        session.setUpdatedAt(conversation.getLastMessageAt() != null
                ? conversation.getLastMessageAt() : conversation.getUpdatedAt());
        return session;
    }

    private static boolean isNewer(TutorSession candidate, TutorSession kept) {
        LocalDateTime a = candidate.getUpdatedAt();
        LocalDateTime b = kept.getUpdatedAt();
        return a != null && (b == null || a.isAfter(b));
    }

    private Map<String, com.ragapi.repository.ConversationActivity> activityOf(List<List<String>> idLists) {
        java.util.Set<String> ids = idLists.stream()
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .filter(id -> id != null && !id.isBlank())
                .collect(java.util.stream.Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        Map<String, com.ragapi.repository.ConversationActivity> byId = new java.util.HashMap<>();
        for (var row : messageRepository.activityPerConversation(ids)) {
            if (row != null && row.getConversationId() != null) byId.put(row.getConversationId(), row);
        }
        return byId;
    }

    /** Real activity of the conversations behind one session or summary. */
    private record ChatActivity(List<String> conversationIds, int studentTurns,
                                LocalDateTime firstAt, LocalDateTime lastAt) {
        static ChatActivity of(List<String> ids,
                               Map<String, com.ragapi.repository.ConversationActivity> activity) {
            List<String> live = new ArrayList<>();
            long turns = 0;
            LocalDateTime first = null;
            LocalDateTime last = null;
            for (String id : ids == null ? List.<String>of() : ids.stream().distinct().sorted().toList()) {
                var row = id == null ? null : activity.get(id);
                if (row == null || row.getMessages() == 0) continue;
                live.add(id);
                turns += row.getStudentTurns();
                if (row.getFirstAt() != null && (first == null || row.getFirstAt().isBefore(first))) first = row.getFirstAt();
                if (row.getLastAt() != null && (last == null || row.getLastAt().isAfter(last))) last = row.getLastAt();
            }
            return new ChatActivity(live, (int) turns, first, last);
        }
    }

    public List<TutorSession> listStudentSessions(String studentId, String courseId) {
        return sessionRepository.findByStudentIdAndCourseIdOrderByStartedAtDesc(
                requireText(studentId, "studentId"), requireText(courseId, "courseId"));
    }

    public TutorSession getSession(String sessionId) {
        return requireSession(sessionId);
    }

    /** A chat from the teacher list: a study session or a "conv:" conversation. Read-only. */
    public TutorSession getListedChat(String sessionId) {
        return requireListedChat(sessionId);
    }

    /**
     * Applies the authoritative level resolved for this request before its tutor prompt is built.
     */
    public TutorSession synchronizeTeacherControlledSupport(
            String sessionId,
            String requestedClassId,
            String canonicalSupportLevel
    ) {
        TutorSession session = requireSession(sessionId);
        synchronizeTeacherControlledSupport(session, requestedClassId, canonicalSupportLevel);
        return session;
    }

    public TutorSession registerConversation(String sessionId, String conversationId) {
        TutorSession session = requireSession(sessionId);
        if (conversationId != null && !conversationId.isBlank()
                && !session.getConversationIds().contains(conversationId)) {
            session.getConversationIds().add(conversationId);
            session.setUpdatedAt(LocalDateTime.now());
            return sessionRepository.save(session);
        }
        return session;
    }

    public TutorSession recordStudentTurn(String sessionId, String conversationId) {
        TutorSession session = registerConversation(sessionId, conversationId);
        refreshTeacherControlledSupport(session, session.getClassId());
        long studentTurns = session.getConversationIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .mapToLong(id -> messageRepository.countByConversationIdAndRole(id, "STUDENT"))
                .sum();
        if (studentTurns >= 10 && "ACTIVE".equalsIgnoreCase(session.getStatus())) {
            close(sessionId);
            return requireSession(sessionId);
        }
        session.setUpdatedAt(LocalDateTime.now());
        return sessionRepository.save(session);
    }

    public TutorSession applyLearningPath(String sessionId, String topic, List<SuggestionItem> lessons) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        TutorSession session = requireSession(sessionId);
        if ("COMPLETED".equalsIgnoreCase(session.getStatus())) {
            return session;
        }
        List<String> starters = LearningPathParser.lessonStarterTexts(lessons);
        if (!starters.isEmpty()) {
            session.setSuggestedTopics(new ArrayList<>(starters));
            if ("OPEN".equalsIgnoreCase(session.getPhase())
                    || "DIAGNOSTIC".equalsIgnoreCase(session.getPhase())) {
                session.setPhase("TEACH");
            }
        }
        if (session.getTopic() == null || session.getTopic().isBlank()) {
            session.setTopic(trimToNull(topic));
        }
        session.setUpdatedAt(LocalDateTime.now());
        TutorSession saved = sessionRepository.save(session);
        publishTutorSession("TUTOR_SESSION_UPDATED", saved, lastConversationId(saved), null);
        return saved;
    }

    public String courseChapterTitleHints(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return "";
        }
        try {
            List<String> titles = chapterOutlineService.suggestChapters(courseId).stream()
                    .map(view -> view.getTitle())
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(title -> !title.isBlank())
                    .limit(12)
                    .toList();
            if (titles.isEmpty()) {
                return "";
            }
            StringBuilder hints = new StringBuilder(
                    "- Course chapter titles that may inform a lesson path (facts still come from retrieved materials):\n");
            titles.forEach(title -> hints.append("  - ").append(title).append("\n"));
            return hints.toString().trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    public TutorSessionSummary getSummary(String summaryId) {
        TutorSessionSummary summary = summaryRepository.findById(requireText(summaryId, "summaryId"))
                .orElseThrow(() -> new IllegalArgumentException("Tutor session summary not found"));
        attachStudentIdentity(summary, null);
        return summary;
    }

    public List<AiMessage> getSummaryTranscript(String summaryId) {
        TutorSessionSummary summary = getSummary(summaryId);
        return transcriptForConversations(summary.getConversationIds());
    }

    public List<AiMessage> getSessionTranscript(String sessionId) {
        TutorSession session = requireListedChat(sessionId);
        return transcriptForConversations(session.getConversationIds());
    }

    /**
     * Starter topics are learning orientation, so they come from the official
     * syllabus (plus this student's own weak/recent topics) — never from RAG
     * material headings. Materials only ground the answers themselves.
     */
    private List<String> suggestedTopics(String studentId, String courseId) {
        Optional<StudentCourseMemory> memory = memoryRepository.findByStudentIdAndCourseId(studentId, courseId);
        List<String> weakTopics = memory
                .map(item -> limit(item.getWeakTopics(), 3))
                .orElse(List.of());
        List<String> recentQuestions = memory
                .map(StudentCourseMemory::getRecentQuestions)
                .orElse(List.of());
        List<String> personal = new ArrayList<>();
        personal.addAll(TutorStudySuggestionUtils.askedTopicChips(recentQuestions));
        weakTopics.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(topic -> !topic.isBlank())
                .forEach(personal::add);

        CourseCurriculumOverview overview = CourseCurriculumOverview.empty(courseId);
        try {
            overview = curriculumOverviewService.forCourse(courseId);
        } catch (Exception ignored) {
            // Without a syllabus there are no invented starters; personal topics still apply.
        }
        return CourseCurriculumOverviewService.promptSuggestions(overview, personal);
    }

    private AiConversationSummary ensureTutorConversation(
            TutorSession session, String studentId, String courseId, String classId) {
        List<String> ids = ensureConversationIds(session);
        String existingId = lastConversationId(session);
        return conversationService.findOwnedSummary(existingId, studentId)
                .orElseGet(() -> {
                    ids.removeIf(id -> id == null || id.isBlank()
                            || !conversationService.existsForUser(id, studentId));
                    AiConversationSummary created = conversationService.createTutorConversation(
                            studentId, courseId, classId, session.getId());
                    ids.add(created.getConversationId());
                    session.setUpdatedAt(LocalDateTime.now());
                    sessionRepository.save(session);
                    return created;
                });
    }

    private List<String> ensureConversationIds(TutorSession session) {
        if (session.getConversationIds() == null) {
            session.setConversationIds(new ArrayList<>());
        }
        return session.getConversationIds();
    }

    private boolean refreshOpeningSuggestions(TutorSession session) {
        List<String> current = session.getSuggestedTopics() == null ? List.of() : session.getSuggestedTopics();
        List<String> refreshed = suggestedTopics(session.getStudentId(), session.getCourseId());
        if (current.equals(refreshed)) {
            return false;
        }
        session.setSuggestedTopics(refreshed);
        session.setUpdatedAt(LocalDateTime.now());
        sessionRepository.save(session);
        return true;
    }

    private AiMessage ensureOpeningMessage(
            TutorSession session, String studentId, String conversationId, boolean rewriteStaleOpening) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        List<AiMessage> existing = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
        if (existing.isEmpty()) {
            return appendOpening(session, studentId, conversationId);
        }
        AiMessage only = existing.get(0);
        if (isProactiveAssistant(only)) {
            String expectedOpening = buildOpening(session);
            if (rewriteStaleOpening
                    || isStaleOpening(session, only.getContent())
                    || !expectedOpening.equals(only.getContent())) {
                only.setContent(expectedOpening);
                return messageRepository.save(only);
            }
        }
        return null;
    }

    private boolean isProactiveAssistant(AiMessage message) {
        return message != null
                && "ASSISTANT".equalsIgnoreCase(message.getRole())
                && Boolean.TRUE.equals(message.getProactive());
    }

    private boolean isStaleOpening(TutorSession session, String content) {
        if (content == null || content.isBlank()) {
            return true;
        }
        String lower = content.toLowerCase(Locale.ROOT);
        if (lower.contains("about the author")
                || lower.contains("about the technical")
                || lower.contains("a timeline of java")
                || lower.contains("gồm những nội dung nào")
                || lower.contains("a string is a sequence")
                || lower.contains("adding new functions")
                || lower.contains("outline of the book")
                || lower.contains("roadmap for readers")
                || lower.contains("internet and web resources")) {
            return true;
        }
        // Openings written by older templates: duplicated keyword list, repeated
        // suggestion list, or invented roadmap/summary lines.
        if (lower.contains("gợi ý từ khóa")
                || lower.contains("chủ đề gợi ý của môn học")
                || lower.contains("gợi ý từ lộ trình của bạn")
                || lower.contains("mình sẽ đồng hành")
                || lower.contains("chương trình học chính thức của môn")) {
            return true;
        }
        if (hasNumberedLessonPath(session)) {
            return false;
        }
        return !lower.contains("các chủ đề trọng tâm")
                && !lower.contains("nội dung chính trong chương trình học")
                && !lower.contains("chưa có thông tin syllabus");
    }

    private boolean hasNumberedLessonPath(TutorSession session) {
        List<String> suggestions = session == null || session.getSuggestedTopics() == null
                ? List.of()
                : session.getSuggestedTopics();
        return suggestions.stream().anyMatch(TutorStudySuggestionUtils::looksNumberedLesson);
    }

    private AiMessage appendOpening(TutorSession session, String studentId, String conversationId) {
        String opening = buildOpening(session);
        if (opening == null || opening.isBlank() || conversationId == null || conversationId.isBlank()) {
            return null;
        }
        return conversationService.appendProactiveAssistantMessage(
                conversationId, studentId, session.getId(), "OPEN", opening);
    }

    private void publishTutorSession(
            String eventType, TutorSession session, String conversationId, AiMessage openingMessage) {
        if (session == null || session.getStudentId() == null || session.getStudentId().isBlank()) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("session", session);
        data.put("conversationId", conversationId == null ? "" : conversationId);
        data.put("courseId", session.getCourseId() == null ? "" : session.getCourseId());
        data.put("openingMessage", openingPayload(openingMessage, session));
        realtimeEvents.publishToUser(
                session.getStudentId(),
                eventType,
                "TUTOR_SESSION",
                session.getId(),
                session.getStatus(),
                data);
    }

    private Map<String, Object> openingPayload(AiMessage openingMessage, TutorSession session) {
        if (openingMessage == null) {
            return Map.of();
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("messageId", openingMessage.getId());
        payload.put("role", openingMessage.getRole());
        payload.put("content", openingMessage.getContent());
        payload.put("proactive", true);
        payload.put("sessionPhase", session == null ? "OPEN" : session.getPhase());
        return payload;
    }

    private String lastConversationId(TutorSession session) {
        if (session == null || session.getConversationIds() == null) {
            return "";
        }
        return session.getConversationIds().stream()
                .filter(Objects::nonNull)
                .filter(id -> !id.isBlank())
                .reduce((first, second) -> second)
                .orElse("");
    }

    private String resolveSupportLevel(String studentId, String courseId, String classId) {
        // Explicit teacher directives always win. Otherwise, apply a sufficiently supported
        // adaptive recommendation from the latest 10-session review.
        if (directiveService.hasActiveDirective(studentId, courseId, classId)) {
            return directiveService.resolveSupportLevel(studentId, courseId, classId);
        }
        return adaptiveLearningReviewService.adaptiveSupportLevel(studentId, courseId, classId)
                .orElseGet(() -> directiveService.resolveSupportLevel(studentId, courseId, classId));
    }

    private void refreshTeacherControlledSupport(TutorSession session, String requestedClassId) {
        String classId = trimToNull(requestedClassId);
        if (classId == null) {
            classId = trimToNull(session.getClassId());
        }
        String currentLevel = resolveSupportLevel(session.getStudentId(), session.getCourseId(), classId);
        synchronizeTeacherControlledSupport(session, classId, currentLevel);
    }

    private void synchronizeTeacherControlledSupport(
            TutorSession session,
            String requestedClassId,
            String canonicalSupportLevel
    ) {
        String classId = trimToNull(requestedClassId);
        if (classId == null) {
            classId = trimToNull(session.getClassId());
        }
        String currentLevel = canonicalSupportLevel == null || canonicalSupportLevel.isBlank()
                ? PedagogicalDirectiveService.DEFAULT_SUPPORT_LEVEL
                : canonicalSupportLevel.trim().toUpperCase(Locale.ROOT);
        boolean changed = !Objects.equals(currentLevel, session.getSupportLevel());
        if (classId != null && !Objects.equals(classId, session.getClassId())) {
            session.setClassId(classId);
            changed = true;
        }
        if (changed) {
            session.setSupportLevel(currentLevel);
            session.setUpdatedAt(LocalDateTime.now());
            sessionRepository.save(session);
        }
    }

    private String buildOpening(TutorSession session) {
        CourseCurriculumOverview overview = CourseCurriculumOverview.empty(session.getCourseId());
        try {
            overview = curriculumOverviewService.forCourse(session.getCourseId());
        } catch (Exception ignored) {
            overview = CourseCurriculumOverview.empty(session.getCourseId());
        }
        // One shared template for every course; suggested topics are shown
        // once as clickable starters, not repeated inside this message.
        return curriculumOverviewService.welcomeMarkdown(overview);
    }

    private Map<String, Object> response(
            TutorSession session, String conversationId, AiMessage openingMessage, boolean resumed) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("session", session);
        result.put("resumed", resumed);
        result.put("conversationId", conversationId != null && !conversationId.isBlank()
                ? conversationId
                : lastConversationId(session));
        result.put("openingMessage", openingPayload(openingMessage, session));
        result.put("turnLimit", 10);
        return result;
    }

    private TutorSession requireSession(String id) {
        return sessionRepository.findById(requireText(id, "sessionId"))
                .orElseThrow(() -> new IllegalArgumentException("Tutor session not found"));
    }

    /** Read-only lookup for the teacher view: also resolves a listed "conv:" conversation. */
    private TutorSession requireListedChat(String id) {
        String safeId = requireText(id, "sessionId");
        if (safeId.startsWith(CONVERSATION_PREFIX) && conversationRepository != null) {
            return conversationRepository.findById(safeId.substring(CONVERSATION_PREFIX.length()))
                    .map(conversation -> conversationSession(conversation, conversation.getClassId()))
                    .orElseThrow(() -> new IllegalArgumentException("Tutor session not found"));
        }
        return requireSession(safeId);
    }

    private List<String> firstNonEmpty(List<String> first, List<String> second, int size) {
        List<String> selected = first != null && !first.isEmpty() ? first : second;
        return limit(selected, size);
    }

    private List<String> limit(List<String> values, int size) {
        if (values == null) return List.of();
        return values.stream().filter(Objects::nonNull).filter(value -> !value.isBlank()).limit(size).toList();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void attachStudentIdentity(TutorSessionSummary summary, Map<String, CourseEnrollment> roster) {
        if (summary == null || summary.getStudentId() == null || summary.getStudentId().isBlank()) {
            return;
        }
        CourseEnrollment identity = classRosterService.resolveStudent(
                summary.getStudentId(), summary.getCourseId(), summary.getClassId(), roster);
        classRosterService.copyIdentity(identity, summary);
    }

    private void attachStudentIdentity(TutorSession session, Map<String, CourseEnrollment> roster) {
        if (session == null || session.getStudentId() == null || session.getStudentId().isBlank()) {
            return;
        }
        CourseEnrollment identity = classRosterService.resolveStudent(
                session.getStudentId(), session.getCourseId(), session.getClassId(), roster);
        classRosterService.copyIdentity(identity, session);
    }

    private List<AiMessage> transcriptForConversations(List<String> conversationIds) {
        if (conversationIds == null || conversationIds.isEmpty()) {
            return List.of();
        }
        return conversationIds.stream()
                .filter(Objects::nonNull)
                .flatMap(id -> messageRepository.findByConversationIdOrderByCreatedAtAsc(id).stream())
                .sorted(Comparator.comparing(AiMessage::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
