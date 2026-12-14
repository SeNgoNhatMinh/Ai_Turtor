import { useEffect, useRef } from 'react';
import { getUserFacingError } from '../services/apiClient';
import { aiTutorApi } from '../services/aiTutorApi';
import { supportChatApi } from '../services/supportChatApi';
import { n8nService } from '../services/n8nService';
import { readStudentOwnLlm } from '../features/student/chat/studentOwnLlm';
import { useConversationSessions } from '../features/student/chat/useConversationSessions';
import { isDailyCourseQuotaError } from '../constants/sessionQuota';
import {
  createMissingChatAnswerError,
  isN8nTimeoutError,
  recoverCanonicalAnswer,
  recoverInFlightAnswer,
  recoverNewConversationAnswer,
} from '../features/student/chat/chatAnswerRecovery';
import { useDailyQuestionQuota } from '../features/student/chat/useDailyQuestionQuota';
import { useTutorSessionController } from '../features/student/chat/useTutorSessionController';
import { isSuccessfulStudySuggestionAnswer } from '../features/student/learning/studySuggestionProgress';
import { rememberActiveChatConversation } from '../features/student/chat/activeChatGeneration';
import { useChatRequestLifecycle } from '../features/student/chat/useChatRequestLifecycle';
import { useUnderstandingCheckAnswer } from '../features/student/chat/useUnderstandingCheckAnswer';
import { reconcileChatTurn } from '../features/student/chat/reconcileChatTurn';
import {
  CHAT_TURN_FAILED_MESSAGE,
  buildAnsweredTurn,
  buildFailedTurn,
  buildOwnLlmRequiredTurn,
  buildOwnLlmTurn,
  buildPendingTurn,
  buildRequestContextPayload,
  buildSessionCompleteTurn,
  getSafeConversationTitle,
} from '../features/student/chat/chatTurnBuilders';

export function useStudentChatController({
  currentUser,
  studentId,
  courseId,
  classId,
  triggerToast,
  setCodeMentorDiagnostics,
  onStudySuggestionAnswered,
}) {
  const conversation = useConversationSessions({
    currentUser,
    studentId,
    courseId,
    classId,
    triggerToast,
  });
  const {
    userId,
    activeSessionId,
    activeSessionTitle,
    sessions,
    messages,
    isSessionsLoading,
    isMessagesLoading,
    sessionMutationKey,
    isCreatingSession,
    turnLimitNotice,
    activeSessionQuestionCount,
    activeSessionMaxTurnsReached,
    adoptNewChatConversation,
    setActiveSessionTitle,
    setMessages,
    setMessagesForConversation,
    getActiveSessionId,
    bumpConversationActivity,
    dismissTurnLimitNotice,
    resetChat,
    loadChatSessions,
    handleSelectSession,
    handleCreateSession,
    handleDeleteSession,
    handleRenameSession,
  } = conversation;
  const userIdRef = useRef(userId);

  useEffect(() => {
    userIdRef.current = userId;
  }, [userId]);

  const {
    dailyQuota,
    applyQuotaPayload,
    refreshDailyQuota,
    markDailyQuotaExhausted,
  } = useDailyQuestionQuota({ userId, studentId, courseId });
  const {
    activeTutorSession,
    liveSupportLevel,
    tutorSessionSummary,
    isTutorSessionLoading,
    openTutorSession,
    closeTutorSessionIfDailyComplete,
    applyTutorResponse,
  } = useTutorSessionController({
    userId,
    courseId,
    classId,
    activeSessionId,
    triggerToast,
    setMessages,
    loadChatSessions,
    bumpConversationActivity,
    handleSelectSession,
  });
  const { startRequest, stopGeneration } = useChatRequestLifecycle({
    userId,
    courseId,
    setMessages,
    setMessagesForConversation,
  });

  const getStudentUserId = () => userIdRef.current || userId;

  const handleLockUnderstandingAnswer = useUnderstandingCheckAnswer({
    activeSessionId,
    setMessages,
    getStudentUserId,
  });

  const reportStudySuggestionAnswered = (requestContext, text) => {
    onStudySuggestionAnswered?.({
      studySuggestionKey: requestContext.studySuggestionKey,
      text: requestContext.clickedSuggestion || requestContext.displayQuestion || text,
    });
  };

  // n8n timed out: wait for the answer the harness is still writing rather
  // than generating a second, untraced one that would also spend quota.
  const sendToHarness = async (payload, { signal, conversationId, userId: requestUserId, text }) => {
    try {
      return await n8nService.sendStudentChat(payload, { signal });
    } catch (n8nError) {
      if (signal.aborted || isDailyCourseQuotaError(n8nError) || !isN8nTimeoutError(n8nError)) {
        throw n8nError;
      }
      console.warn('n8n timed out; waiting for the in-flight answer instead of generating again');
      const recovered = await recoverInFlightAnswer({
        conversationId: conversationId || '',
        userId: requestUserId,
        question: text,
        signal,
        loadSessions: (opts) => loadChatSessions(opts),
      });
      if (recovered) return recovered;
      throw n8nError;
    }
  };

  const syncQuotaAfterAnswer = async (data) => {
    let nextQuota = applyQuotaPayload(data);
    if (!nextQuota) {
      try {
        nextQuota = await refreshDailyQuota();
      } catch {
        nextQuota = null;
      }
    }
    if (nextQuota && nextQuota.remaining <= 0) {
      await closeTutorSessionIfDailyComplete(0);
    } else {
      applyTutorResponse(data);
    }
  };

  const handleSendQuery = async (chatInput, codeSnippet, setAvatarEmotion, requestContext = {}) => {
    const text = chatInput.trim();
    const requestedMode = requestContext.requestedMode === 'CODE' ? 'CODE' : 'RAG';
    const userId = getStudentUserId();
    if (!userId) {
      triggerToast('Vui lòng đăng nhập trước khi gửi tin nhắn.');
      return;
    }
    if (!courseId || !classId) {
      triggerToast('Tài khoản chưa được ghi danh vào lớp. Vui lòng liên hệ Admin hoặc giáo viên.');
      return;
    }
    const previousSessionId = activeSessionId;
    const previousSessionTitle = activeSessionTitle;
    const knownSessionIds = (Array.isArray(sessions) ? sessions : [])
      .map((session) => session?.id || session?.conversationId).filter(Boolean);
    const request = startRequest({
      userId,
      conversationId: previousSessionId,
      suggestionKey: requestContext.studySuggestionKey,
    });
    const { requestId, generationTraceId, signal } = request;
    if (previousSessionId) {
      bumpConversationActivity({
        conversationId: previousSessionId,
        title: previousSessionTitle,
        messageCountIncrement: 1,
        questionCountIncrement: 1,
      });
    }
    setMessages((prev) => [...prev, buildPendingTurn({ text, requestId, requestContext, requestedMode })]);

    // The reply must land in the conversation where the question was asked
    // (previousSessionId), even if the student opens another conversation
    // while the AI is composing. Never write into the currently open one.
    // Set when a new chat adopts the conversation the backend created for it.
    let adoptedSessionId = '';
    const applyToTargetTurn = (transform) => {
      const apply = (list) => {
        return reconcileChatTurn(list, requestId, transform);
      };
      const targetSessionId = previousSessionId || adoptedSessionId;
      if (targetSessionId) {
        setMessagesForConversation(targetSessionId, apply);
      } else if (!getActiveSessionId()) {
        // Asked from the new-chat screen and the student is still there.
        setMessages(apply);
      }
      // Asked from the new-chat screen but the student has since opened
      // another conversation: write nothing anywhere. The answer is
      // persisted server-side and loads with its own conversation.
    };

    try {
      if (dailyQuota.remaining <= 0) {
        const ownLlm = readStudentOwnLlm(userId);
        if (!ownLlm) {
          applyToTargetTurn(() => buildOwnLlmRequiredTurn(text));
          setAvatarEmotion('idle');
          return;
        }
        const schoolAnswer = await aiTutorApi.answerFromSchoolMaterials({
          courseId,
          classId,
          question: text,
          provider: ownLlm.provider,
          model: ownLlm.model,
        }, ownLlm.apiKey, { signal });
        if (request.consumeCanceled()) return;
        applyToTargetTurn((current) => buildOwnLlmTurn(current, text, schoolAnswer));
        if (requestContext.studySuggestionKey && schoolAnswer?.grounded
          && String(schoolAnswer?.answerStatus || '').toUpperCase() !== 'PARTIAL'
          && String(schoolAnswer?.answerStatus || '').toUpperCase() !== 'ROADMAP'
          && String(schoolAnswer?.answer || '').trim()) {
          reportStudySuggestionAnswered(requestContext, text);
        }
        setAvatarEmotion(schoolAnswer?.grounded ? 'success' : 'idle');
        return;
      }

      let data = await sendToHarness({
        studentId: userId,
        studentName: currentUser?.fullName || '',
        studentEmail: currentUser?.email || '',
        courseId,
        classId,
        message: text,
        question: text,
        codeSnippet: codeSnippet || '',
        requestedMode,
        conversationId: previousSessionId || '',
        tutorSessionId: activeTutorSession?.id || '',
        sessionPhase: activeTutorSession?.phase || 'TEACH',
        traceId: generationTraceId,
        ...buildRequestContextPayload(text, requestContext),
      }, { signal, conversationId: previousSessionId, userId, text });

      let responseConversationId = data.conversationId || previousSessionId;
      if (!String(data.answer || '').trim()) {
        const canonicalExchange = responseConversationId
          ? await recoverCanonicalAnswer({
            conversationId: responseConversationId,
            userId,
            question: text,
            signal,
          })
          : await recoverNewConversationAnswer({
            userId,
            question: text,
            signal,
            loadSessions: loadChatSessions,
            knownSessionIds,
          });
        if (canonicalExchange) {
          responseConversationId = canonicalExchange.conversationId || responseConversationId;
          data = {
            ...data,
            ...canonicalExchange,
            answer: canonicalExchange.answer,
            conversationId: responseConversationId,
          };
        }
      }
      await syncQuotaAfterAnswer(data);
      // The reply is completed in the conversation where the question was
      // asked, whatever id the backend reports back. Only a question sent
      // with no conversation yet adopts the conversation the backend created.
      const displayConversationId = previousSessionId || responseConversationId;
      const displayConversationTitle = getSafeConversationTitle(
        getSafeConversationTitle(data.conversationTitle || data.title || previousSessionTitle, courseId),
        courseId,
      );

      if (!String(data.answer || '').trim()) {
        throw createMissingChatAnswerError();
      }
      if (request.consumeCanceled()) return;

      // Adopt the backend-created conversation only if the student is
      // still on the new-chat screen; never yank them out of a
      // conversation they opened while waiting.
      if (!previousSessionId && responseConversationId && !getActiveSessionId()) {
        adoptedSessionId = responseConversationId;
        adoptNewChatConversation(responseConversationId);
        setActiveSessionTitle(displayConversationTitle);
      }
      rememberActiveChatConversation(requestId, {
        conversationId: displayConversationId,
        title: displayConversationTitle,
      });

      const reportedQuestionCount = data.userQuestionCount ?? data.questionCount;
      const hasReportedQuestionCount = reportedQuestionCount != null && reportedQuestionCount !== '';
      bumpConversationActivity({
        conversationId: displayConversationId,
        title: displayConversationTitle,
        lastMessageAt: data.lastMessageAt || data.updatedAt || new Date().toISOString(),
        messageCountIncrement: 0,
        // A new conversation is not incremented on send. n8n does not return
        // userQuestionCount, so count that first turn here; later turns were
        // already incremented when the student pressed send.
        questionCountIncrement: hasReportedQuestionCount || previousSessionId ? 0 : 1,
        questionCount: hasReportedQuestionCount ? reportedQuestionCount : undefined,
        maxTurnsReached: data.maxTurnsReached,
      });
      loadChatSessions({ silent: true }).catch(() => {});

      const finalTurn = buildAnsweredTurn({
        text,
        requestContext,
        requestedMode,
        data,
        conversationId: displayConversationId,
      });
      applyToTargetTurn(() => finalTurn);
      if (isSuccessfulStudySuggestionAnswer({
        ...finalTurn,
        studySuggestionKey: requestContext.studySuggestionKey,
        escalated: data.escalated,
      })) {
        reportStudySuggestionAnswered(requestContext, text);
      }

      if (data.mode === 'CODE' || data.mode === 'CODE_MENTOR') {
        setCodeMentorDiagnostics?.(data.answer);
        setAvatarEmotion('success');
      } else if (data.escalated || data.mode === 'ESCALATE') {
        setAvatarEmotion('idle');
      } else {
        setAvatarEmotion('success');
      }
    } catch (error) {
      if (request.consumeCanceled()) return;

      const quotaReached = isDailyCourseQuotaError(error);
      let timeoutEscalation = null;
      if (isN8nTimeoutError(error) && userId && courseId && classId) {
        try {
          timeoutEscalation = await supportChatApi.createEscalation({
            studentId: userId,
            studentName: currentUser?.fullName || currentUser?.name || '',
            studentEmail: currentUser?.email || '',
            courseId,
            classId,
            conversationId: previousSessionId || '',
            question: text,
            aiResponse: 'AI Tutor bị timeout khi xử lý câu hỏi; chưa có câu trả lời hoàn chỉnh.',
            reason: 'AI Tutor timeout khi xử lý yêu cầu học tập. Cần giảng viên xem xét và hỗ trợ sinh viên.',
          });
        } catch (escalationError) {
          console.warn('Could not escalate AI Tutor timeout to teacher:', escalationError);
        }
      }
      if (quotaReached) {
        markDailyQuotaExhausted();
        await closeTutorSessionIfDailyComplete(0);
        applyToTargetTurn(() => buildSessionCompleteTurn(text));
        setAvatarEmotion('idle');
        return;
      }

      const friendlyError = getUserFacingError(error, CHAT_TURN_FAILED_MESSAGE);
      applyToTargetTurn(() => buildFailedTurn({
        text,
        requestContext,
        friendlyError,
        retryable: true,
        escalation: timeoutEscalation,
      }));
      setAvatarEmotion('idle');
      triggerToast(friendlyError, 'error');
      try {
        const nextQuota = await refreshDailyQuota();
        if (nextQuota?.remaining <= 0) {
          await closeTutorSessionIfDailyComplete(0);
        }
      } catch {
        // Keep the last known daily count if the quota endpoint is unavailable.
      }
    } finally {
      request.finish();
    }
  };

  return {
    activeSessionId,
    activeSessionTitle,
    sessions,
    isSessionsLoading,
    isMessagesLoading,
    sessionMutationKey,
    isCreatingSession,
    messages,
    activeSessionQuestionCount,
    activeSessionMaxTurnsReached,
    courseDailyQuota: dailyQuota,
    courseDailyQuotaExhausted: dailyQuota.remaining <= 0,
    turnLimitNotice,
    dismissTurnLimitNotice,
    resetChat,
    loadChatSessions,
    handleSelectSession,
    handleCreateSession,
    handleDeleteSession,
    handleRenameSession,
    handleSendQuery,
    handleLockUnderstandingAnswer,
    handleStopAiGeneration: stopGeneration,
    activeTutorSession,
    studentSupportLevel: liveSupportLevel,
    tutorSessionSummary,
    isTutorSessionLoading,
    openTutorSession,
  };
}
