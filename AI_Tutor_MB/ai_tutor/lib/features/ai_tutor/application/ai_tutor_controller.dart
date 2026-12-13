import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/exceptions.dart';
import '../../../core/network/network_providers.dart';
import '../../../core/utils/ai_chat_content.dart';
import '../../../core/utils/chat_turn_limit.dart';
import '../../../core/utils/reviewed_message_ids.dart';
import '../data/chat_improve_suggestions.dart';
import '../../../shared/models/ai_conversation.dart';
import '../../../shared/models/course.dart';
import '../../../shared/models/improve_suggestion.dart';
import '../../auth/application/auth_controller.dart';
import '../../courses/application/courses_controller.dart';
import '../../escalation/data/escalation_repository.dart';
import '../../memory/data/improve_plan_repository.dart';
import '../../student/student_route_handoff.dart';
import '../data/ai_tutor_repository.dart';
import '../data/daily_question_quota.dart';
import '../data/student_own_llm.dart';
import '../data/tutor_session.dart';
import '../data/understanding_check.dart';
import '../data/understanding_check_store.dart';
import 'daily_question_quota_controller.dart';
import 'tutor_session_controller.dart';

export 'tutor_session_controller.dart';

String? _correctnessLevelForReview({
  required int rating,
  required bool accurate,
}) {
  if (rating >= 5 || accurate) return 'HIGH';
  if (rating <= 1) return 'INCORRECT';
  if (rating <= 3) return 'PARTIAL';
  return 'MEDIUM';
}

Course? _activeCourseForChat(Ref ref) {
  final selected = ref.read(selectedCourseProvider);
  final courses = ref.read(coursesControllerProvider).valueOrNull;
  return selected ?? courses?.firstOrNull;
}

Future<TutorSessionOpenResult?> _openTutorSessionBestEffort({
  required AiTutorRepository repo,
  required String studentId,
  Course? course,
  String? courseId,
  String? classId,
}) async {
  for (final attempt in tutorSessionOpenAttempts(
    course: course,
    courseId: courseId,
    classId: classId,
  )) {
    try {
      final opened = await repo.openTutorSession(
        studentId: studentId,
        courseId: attempt.$1,
        classId: attempt.$2,
      );
      if (opened.openingMessage != null ||
          opened.conversationId.isNotEmpty ||
          opened.session != null) {
        return opened;
      }
    } catch (_) {}
  }
  return null;
}

Future<List<String>> _openingLessonStartersForCourse({
  required AiTutorRepository repo,
  Course? course,
  String? courseCode,
}) async {
  final keys = <String>{
    if ((course?.id ?? '').trim().isNotEmpty) course!.id.trim(),
    if ((course?.code ?? '').trim().isNotEmpty) course!.code.trim(),
    if ((courseCode ?? '').trim().isNotEmpty) courseCode!.trim(),
  };
  for (final key in keys) {
    final titles = await repo.fetchSuggestedChapterTitles(key);
    final picked = pickOpeningLessonStarters(titles);
    if (picked.isNotEmpty) return picked;
  }
  return const [];
}

Future<({AiMessage opening, TutorSessionOpenResult? session})>
_resolveFirstVisitOpeningBundle({
  required AiTutorRepository repo,
  required String userId,
  Course? course,
  String? courseCode,
  String? classId,
}) async {
  final opened = await _openTutorSessionBestEffort(
    repo: repo,
    studentId: userId,
    course: course,
    courseId: courseCode,
    classId: classId,
  );
  if (opened?.openingMessage != null) {
    return (opening: opened!.openingMessage!, session: opened);
  }
  if (opened != null && opened.conversationId.isNotEmpty) {
    try {
      final persisted = await repo.fetchMessages(
        conversationId: opened.conversationId,
        userId: userId,
      );
      for (final message in persisted) {
        if (!message.isUser && isWelcomeTutorTurn(message)) {
          return (opening: message, session: opened);
        }
      }
      for (final message in persisted) {
        if (!message.isUser) {
          return (opening: message, session: opened);
        }
      }
    } catch (_) {}
  }

  final starters = await _openingLessonStartersForCourse(
    repo: repo,
    course: course,
    courseCode: courseCode,
  );
  final opening = buildCourseWelcomeOpening(
    courseLabel: (courseCode ?? '').trim().isNotEmpty
        ? courseCode!.trim()
        : (course?.code ?? course?.id ?? 'môn học'),
    courseName: course?.name,
    lessonStarters: starters,
  );
  return (opening: opening, session: opened);
}

/// Các suggestion đã bấm "Học ngay" trong một cuộc trò chuyện.
final consumedSuggestionKeysProvider = StateProvider.autoDispose
    .family<Set<String>, String>((ref, conversationId) => {});

/// Các tin nhắn AI đã được học sinh review trong phiên hiện tại.
final reviewedMessageIdsProvider = StateProvider.autoDispose
    .family<Set<String>, String>((ref, conversationId) => {});

/// `true` khi backend trả `DAILY_QUESTION_LIMIT_REACHED` (BE mới).
final studentDailyQuestionBlockedProvider = StateProvider<bool>((ref) => false);

/// Thời điểm hạn mức ngày làm mới, nếu backend trả `resetAt`.
final studentDailyQuestionResetAtProvider = StateProvider<DateTime?>(
  (ref) => null,
);

class ChatTurnLimitNotice {
  const ChatTurnLimitNotice({
    required this.previousSessionId,
    required this.currentSessionId,
    this.message =
        'Cuộc trò chuyện đã đủ 10 câu hỏi. AI Tutor đã tạo cuộc trò chuyện mới để giữ ngữ cảnh tập trung.',
  });

  final String previousSessionId;
  final String currentSessionId;
  final String message;
}

/// Banner rollover khi backend tạo conversation mới vì đủ 10 câu.
final chatTurnLimitNoticeProvider = StateProvider<ChatTurnLimitNotice?>(
  (ref) => null,
);

bool isUnusedCourseConversation(
  AiConversation conversation, {
  String? courseId,
  String? courseCode,
}) {
  if (conversation.maxTurnsReached || conversation.userQuestionCount > 0) {
    return false;
  }
  final expected = {
    if ((courseId ?? '').trim().isNotEmpty) courseId!.trim().toUpperCase(),
    if ((courseCode ?? '').trim().isNotEmpty) courseCode!.trim().toUpperCase(),
  };
  final actual = (conversation.courseId ?? '').trim().toUpperCase();
  return expected.isEmpty || actual.isEmpty || expected.contains(actual);
}

class ConversationsController
    extends AutoDisposeAsyncNotifier<List<AiConversation>> {
  @override
  Future<List<AiConversation>> build() async {
    final userId = ref.watch(currentUserIdProvider);
    final course = ref.watch(selectedCourseProvider);
    final courses = ref.watch(coursesControllerProvider).valueOrNull;
    final activeCourse = course ?? courses?.firstOrNull;
    return ref
        .read(aiTutorRepositoryProvider)
        .fetchConversations(userId, courseId: activeCourse?.id);
  }

  Future<AiConversation> createNew({
    String? courseId,
    String? classId,
    bool reuseUnused = true,
    bool clearTutorContext = true,
  }) async {
    final userId = ref.read(currentUserIdProvider);
    final active = _activeCourseForChat(ref);
    final resolvedCourseId = (courseId ?? active?.id ?? '').trim();
    final repo = ref.read(aiTutorRepositoryProvider);

    if (clearTutorContext) {
      ref.read(tutorSessionControllerProvider.notifier).clear();
      ref.read(tutorOpeningHandoffProvider.notifier).state = null;
      ref.read(chatMessagesHandoffProvider.notifier).state = null;
      ref.read(chatTurnLimitNoticeProvider.notifier).state = null;
    }

    if (reuseUnused && resolvedCourseId.isNotEmpty) {
      final loaded = state.valueOrNull;
      final conversations =
          loaded ??
          await repo.fetchConversations(userId, courseId: resolvedCourseId);
      for (final conversation in conversations) {
        if (isUnusedCourseConversation(
          conversation,
          courseId: resolvedCourseId,
          courseCode: active?.code,
        )) {
          ref.invalidate(chatControllerProvider(conversation.id));
          return conversation;
        }
      }
    }

    final conversation = await ref
        .read(aiTutorRepositoryProvider)
        .createConversation(
          userId,
          courseId: resolvedCourseId.isEmpty ? null : resolvedCourseId,
          classId: classId ?? active?.classId,
        );
    ref.invalidate(chatControllerProvider(conversation.id));
    ref.invalidateSelf();
    return conversation;
  }

  Future<AiConversation> openTutorSessionOrCreate({
    String? courseId,
    String? classId,
  }) async {
    final userId = ref.read(currentUserIdProvider);
    final active = _activeCourseForChat(ref);
    final resolvedCourseId = (courseId ?? active?.code ?? '').trim();
    final resolvedClassId = resolveTutorClassId(
      classId: classId ?? active?.classId,
      className: active?.className,
    );
    if (resolvedCourseId.isEmpty) {
      return createNew(
        courseId: courseId,
        classId: resolvedClassId.isEmpty ? classId : resolvedClassId,
        reuseUnused: false,
        clearTutorContext: false,
      );
    }

    final repo = ref.read(aiTutorRepositoryProvider);
    final bundle = await _resolveFirstVisitOpeningBundle(
      repo: repo,
      userId: userId,
      course: active,
      courseCode: resolvedCourseId,
      classId: resolvedClassId,
    );
    final opened = bundle.session;
    ref.read(tutorSessionControllerProvider.notifier).applyOpened(opened);
    if (opened == null || opened.conversationId.isEmpty) {
      final created = await createNew(
        courseId: active?.id ?? resolvedCourseId,
        classId: resolvedClassId,
        reuseUnused: false,
        clearTutorContext: false,
      );
      ref
          .read(tutorOpeningHandoffProvider.notifier)
          .state = TutorSessionOpenResult(
        conversationId: created.id,
        openingMessage: bundle.opening,
        session: opened?.session,
      );
      return created;
    }
    ref
        .read(tutorOpeningHandoffProvider.notifier)
        .state = TutorSessionOpenResult(
      conversationId: opened.conversationId,
      openingMessage: bundle.opening,
      resumed: opened.resumed,
      session: opened.session,
    );
    ref.invalidateSelf();
    return AiConversation(
      id: opened.conversationId,
      title: 'Buổi học cùng AI Tutor',
      courseId: resolvedCourseId,
      classId: resolvedClassId,
    );
  }

  Future<void> deleteConversation(String id) async {
    final userId = ref.read(currentUserIdProvider);
    await ref.read(aiTutorRepositoryProvider).deleteConversation(id, userId);
    ref.invalidateSelf();
  }

  Future<void> renameConversation(String id, String title) async {
    final userId = ref.read(currentUserIdProvider);
    await ref
        .read(aiTutorRepositoryProvider)
        .renameConversation(id, title, userId);
    ref.invalidateSelf();
  }
}

final conversationsControllerProvider =
    AutoDisposeAsyncNotifierProvider<
      ConversationsController,
      List<AiConversation>
    >(ConversationsController.new);

/// Chỉ phát cập nhật khi trạng thái giới hạn lượt của conversation thay đổi.
final conversationServerMaxTurnsReachedProvider = Provider.autoDispose
    .family<bool, String>((ref, conversationId) {
      final conversations = ref.watch(conversationsControllerProvider);
      final session = conversations.valueOrNull
          ?.where((item) => item.id == conversationId)
          .firstOrNull;
      return sessionMaxTurnsReached(session);
    });

/// Chỉ cập nhật composer khi số lượt local thực sự chạm giới hạn.
final conversationLocalMaxTurnsReachedProvider = Provider.autoDispose
    .family<bool, String>((ref, conversationId) {
      final messages = ref.watch(chatControllerProvider(conversationId));
      return sessionMaxTurnsReached(
        null,
        messages: messages.valueOrNull ?? const [],
      );
    });

typedef StudentCourseHistoryKey = ({String courseId, String courseCode});

/// Thu gọn danh sách conversation thành đúng boolean màn mở đầu cần dùng.
final studentCourseHasHistoryProvider = Provider.autoDispose
    .family<bool, StudentCourseHistoryKey>((ref, key) {
      final conversations = ref.watch(conversationsControllerProvider);
      return hasStudentChattedCourse(
        conversations.valueOrNull ?? const [],
        courseId: key.courseId,
        courseCode: key.courseCode,
      );
    });

/// `true` khi đang chờ phản hồi AI cho conversation tương ứng.
final chatPendingProvider = StateProvider.autoDispose.family<bool, String>(
  (ref, _) => false,
);

/// Tin nhắn AI mới duy nhất đang được phép chạy hiệu ứng hiện dần.
final chatRevealMessageIdProvider = StateProvider.autoDispose
    .family<String?, String>((ref, _) => null);

/// Returns [current] with each assistant message's teaching strategy taken
/// from the saved message of the same id; [current] itself when none changed.
List<AiMessage> adoptTeachingStrategies({
  required List<AiMessage> current,
  required List<AiMessage> fetched,
}) {
  final strategies = {
    for (final m in fetched)
      if (!m.isUser && m.teachingStrategy != null) m.id: m.teachingStrategy!,
  };
  if (strategies.isEmpty) return current;
  var changed = false;
  final next = [
    for (final m in current)
      if (!m.isUser && m.teachingStrategy == null && strategies[m.id] != null)
        () {
          changed = true;
          return m.copyWith(teachingStrategy: strategies[m.id]);
        }()
      else
        m,
  ];
  return changed ? next : current;
}

/// True when [messages] ends with an assistant reply that follows the last
/// user message, i.e. the server already saved the newest answer.
bool historyEndsWithAssistantReply(List<AiMessage> messages) {
  final lastUser = messages.lastIndexWhere((m) => m.isUser);
  final lastAssistant = messages.lastIndexWhere((m) => !m.isUser);
  return lastUser >= 0 && lastAssistant > lastUser;
}

List<AiMessage> preserveUnderstandingCheckState({
  required List<AiMessage> previous,
  required List<AiMessage> fetched,
}) {
  final previousById = {
    for (final message in previous)
      if (!message.isUser) message.id: message,
  };

  return fetched.map((message) {
    if (message.isUser) return message;
    final prior = previousById[message.id];
    if (prior == null) return message;
    final priorSelected = normalizeUnderstandingSelectedKey(
      prior.understandingSelectedKey,
    );
    if (prior.understandingCheckAttempts.isEmpty &&
        priorSelected.isEmpty &&
        prior.understandingCheck == null) {
      return message;
    }

    final attemptsByIndex = {
      for (final attempt in prior.understandingCheckAttempts)
        attempt.quizIndex: attempt,
    };
    for (final fetchedAttempt in message.understandingCheckAttempts) {
      final priorAttempt = attemptsByIndex[fetchedAttempt.quizIndex];
      if (priorAttempt == null) {
        attemptsByIndex[fetchedAttempt.quizIndex] = fetchedAttempt;
        continue;
      }
      final mergedCheck = <String, dynamic>{
        ...?priorAttempt.check,
        ...?fetchedAttempt.check,
      };
      for (final field in const ['correctKey', 'explanation']) {
        final fetchedValue = mergedCheck[field]?.toString().trim() ?? '';
        final priorValue = priorAttempt.check?[field]?.toString().trim() ?? '';
        if (fetchedValue.isEmpty && priorValue.isNotEmpty) {
          mergedCheck[field] = priorAttempt.check![field];
        }
      }
      attemptsByIndex[fetchedAttempt.quizIndex] =
          UnderstandingCheckAttemptRecord(
            quizIndex: fetchedAttempt.quizIndex,
            attemptId: (fetchedAttempt.attemptId ?? '').trim().isNotEmpty
                ? fetchedAttempt.attemptId
                : priorAttempt.attemptId,
            check: mergedCheck.isEmpty ? null : mergedCheck,
            selectedKey:
                normalizeUnderstandingSelectedKey(
                  fetchedAttempt.selectedKey,
                ).isNotEmpty
                ? fetchedAttempt.selectedKey
                : priorAttempt.selectedKey,
            correct: fetchedAttempt.correct ?? priorAttempt.correct,
            answeredAt: fetchedAttempt.answeredAt ?? priorAttempt.answeredAt,
          );
    }
    final mergedAttempts = attemptsByIndex.values.toList()
      ..sort((a, b) => a.quizIndex.compareTo(b.quizIndex));
    final fetchedSelected = normalizeUnderstandingSelectedKey(
      message.understandingSelectedKey,
    );

    return message.copyWith(
      understandingCheck: <String, dynamic>{
        ...?prior.understandingCheck,
        ...?message.understandingCheck,
      },
      understandingSelectedKey: fetchedSelected.isNotEmpty
          ? fetchedSelected
          : priorSelected,
      understandingCheckAttempts: mergedAttempts,
    );
  }).toList();
}

class ChatController
    extends AutoDisposeFamilyAsyncNotifier<List<AiMessage>, String> {
  CancelToken? _activeCancelToken;
  var _messageWriteGeneration = 0;

  @override
  Future<List<AiMessage>> build(String conversationId) async {
    ref.onDispose(() => _activeCancelToken?.cancel());
    final seeded = takeChatMessagesHandoff(
      ref.read(chatMessagesHandoffProvider),
      conversationId,
    );
    if (seeded != null) {
      ref.read(chatMessagesHandoffProvider.notifier).state = null;
      return seeded;
    }

    final loadGeneration = _messageWriteGeneration;
    final userId = ref.read(currentUserIdProvider);
    final repo = ref.read(aiTutorRepositoryProvider);
    final messages = await repo.fetchMessages(
      conversationId: conversationId,
      userId: userId,
    );
    late final List<AiMessage> resolved;
    try {
      final pinned = await repo.fetchPinnedMessages(
        conversationId: conversationId,
        userId: userId,
      );
      resolved = await _hydrateUnderstandingKeys(
        await _ensureFirstVisitWelcome(
          _mergeOpeningHandoff(
            conversationId,
            _mergePinnedState(messages, pinned),
          ),
        ),
      );
    } catch (_) {
      resolved = await _hydrateUnderstandingKeys(
        await _ensureFirstVisitWelcome(
          _mergeOpeningHandoff(conversationId, messages),
        ),
      );
    }
    if (_messageWriteGeneration != loadGeneration) {
      return state.valueOrNull ?? resolved;
    }
    return resolved;
  }

  Future<List<AiMessage>> _hydrateUnderstandingKeys(
    List<AiMessage> messages,
  ) async {
    final storage = ref.read(secureStorageProvider);
    final next = <AiMessage>[];
    for (final message in messages) {
      if (message.isUser) {
        next.add(message);
        continue;
      }
      final extracted = resolveUnderstandingCheck(
        markdown: message.content,
        structured: message.understandingCheck,
        attempts: message.understandingCheckAttempts.map(
          (attempt) => {'quizIndex': attempt.quizIndex, 'check': attempt.check},
        ),
      );
      if (extracted.quizzes.isEmpty) {
        next.add(message);
        continue;
      }

      final attempts = [...message.understandingCheckAttempts];
      var firstKey = normalizeUnderstandingSelectedKey(
        message.understandingSelectedKey,
      );
      for (var index = 0; index < extracted.quizzes.length; index++) {
        final saved = attempts
            .where((attempt) => attempt.quizIndex == index)
            .firstOrNull;
        if (normalizeUnderstandingSelectedKey(saved?.selectedKey).isNotEmpty) {
          if (index == 0 && firstKey.isEmpty) {
            firstKey = normalizeUnderstandingSelectedKey(saved?.selectedKey);
          }
          continue;
        }
        final stored = await loadUnderstandingSelectedKey(
          storage,
          message.id,
          quizIndex: index,
        );
        if (stored.isEmpty) continue;
        attempts.add(
          UnderstandingCheckAttemptRecord(
            quizIndex: index,
            selectedKey: stored,
            check: understandingQuizToJson(extracted.quizzes[index]),
          ),
        );
        if (index == 0) firstKey = stored;
      }
      next.add(
        message.copyWith(
          understandingSelectedKey: firstKey.isEmpty ? null : firstKey,
          understandingCheckAttempts: attempts,
        ),
      );
    }
    return next;
  }

  static List<AiMessage> _mergePinnedState(
    List<AiMessage> messages,
    List<AiMessage> pinned,
  ) {
    if (pinned.isEmpty) return messages;
    final pinnedById = {for (final m in pinned) m.id: m};
    return messages.map((m) {
      final pin = pinnedById[m.id];
      if (pin == null) return m;
      return m.copyWith(pinned: true, pinnedAt: pin.pinnedAt ?? m.pinnedAt);
    }).toList();
  }

  void cancelPendingRequest() {
    _activeCancelToken?.cancel('User cancelled');
  }

  Future<String> sendMessage({
    required String conversationId,
    required String message,
    required String courseId,
    String? classId,
    String? displayMessage,
    String? interactionType,
    String? originAssistantMessageId,
    String? understandingAttemptId,
    String? originalQuestion,
    String? codeSnippet,
    String? improvePlanId,
    String? planItemId,
    String? clickedSuggestion,
    String? studySuggestionKey,
    String? chapterKey,
    String? chapterTitle,
    String requestedMode = 'RAG',
    List<String> sourceMaterialIds = const [],
    List<String> sourceChunkIds = const [],
  }) async {
    _activeCancelToken?.cancel();
    ref.read(chatRevealMessageIdProvider(conversationId).notifier).state = null;
    final cancelToken = CancelToken();
    _activeCancelToken = cancelToken;

    final pending = ref.read(pendingTutorRequestContextProvider);
    final callerHasContext =
        (interactionType ?? '').trim().isNotEmpty ||
        (improvePlanId ?? '').trim().isNotEmpty ||
        sourceMaterialIds.isNotEmpty ||
        (chapterKey ?? '').trim().isNotEmpty;
    final pendingPrompt = pending?.prompt?.trim() ?? '';
    final usePending =
        pending != null &&
        !callerHasContext &&
        pendingPrompt.isNotEmpty &&
        message.trim() == pendingPrompt;
    final activePending = usePending ? pending : null;
    final resolvedImprovePlanId =
        (improvePlanId ?? activePending?.improvePlanId)?.trim() ?? '';
    final resolvedPlanItemId =
        (planItemId ?? activePending?.planItemId)?.trim() ?? '';
    final resolvedInteractionType =
        (interactionType ?? activePending?.interactionType)?.trim() ?? '';
    final resolvedClicked =
        (clickedSuggestion ?? activePending?.clickedSuggestion)?.trim() ?? '';
    final resolvedStudySuggestionKey = studySuggestionKey?.trim() ?? '';
    final resolvedChapterKey =
        (chapterKey ?? activePending?.chapterKey)?.trim() ?? '';
    final resolvedChapterTitle =
        (chapterTitle ?? activePending?.chapterTitle)?.trim() ?? '';
    final resolvedSourceMaterialIds = sourceMaterialIds.isNotEmpty
        ? sourceMaterialIds
        : activePending?.sourceMaterialIds ?? const <String>[];
    final resolvedSourceChunkIds = sourceChunkIds.isNotEmpty
        ? sourceChunkIds
        : activePending?.sourceChunkIds ?? const <String>[];
    final resolvedDisplay =
        (displayMessage ?? activePending?.displayQuestion)?.trim() ?? '';
    if (usePending || (pending != null && callerHasContext)) {
      ref.read(pendingTutorRequestContextProvider.notifier).state = null;
    }

    final userId = ref.read(currentUserIdProvider);
    final session = ref.read(authControllerProvider).valueOrNull;
    final repo = ref.read(aiTutorRepositoryProvider);

    final visibleQuestion = resolvedDisplay.isNotEmpty
        ? resolvedDisplay
        : message;
    final snippet = codeSnippet?.trim() ?? '';
    final tutorSession = ref.read(tutorSessionControllerProvider).session;
    final optimistic = AiMessage(
      id: 'local-${DateTime.now().millisecondsSinceEpoch}',
      content: visibleQuestion,
      isUser: true,
      createdAt: DateTime.now(),
      codeSnippet: snippet.isEmpty ? null : snippet,
    );

    _messageWriteGeneration++;
    final previous = state.valueOrNull ?? [];
    state = AsyncData([...previous, optimistic]);
    ref.read(chatPendingProvider(conversationId).notifier).state = true;

    try {
      final quota = ref.read(dailyQuestionQuotaProvider(courseId));
      final ownLlm = ref.read(studentOwnLlmProvider.notifier).forUser(userId);
      final useOwnLlm = quota.exhausted;
      late final AiAnswer answer;
      if (useOwnLlm) {
        if (ownLlm == null) {
          state = AsyncData([
            ...previous,
            optimistic,
            AiMessage(
              id: 'own-llm-${DateTime.now().millisecondsSinceEpoch}',
              content:
                  'Hết 10 câu của hệ thống cho môn này. Gắn API LLM của bạn để học tiếp bằng tài liệu nhà trường.',
              isUser: false,
              createdAt: DateTime.now(),
              conversationId: conversationId,
            ),
          ]);
          return conversationId;
        }
        answer = await repo.answerFromSchoolMaterials(
          courseId: courseId,
          classId: classId,
          question: message,
          provider: ownLlm.provider,
          model: ownLlm.model,
          studentLlmKey: ownLlm.apiKey,
          cancelToken: cancelToken,
        );
      } else {
        answer = await repo.ask(
          userId: userId,
          courseId: courseId,
          classId: classId,
          conversationId: conversationId,
          message: message,
          studentName: session?.fullName,
          studentEmail: session?.email,
          authToken: session?.token,
          interactionType: resolvedInteractionType.isEmpty
              ? null
              : resolvedInteractionType,
          originAssistantMessageId: originAssistantMessageId,
          understandingAttemptId: understandingAttemptId,
          originalQuestion: originalQuestion,
          codeSnippet: snippet.isEmpty ? null : snippet,
          tutorSessionId: tutorSession?.id,
          sessionPhase: tutorSession?.phase,
          improvePlanId: resolvedImprovePlanId.isEmpty
              ? null
              : resolvedImprovePlanId,
          planItemId: resolvedPlanItemId.isEmpty ? null : resolvedPlanItemId,
          clickedSuggestion: resolvedClicked.isEmpty ? null : resolvedClicked,
          chapterKey: resolvedChapterKey.isEmpty ? null : resolvedChapterKey,
          chapterTitle: resolvedChapterTitle.isEmpty
              ? null
              : resolvedChapterTitle,
          requestedMode: requestedMode == 'CODE' ? 'CODE' : 'RAG',
          sourceMaterialIds: resolvedSourceMaterialIds,
          sourceChunkIds: resolvedSourceChunkIds,
          cancelToken: cancelToken,
        );
      }

      if (cancelToken.isCancelled) return conversationId;

      if (!useOwnLlm) {
        ref.read(tutorSessionControllerProvider.notifier).applyAnswer(answer);
        if (answer.dailyQuota?.exhausted == true) {
          unawaited(
            ref
                .read(tutorSessionControllerProvider.notifier)
                .closeIfDailyComplete(0),
          );
        }
      }

      var suggestions = answer.nextImproveSuggestions;
      final hasLessonPath = answerHasLessonPathSuggestions(answer.answer);
      if (!useOwnLlm &&
          suggestions.isEmpty &&
          !hasLessonPath &&
          !answer.escalated) {
        try {
          suggestions = await ref
              .read(improvePlanRepositoryProvider)
              .fetchActionableSuggestions(
                studentId: userId,
                courseId: courseId,
                classId: classId,
                question: message,
              );
        } catch (_) {
          // Không chặn chat nếu gợi ý phụ tải thất bại.
        }
      }

      final effectiveConversationId =
          (answer.conversationId != null && answer.conversationId!.isNotEmpty)
          ? answer.conversationId!
          : conversationId;
      final switchedConversation = effectiveConversationId != conversationId;

      final assistantId = answer.assistantMessageId?.trim() ?? '';
      final aiMessage = AiMessage(
        id: assistantId.isNotEmpty
            ? assistantId
            : 'ai-${DateTime.now().millisecondsSinceEpoch}',
        content: sanitizeAiChatContent(answer.answer),
        isUser: false,
        mode: answer.mode,
        confidence: answer.confidence,
        groundingType: answer.groundingType,
        answerStatus: answer.answerStatus,
        sources: answer.sources,
        sourceEvidence: answer.sourceEvidence,
        visualEvidence: answer.visualEvidence,
        escalated: answer.escalated,
        questionEscalationId: answer.questionEscalationId,
        improveSuggestions: suggestions,
        hasNextImproveSuggestionsPayload:
            answer.hasNextImproveSuggestionsPayload || suggestions.isNotEmpty,
        createdAt: DateTime.now(),
        conversationId: effectiveConversationId,
        understandingCheck: answer.understandingCheck,
        understandingCheckAttempts: answer.understandingCheckAttempts,
        teachingStrategy: answer.teachingStrategy,
      );
      if (!answer.escalated &&
          answer.questionEscalationId == null &&
          resolvedClicked.isNotEmpty &&
          hasMeaningfulAiChatContent(answer.answer)) {
        final normalizedTextKey = ImproveSuggestionItem.fromLabel(
          resolvedClicked,
        ).key;
        final learnedKeys = <String>{
          if (resolvedStudySuggestionKey.isNotEmpty) resolvedStudySuggestionKey,
          if (normalizedTextKey.isNotEmpty) normalizedTextKey,
        };
        if (learnedKeys.isNotEmpty) {
          ref
              .read(
                consumedSuggestionKeysProvider(
                  effectiveConversationId,
                ).notifier,
              )
              .update((keys) => {...keys, ...learnedKeys});
        }
      }
      ref
          .read(chatRevealMessageIdProvider(effectiveConversationId).notifier)
          .state = aiMessage
          .id;
      if (switchedConversation) {
        final seeded = [...previous, optimistic, aiMessage];
        state = AsyncData(seeded);
        ref
            .read(chatMessagesHandoffProvider.notifier)
            .state = ChatMessagesHandoff(
          conversationId: effectiveConversationId,
          messages: seeded,
        );
        ref
            .read(chatTurnLimitNoticeProvider.notifier)
            .state = ChatTurnLimitNotice(
          previousSessionId: conversationId,
          currentSessionId: effectiveConversationId,
        );
        ref.invalidate(conversationsControllerProvider);
        _syncDailyQuota(courseId: courseId, fromAnswer: answer.dailyQuota);
        return effectiveConversationId;
      }

      // Hiển thị ngay câu trả lời từ /api/ai/query (backend Swagger trả về đúng).
      state = AsyncData([...previous, optimistic, aiMessage]);

      if (useOwnLlm) {
        return effectiveConversationId;
      }

      // Đồng bộ id tin nhắn từ server nhưng giữ nội dung từ response query.
      try {
        final messages = await repo.fetchMessages(
          conversationId: effectiveConversationId,
          userId: userId,
        );
        var mergedMessages = messages;
        try {
          final pinned = await repo.fetchPinnedMessages(
            conversationId: effectiveConversationId,
            userId: userId,
          );
          mergedMessages = _mergePinnedState(messages, pinned);
        } catch (_) {}
        // Only adopt server history once it holds this exchange: its last
        // message is the reply to the last user message. When the reply is
        // not saved yet, the last assistant message is an older one (often
        // the course welcome), and merging would move the new answer above
        // the question so the question looks sent twice.
        if (mergedMessages.length >= previous.length + 2 &&
            historyEndsWithAssistantReply(mergedMessages)) {
          final latestAi = (state.valueOrNull ?? const <AiMessage>[]).lastWhere(
            (m) => !m.isUser,
            orElse: () => aiMessage,
          );
          final optimisticState = [...previous, optimistic, latestAi];
          state = AsyncData(
            _mergeQueryAnswerIntoHistory(
              messages: _preserveImproveSuggestions(
                previous: optimisticState,
                fetched: preserveUnderstandingCheckState(
                  previous: optimisticState,
                  fetched: _preserveUserCodeSnippets(
                    previous: [...previous, optimistic],
                    fetched: mergedMessages,
                  ),
                ),
              ),
              answer: answer,
              fallbackAi: latestAi,
              suggestions: suggestions,
            ),
          );
        } else {
          _adoptServerTeachingStrategies(mergedMessages);
        }
        // n8n's reply does not carry the teaching strategy; only the saved
        // message does (web shows it from history). If the server had not
        // saved it yet, read the history once more.
        if (_missingTeachingStrategy(aiMessage.id)) {
          unawaited(
            _refetchTeachingStrategy(
              conversationId: effectiveConversationId,
              userId: userId,
              messageId: aiMessage.id,
            ),
          );
        }
      } catch (_) {
        // Giữ bubble AI từ response query nếu fetch history thất bại.
      }

      ref.invalidate(conversationsControllerProvider);
      ref.invalidate(pinnedMessagesControllerProvider(conversationId));
      ref.invalidate(allPinnedMessagesProvider);
      _syncDailyQuota(courseId: courseId, fromAnswer: answer.dailyQuota);
      final nextQuota = ref.read(dailyQuestionQuotaProvider(courseId));
      if (nextQuota.exhausted) {
        unawaited(
          ref
              .read(tutorSessionControllerProvider.notifier)
              .closeIfDailyComplete(0),
        );
      }
      return effectiveConversationId;
    } on ApiBusinessException catch (e) {
      if (e.isDailyQuestionLimitReached) {
        _markDailyQuotaExhausted(courseId, resetAt: e.resetAt);
        unawaited(
          ref
              .read(tutorSessionControllerProvider.notifier)
              .closeIfDailyComplete(0),
        );
      }
      state = AsyncData([
        ...previous,
        optimistic,
        AiMessage(
          id: 'err-${DateTime.now().millisecondsSinceEpoch}',
          content: describeError(e),
          isUser: false,
          createdAt: DateTime.now(),
        ),
      ]);
    } on DioException catch (e) {
      if (CancelToken.isCancel(e)) return conversationId;
      final business = apiBusinessExceptionFromDio(e);
      if (business?.isDailyQuestionLimitReached == true) {
        _markDailyQuotaExhausted(courseId, resetAt: business!.resetAt);
        unawaited(
          ref
              .read(tutorSessionControllerProvider.notifier)
              .closeIfDailyComplete(0),
        );
      }
      state = AsyncData([
        ...previous,
        optimistic,
        AiMessage(
          id: 'err-${DateTime.now().millisecondsSinceEpoch}',
          content: describeError(e),
          isUser: false,
          createdAt: DateTime.now(),
        ),
      ]);
    } catch (e) {
      state = AsyncData([
        ...previous,
        optimistic,
        AiMessage(
          id: 'err-${DateTime.now().millisecondsSinceEpoch}',
          content: 'Không nhận được phản hồi từ AI.',
          isUser: false,
          createdAt: DateTime.now(),
        ),
      ]);
    } finally {
      if (_activeCancelToken == cancelToken) {
        _activeCancelToken = null;
      }
      ref.read(chatPendingProvider(conversationId).notifier).state = false;
    }
    return conversationId;
  }

  void _syncDailyQuota({
    required String courseId,
    DailyQuestionQuota? fromAnswer,
  }) {
    final quota = ref.read(dailyQuestionQuotaProvider(courseId).notifier);
    if (fromAnswer != null) {
      quota.apply(fromAnswer);
    } else {
      unawaited(quota.refresh());
    }
    final next = ref.read(dailyQuestionQuotaProvider(courseId));
    ref.read(studentDailyQuestionBlockedProvider.notifier).state =
        next.exhausted;
    if (next.resetAt != null) {
      ref.read(studentDailyQuestionResetAtProvider.notifier).state =
          next.resetAt;
    }
  }

  void _markDailyQuotaExhausted(String courseId, {DateTime? resetAt}) {
    ref.read(dailyQuestionQuotaProvider(courseId).notifier).markExhausted();
    ref.read(studentDailyQuestionBlockedProvider.notifier).state = true;
    ref.read(studentDailyQuestionResetAtProvider.notifier).state = resetAt;
  }

  Future<String?> submitReview({
    required String conversationId,
    required AiMessage aiMessage,
    required String userQuestion,
    required String courseId,
    String? classId,
    required String reviewType,
    required int rating,
    required bool accurate,
    required bool helpful,
    String? feedback,
    String? suggestedCorrection,
  }) async {
    final userId = ref.read(currentUserIdProvider);
    final session = ref.read(authControllerProvider).valueOrNull;
    final data = await ref
        .read(aiTutorRepositoryProvider)
        .reviewAnswer(
          studentId: userId,
          courseId: courseId,
          classId: classId,
          conversationId: conversationId,
          mode: aiMessage.mode ?? 'RAG_TUTOR',
          reviewType: reviewType,
          question: userQuestion,
          answer: sanitizeAiChatContent(aiMessage.content),
          aiConfidence: aiMessage.confidence,
          rating: rating,
          accurate: accurate,
          helpful: helpful,
          feedback: feedback,
          suggestedCorrection: suggestedCorrection,
          questionEscalationId: aiMessage.questionEscalationId,
          reviewedBy: userId,
          reviewerRole: 'STUDENT',
          authToken: session?.token,
          correctnessLevel: _correctnessLevelForReview(
            rating: rating,
            accurate: accurate,
          ),
        );
    ref
        .read(reviewedMessageIdsProvider(conversationId).notifier)
        .update((ids) => {...ids, aiMessage.id});
    await persistReviewedMessageIds(
      ref.read(secureStorageProvider),
      conversationId: conversationId,
      ids: ref.read(reviewedMessageIdsProvider(conversationId)),
    );
    final status = data['status'];
    return status is String && status.isNotEmpty ? status : null;
  }

  Future<String> requestMentorReview({
    required String conversationId,
    required AiMessage aiMessage,
    required String userQuestion,
    required String courseId,
    String? classId,
  }) async {
    final session = ref.read(authControllerProvider).valueOrNull;
    if (session == null) {
      throw StateError('User not authenticated');
    }

    final escalationId = await ref
        .read(escalationRepositoryProvider)
        .createMentorReviewRequest(
          studentId: session.userId,
          studentName: session.fullName,
          studentEmail: session.email ?? '',
          courseId: courseId,
          classId: classId,
          conversationId: conversationId,
          question: userQuestion,
          aiResponse: sanitizeAiChatContent(aiMessage.content),
        );

    final current = state.valueOrNull;
    if (current != null) {
      state = AsyncData(
        current
            .map(
              (message) => message.id == aiMessage.id
                  ? message.copyWith(
                      escalated: true,
                      questionEscalationId: escalationId,
                    )
                  : message,
            )
            .toList(),
      );
    }
    return escalationId;
  }

  List<AiMessage> _mergeOpeningHandoff(
    String conversationId,
    List<AiMessage> messages,
  ) {
    final handoff = ref.read(tutorOpeningHandoffProvider);
    if (handoff == null || handoff.conversationId != conversationId) {
      return messages;
    }
    return seedOpeningMessage(messages, handoff.openingMessage);
  }

  /// Empty conversations stay empty in state. The chat screen renders the
  /// stored learning guide as an ephemeral welcome, matching the web client.
  /// Opening a Tutor Session must remain an explicit student action.
  Future<List<AiMessage>> _ensureFirstVisitWelcome(
    List<AiMessage> messages,
  ) async => messages;

  /// Câu hỏi user ngay trước câu trả lời AI (theo thứ tự trong history).
  static String? precedingUserQuestion(
    List<AiMessage> messages,
    int aiMessageIndex,
  ) {
    for (var i = aiMessageIndex - 1; i >= 0; i--) {
      if (messages[i].isUser) return messages[i].content;
    }
    return null;
  }

  bool _isPersistedMessageId(String messageId) {
    return !messageId.startsWith('local-') &&
        !messageId.startsWith('ai-') &&
        !messageId.startsWith('err-');
  }

  Future<UnderstandingCheckGrade?> lockUnderstandingAnswer({
    required String conversationId,
    required AiMessage message,
    required String selectedKey,
    required int quizIndex,
    required UnderstandingQuiz quiz,
  }) async {
    final key = normalizeUnderstandingSelectedKey(selectedKey);
    if (key.isEmpty || quizIndex < 0) return null;
    final messageId = message.id.trim();
    if (messageId.isEmpty || message.isUser) return null;

    final selected = quiz.optionFor(key);
    if (selected == null) return null;
    final localGrade = UnderstandingCheckGrade(
      quizIndex: quizIndex,
      selectedKey: key,
      correct: quiz.correctKey.isEmpty ? null : key == quiz.correctKey,
      correctKey: quiz.correctKey,
      correctOptionText: quiz.optionFor(quiz.correctKey)?.text ?? '',
      explanation: quiz.explanation,
      messageId: messageId,
    );

    final current = state.valueOrNull ?? const <AiMessage>[];
    final currentMessage = current
        .where((item) => item.id == messageId)
        .firstOrNull;
    final sourceMessage = currentMessage ?? message;
    final existing = sourceMessage.understandingCheckAttempts
        .where((attempt) => attempt.quizIndex == quizIndex)
        .firstOrNull;
    if (normalizeUnderstandingSelectedKey(existing?.selectedKey).isNotEmpty ||
        (quizIndex == 0 &&
            normalizeUnderstandingSelectedKey(
              sourceMessage.understandingSelectedKey,
            ).isNotEmpty)) {
      return localGrade;
    }

    final nextAttempts = [...sourceMessage.understandingCheckAttempts];
    final attemptPosition = nextAttempts.indexWhere(
      (attempt) => attempt.quizIndex == quizIndex,
    );
    final recordedAttempt = UnderstandingCheckAttemptRecord(
      quizIndex: quizIndex,
      selectedKey: key,
      check: understandingQuizToJson(quiz),
      correct: localGrade.correct,
      answeredAt: DateTime.now(),
    );
    if (attemptPosition >= 0) {
      nextAttempts[attemptPosition] = nextAttempts[attemptPosition].copyWith(
        selectedKey: key,
        check: recordedAttempt.check,
        correct: localGrade.correct,
        answeredAt: recordedAttempt.answeredAt,
      );
    } else {
      nextAttempts.add(recordedAttempt);
    }

    state = AsyncData([
      for (final item in current)
        item.id == messageId
            ? item.copyWith(
                understandingSelectedKey: quizIndex == 0
                    ? key
                    : item.understandingSelectedKey,
                understandingCheckAttempts: nextAttempts,
              )
            : item,
    ]);

    await persistUnderstandingSelectedKey(
      ref.read(secureStorageProvider),
      messageId: messageId,
      selectedKey: key,
      quizIndex: quizIndex,
    );

    if (!_isPersistedMessageId(messageId)) return localGrade;
    try {
      final grade = await ref
          .read(aiTutorRepositoryProvider)
          .recordUnderstandingCheck(
            conversationId: message.conversationId?.trim().isNotEmpty == true
                ? message.conversationId!
                : conversationId,
            messageId: messageId,
            userId: ref.read(currentUserIdProvider),
            selectedKey: key,
            quizIndex: quizIndex,
          );
      final latest = state.valueOrNull ?? const <AiMessage>[];
      state = AsyncData([
        for (final item in latest)
          if (item.id != messageId)
            item
          else
            item.copyWith(
              understandingCheckAttempts: [
                for (final attempt in item.understandingCheckAttempts)
                  attempt.quizIndex == quizIndex
                      ? attempt.copyWith(
                          attemptId: grade.attemptId,
                          check: <String, dynamic>{
                            ...?attempt.check,
                            if (grade.correctKey.isNotEmpty)
                              'correctKey': grade.correctKey,
                            if (grade.explanation.isNotEmpty)
                              'explanation': grade.explanation,
                          },
                          correct: grade.correct,
                        )
                      : attempt,
              ],
            ),
      ]);
      return grade;
    } catch (_) {
      // Giữ khóa local giống web khi lưu server thất bại.
      return localGrade;
    }
  }

  Future<void> learnFromSuggestionInChat({
    required String conversationId,
    required String courseId,
    String? classId,
    required ImproveSuggestionItem suggestion,
  }) async {
    ref.read(chatPendingProvider(conversationId).notifier).state = true;
    final userId = ref.read(currentUserIdProvider);
    final repo = ref.read(aiTutorRepositoryProvider);
    final improveRepo = ref.read(improvePlanRepositoryProvider);

    try {
      final result = await improveRepo.learnFromSuggestion(
        studentId: userId,
        courseId: courseId,
        classId: classId,
        conversationId: conversationId,
        topic: suggestion.effectiveTopic,
        suggestionText: suggestion.effectiveText,
        suggestionKey: suggestion.key,
      );

      ref
          .read(consumedSuggestionKeysProvider(conversationId).notifier)
          .update((keys) => {...keys, suggestion.key});

      final nextSuggestions = result.nextImproveSuggestions.isNotEmpty
          ? ImproveSuggestionItem.actionableChips(result.nextImproveSuggestions)
          : <ImproveSuggestionItem>[];

      try {
        final messages = await repo.fetchMessages(
          conversationId: conversationId,
          userId: userId,
        );
        state = AsyncData(
          _attachSuggestionsToLastAi(
            _preserveImproveSuggestions(
              previous: state.valueOrNull ?? [],
              fetched: messages,
            ),
            nextSuggestions,
            result.answer,
          ),
        );
      } catch (_) {
        final previous = state.valueOrNull ?? [];
        final userMsg = AiMessage(
          id:
              result.userMessageId ??
              'local-${DateTime.now().millisecondsSinceEpoch}',
          content: suggestion.effectiveText,
          isUser: true,
          createdAt: DateTime.now(),
        );
        final aiMsg = AiMessage(
          id:
              result.assistantMessageId ??
              'ai-${DateTime.now().millisecondsSinceEpoch}',
          content: sanitizeAiChatContent(result.answer ?? ''),
          isUser: false,
          improveSuggestions: nextSuggestions,
          createdAt: DateTime.now(),
        );
        state = AsyncData([...previous, userMsg, aiMsg]);
      }

      ref.invalidate(conversationsControllerProvider);
    } on DioException catch (e) {
      if (e.response?.statusCode == 409) {
        ref
            .read(consumedSuggestionKeysProvider(conversationId).notifier)
            .update((keys) => {...keys, suggestion.key});
      }
      rethrow;
    } finally {
      ref.read(chatPendingProvider(conversationId).notifier).state = false;
    }
  }

  /// Copies the teaching strategy of each saved assistant message onto the
  /// shown message with the same id (web reads it from history).
  void _adoptServerTeachingStrategies(List<AiMessage> fetched) {
    final current = state.valueOrNull;
    if (current == null) return;
    final next = adoptTeachingStrategies(current: current, fetched: fetched);
    if (!identical(next, current)) state = AsyncData(next);
  }

  bool _missingTeachingStrategy(String messageId) {
    final shown = (state.valueOrNull ?? const <AiMessage>[])
        .where((m) => m.id == messageId)
        .firstOrNull;
    return shown != null &&
        !shown.isUser &&
        shown.teachingStrategy == null &&
        !messageId.startsWith('ai-') &&
        !messageId.startsWith('err-');
  }

  Future<void> _refetchTeachingStrategy({
    required String conversationId,
    required String userId,
    required String messageId,
  }) async {
    await Future<void>.delayed(const Duration(milliseconds: 1500));
    if (!_missingTeachingStrategy(messageId)) return;
    try {
      final fetched = await ref
          .read(aiTutorRepositoryProvider)
          .fetchMessages(conversationId: conversationId, userId: userId);
      _adoptServerTeachingStrategies(fetched);
    } catch (_) {
      // The chip is optional; the answer stays as shown.
    }
  }

  static List<AiMessage> _preserveUserCodeSnippets({
    required List<AiMessage> previous,
    required List<AiMessage> fetched,
  }) {
    final codes = [
      for (final message in previous)
        if (message.isUser) message.codeSnippet,
    ];
    var userIndex = 0;
    return fetched.map((message) {
      if (!message.isUser) return message;
      final previousCode = userIndex < codes.length ? codes[userIndex] : null;
      userIndex += 1;
      if ((message.codeSnippet ?? '').trim().isNotEmpty) return message;
      if (previousCode == null || previousCode.trim().isEmpty) return message;
      return message.copyWith(codeSnippet: previousCode);
    }).toList();
  }

  static List<AiMessage> _preserveImproveSuggestions({
    required List<AiMessage> previous,
    required List<AiMessage> fetched,
  }) {
    final previousById = {
      for (final m in previous)
        if (!m.isUser) m.id: m,
    };
    return fetched.map((message) {
      if (message.isUser || message.hasNextImproveSuggestionsPayload) {
        return message;
      }
      final previousMessage = previousById[message.id];
      if (previousMessage == null) return message;
      return message.copyWith(
        improveSuggestions: previousMessage.improveSuggestions,
        hasNextImproveSuggestionsPayload:
            previousMessage.hasNextImproveSuggestionsPayload,
      );
    }).toList();
  }

  static List<AiMessage> _attachSuggestionsToLastAi(
    List<AiMessage> messages,
    List<ImproveSuggestionItem> suggestions,
    String? answerFallback,
  ) {
    if (messages.isEmpty) return messages;
    final aiIndex = messages.lastIndexWhere((m) => !m.isUser);
    if (aiIndex < 0) return messages;

    final merged = List<AiMessage>.from(messages);
    final current = merged[aiIndex];
    merged[aiIndex] = current.copyWith(
      content: answerFallback != null && answerFallback.trim().isNotEmpty
          ? sanitizeAiChatContent(answerFallback)
          : current.content,
      improveSuggestions: suggestions,
      hasNextImproveSuggestionsPayload: true,
    );
    return merged;
  }

  /// Gắn id server cho tin AI nhưng ưu tiên nội dung từ `/api/ai/query`.
  static List<AiMessage> _mergeQueryAnswerIntoHistory({
    required List<AiMessage> messages,
    required AiAnswer answer,
    required AiMessage fallbackAi,
    List<ImproveSuggestionItem> suggestions = const [],
  }) {
    final aiIndex = messages.lastIndexWhere((m) => !m.isUser);
    if (aiIndex < 0) return messages;

    final serverAi = messages[aiIndex];
    final queryContent = answer.answer.trim();
    final useContent = queryContent.isNotEmpty
        ? sanitizeAiChatContent(answer.answer)
        : sanitizeAiChatContent(serverAi.content);

    final merged = List<AiMessage>.from(messages);
    merged[aiIndex] = AiMessage(
      id: serverAi.id,
      content: useContent,
      isUser: false,
      mode: answer.mode ?? serverAi.mode,
      confidence: answer.confidence ?? serverAi.confidence,
      groundingType: answer.groundingType ?? serverAi.groundingType,
      answerStatus: answer.answerStatus ?? serverAi.answerStatus,
      sources: answer.sources.isNotEmpty ? answer.sources : serverAi.sources,
      sourceEvidence: answer.sourceEvidence.isNotEmpty
          ? answer.sourceEvidence
          : serverAi.sourceEvidence,
      visualEvidence: answer.visualEvidence.isNotEmpty
          ? answer.visualEvidence
          : serverAi.visualEvidence,
      escalated:
          answer.escalated ||
          answer.questionEscalationId != null ||
          serverAi.escalated ||
          serverAi.questionEscalationId != null,
      questionEscalationId:
          answer.questionEscalationId ?? serverAi.questionEscalationId,
      pinned: serverAi.pinned,
      pinnedAt: serverAi.pinnedAt,
      createdAt: serverAi.createdAt ?? fallbackAi.createdAt,
      conversationId: serverAi.conversationId ?? fallbackAi.conversationId,
      improveSuggestions: suggestions.isNotEmpty
          ? suggestions
          : fallbackAi.improveSuggestions,
      hasNextImproveSuggestionsPayload:
          answer.hasNextImproveSuggestionsPayload ||
          serverAi.hasNextImproveSuggestionsPayload ||
          fallbackAi.hasNextImproveSuggestionsPayload,
      understandingCheck:
          answer.understandingCheck ??
          serverAi.understandingCheck ??
          fallbackAi.understandingCheck,
      understandingCheckAttempts: answer.understandingCheckAttempts.isNotEmpty
          ? answer.understandingCheckAttempts
          : serverAi.understandingCheckAttempts.isNotEmpty
          ? serverAi.understandingCheckAttempts
          : fallbackAi.understandingCheckAttempts,
      understandingSelectedKey:
          normalizeUnderstandingSelectedKey(
            serverAi.understandingSelectedKey,
          ).isNotEmpty
          ? serverAi.understandingSelectedKey
          : fallbackAi.understandingSelectedKey,
      teachingStrategy:
          answer.teachingStrategy ??
          serverAi.teachingStrategy ??
          fallbackAi.teachingStrategy,
    );
    return merged;
  }

  /// Trả về `true` nếu vừa ghim, `false` nếu vừa bỏ ghim, `null` nếu không thao tác.
  Future<bool?> togglePinMessage({
    required String conversationId,
    required String messageId,
  }) async {
    if (!_isPersistedMessageId(messageId)) return null;

    final userId = ref.read(currentUserIdProvider);
    final repo = ref.read(aiTutorRepositoryProvider);
    final current = state.valueOrNull ?? [];
    final index = current.indexWhere((m) => m.id == messageId);

    late final bool willPin;
    if (index >= 0) {
      willPin = !current[index].pinned;
    } else {
      try {
        final pinned = await repo.fetchPinnedMessages(
          conversationId: conversationId,
          userId: userId,
        );
        willPin = !pinned.any((m) => m.id == messageId);
      } catch (_) {
        return null;
      }
    }

    if (willPin) {
      await repo.pinMessage(
        conversationId: conversationId,
        messageId: messageId,
        userId: userId,
      );
    } else {
      await repo.unpinMessage(
        conversationId: conversationId,
        messageId: messageId,
        userId: userId,
      );
    }

    if (index >= 0) {
      state = AsyncData(
        current
            .map(
              (m) => m.id == messageId
                  ? m.copyWith(
                      pinned: willPin,
                      pinnedAt: willPin ? DateTime.now() : null,
                    )
                  : m,
            )
            .toList(),
      );
    } else {
      ref.invalidateSelf();
    }
    ref.invalidate(pinnedMessagesControllerProvider(conversationId));
    ref.invalidate(allPinnedMessagesProvider);
    return willPin;
  }
}

class PinnedMessagesController
    extends AutoDisposeFamilyAsyncNotifier<List<AiMessage>, String> {
  @override
  Future<List<AiMessage>> build(String conversationId) async {
    final userId = ref.watch(currentUserIdProvider);
    return ref
        .read(aiTutorRepositoryProvider)
        .fetchPinnedMessages(conversationId: conversationId, userId: userId);
  }
}

final pinnedMessagesControllerProvider =
    AutoDisposeAsyncNotifierProviderFamily<
      PinnedMessagesController,
      List<AiMessage>,
      String
    >(PinnedMessagesController.new);

/// Tất cả tin đã ghim của user — gộp từ mọi cuộc trò chuyện (theo môn đang chọn).
final allPinnedMessagesProvider =
    FutureProvider.autoDispose<List<PinnedMessageEntry>>((ref) async {
      final userId = ref.watch(currentUserIdProvider);
      final conversations = await ref.watch(
        conversationsControllerProvider.future,
      );
      if (conversations.isEmpty) return const [];

      final titles = {for (final c in conversations) c.id: c.title};
      final repo = ref.read(aiTutorRepositoryProvider);
      final batches = await Future.wait(
        conversations.map((conversation) async {
          try {
            final pins = await repo.fetchPinnedMessages(
              conversationId: conversation.id,
              userId: userId,
            );
            return pins
                .map(
                  (m) => PinnedMessageEntry(
                    message: m,
                    conversationTitle: titles[conversation.id] ?? 'Hội thoại',
                  ),
                )
                .toList();
          } catch (_) {
            return <PinnedMessageEntry>[];
          }
        }),
      );

      final merged = batches.expand((batch) => batch).toList();
      merged.sort((a, b) {
        final ta =
            a.message.pinnedAt ??
            a.message.createdAt ??
            DateTime.fromMillisecondsSinceEpoch(0);
        final tb =
            b.message.pinnedAt ??
            b.message.createdAt ??
            DateTime.fromMillisecondsSinceEpoch(0);
        return tb.compareTo(ta);
      });
      return merged;
    });

class PinnedMessageEntry {
  const PinnedMessageEntry({
    required this.message,
    required this.conversationTitle,
  });

  final AiMessage message;
  final String conversationTitle;
}

/// Tin ghim hiển thị UI: gộp API + trạng thái local trong cuộc trò chuyện.
final effectivePinnedMessagesProvider = Provider.autoDispose
    .family<List<AiMessage>, String>((ref, conversationId) {
      final chatPinned =
          ref
              .watch(chatControllerProvider(conversationId))
              .valueOrNull
              ?.where((m) => m.pinned && !m.isUser)
              .toList() ??
          [];
      final apiPinned =
          ref
              .watch(pinnedMessagesControllerProvider(conversationId))
              .valueOrNull ??
          [];

      final merged = <String, AiMessage>{for (final m in apiPinned) m.id: m};
      for (final m in chatPinned) {
        merged[m.id] = m;
      }

      final list = merged.values.toList();
      list.sort((a, b) {
        final ta =
            a.pinnedAt ?? a.createdAt ?? DateTime.fromMillisecondsSinceEpoch(0);
        final tb =
            b.pinnedAt ?? b.createdAt ?? DateTime.fromMillisecondsSinceEpoch(0);
        return tb.compareTo(ta);
      });
      return list;
    });

final chatControllerProvider =
    AutoDisposeAsyncNotifierProviderFamily<
      ChatController,
      List<AiMessage>,
      String
    >(ChatController.new);

class CodeMentorController extends AutoDisposeAsyncNotifier<AiAnswer?> {
  @override
  Future<AiAnswer?> build() async => null;

  Future<void> ask({
    required String courseId,
    required String question,
    required String code,
    required String language,
    bool assignmentRelated = false,
    String? classId,
  }) async {
    state = const AsyncLoading();
    final userId = ref.read(currentUserIdProvider);
    final session = ref.read(authControllerProvider).valueOrNull;
    final tutor = ref.read(tutorSessionControllerProvider).session;
    final conversations = ref.read(conversationsControllerProvider).valueOrNull;
    final conversationId = conversations
        ?.where(
          (item) =>
              conversationBelongsToCourse(
                item,
                courseId: courseId,
                courseCode: courseId,
              ) ||
              item.courseId == null,
        )
        .map((item) => item.id)
        .where((id) => id.isNotEmpty)
        .firstOrNull;
    state = await AsyncValue.guard(
      () => ref
          .read(aiTutorRepositoryProvider)
          .codeMentorQuery(
            studentId: userId,
            courseId: courseId,
            classId: classId,
            conversationId: conversationId,
            question: question,
            code: code,
            language: language,
            assignmentRelated: assignmentRelated,
            authToken: session?.token,
            studentName: session?.fullName,
            studentEmail: session?.email,
            tutorSessionId: tutor?.id,
            sessionPhase: tutor?.phase,
          ),
    );
  }
}

final codeMentorControllerProvider =
    AutoDisposeAsyncNotifierProvider<CodeMentorController, AiAnswer?>(
      CodeMentorController.new,
    );

/// Tìm tin nhắn trong lịch sử chat qua `/api/ai/conversations/search`.
final chatMessageSearchProvider = FutureProvider.autoDispose
    .family<List<AiMessage>, String>((ref, keyword) async {
      final trimmed = keyword.trim();
      if (trimmed.isEmpty) return const [];

      final userId = ref.watch(currentUserIdProvider);
      final course = ref.watch(selectedCourseProvider);
      final courses = ref.watch(coursesControllerProvider).valueOrNull;
      final activeCourse = course ?? courses?.firstOrNull;

      return ref
          .read(aiTutorRepositoryProvider)
          .searchMessages(
            userId: userId,
            keyword: trimmed,
            courseId: activeCourse?.id,
          );
    });
