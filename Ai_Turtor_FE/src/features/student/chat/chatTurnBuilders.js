// Pure builders for one student chat turn: the request payload sent to the
// harness and the message objects written into the conversation. Keeping them
// free of React state lets useStudentChatController read as orchestration.
import { asArray, getMessageTeachingStrategy } from '../../../services/normalizers';
import { buildAiServiceErrorMessage, isAiServiceErrorText } from '../../../utils/errorMessages';
import { hasBrokenTextEncoding, repairMojibake } from '../../../utils/textEncoding';
import { DAILY_SESSION_COMPLETE_MESSAGE } from '../../../constants/sessionQuota';
import { isGuidedLessonPrompt } from '../learning/studySuggestionPrompt';
import { isUnavailableAnswer, normalizeAnswerStatus } from '../../../utils/answerStatus';

export const OWN_LLM_REQUIRED_MESSAGE = 'Hết 10 câu của hệ thống cho môn này. Gắn API LLM của bạn để học tiếp bằng tài liệu nhà trường.';
export const CHAT_TURN_FAILED_MESSAGE = 'Mình chưa soạn xong lượt này. Thử lại giúp mình nhé.';

// Hidden grading turn built by buildFinishedWorkReviewPrompt; it quotes the lesson title.
const isFinishedWorkReviewText = (text) => (
  /^\s*Học sinh đã nộp (?:cả bài tập có hướng dẫn và quiz|bài tập có hướng dẫn)\./i.test(String(text || ''))
);

export const getSafeConversationTitle = (value, courseId) => {
  const repairedTitle = repairMojibake(value).trim();
  if (!repairedTitle || hasBrokenTextEncoding(repairedTitle)) {
    return courseId ? `AI Tutor - ${courseId}` : 'Cuộc trò chuyện mới';
  }
  return repairedTitle;
};

const clickedText = (requestContext, text) => (
  requestContext.clickedSuggestion || requestContext.displayQuestion || text
);

/** The optimistic turn shown while the AI composes. */
export function buildPendingTurn({ text, requestId, requestContext, requestedMode }) {
  return {
    question: text,
    answer: null,
    pending: true,
    requestId,
    clientMessageId: `local-${requestId}`,
    interactionType: requestContext.interactionType || '',
    displayQuestion: requestContext.displayQuestion || '',
    clickedSuggestion: requestContext.clickedSuggestion || '',
    studySuggestionKey: requestContext.studySuggestionKey || '',
    requestedMode,
  };
}

/**
 * Optional provenance fields for the harness request: improve plan, the kind
 * of interaction, remediation origin, source materials and lesson chapter.
 */
export function buildRequestContextPayload(text, requestContext) {
  const improvePlanPayload = requestContext.improvePlanId && requestContext.planItemId
    ? {
      improvePlanId: requestContext.improvePlanId,
      planItemId: requestContext.planItemId,
      clickedSuggestion: clickedText(requestContext, text),
    }
    : {};
  const sourceProvenancePayload = Array.isArray(requestContext.sourceMaterialIds)
    && requestContext.sourceMaterialIds.length > 0
    ? {
      interactionType: requestContext.interactionType || 'SOURCE_BACKED_STUDY_TIP',
      sourceMaterialIds: requestContext.sourceMaterialIds,
      sourceChunkIds: Array.isArray(requestContext.sourceChunkIds)
        ? requestContext.sourceChunkIds
        : [],
      clickedSuggestion: clickedText(requestContext, text),
    }
    : {};
  const guidedLesson = requestContext.interactionType === 'GUIDED_LESSON'
    || (!isFinishedWorkReviewText(text) && isGuidedLessonPrompt(text));
  const effectiveInteractionType = requestContext.interactionType
    || (guidedLesson ? 'GUIDED_LESSON' : '');
  const interactionPayload = effectiveInteractionType
    ? {
      interactionType: effectiveInteractionType,
      clickedSuggestion: clickedText(requestContext, text),
    }
    : {};
  const remediationPayload = effectiveInteractionType === 'UNDERSTANDING_REMEDIATION'
    ? {
      originAssistantMessageId: requestContext.originAssistantMessageId || '',
      understandingAttemptId: requestContext.understandingAttemptId || '',
      originalQuestion: requestContext.originalQuestion || requestContext.displayQuestion || '',
    }
    : {};
  const lessonProvenancePayload = requestContext.interactionType === 'GUIDED_LESSON'
    ? {
      chapterKey: requestContext.chapterKey || '',
      chapterTitle: requestContext.chapterTitle || '',
    }
    : {};
  // Same merge order as before: later sections win on shared keys.
  return {
    ...improvePlanPayload,
    ...interactionPayload,
    ...remediationPayload,
    ...sourceProvenancePayload,
    ...lessonProvenancePayload,
  };
}

const responseMessageId = (data) => (
  data.assistantMessageId || data.messageId || data.aiMessageId || data.responseMessageId
);

/** The finished turn built from the harness response. */
export function buildAnsweredTurn({ text, requestContext, requestedMode, data, conversationId }) {
  const answerText = String(data.answer || '');
  const outcome = String(data.outcome || '').toUpperCase();
  const answerStatus = normalizeAnswerStatus(data.answerStatus);
  const isAiServiceError = outcome === 'AI_UNAVAILABLE'
    || isUnavailableAnswer({ answerStatus })
    || isAiServiceErrorText(answerText);
  const messageId = responseMessageId(data);
  return {
    question: text,
    interactionType: requestContext.interactionType || '',
    displayQuestion: requestContext.displayQuestion || '',
    clickedSuggestion: requestContext.clickedSuggestion || '',
    studySuggestionKey: requestContext.studySuggestionKey || '',
    requestedMode,
    answer: answerText,
    rawAnswer: answerText,
    understandingCheck: data.understandingCheck || null,
    id: messageId,
    messageId,
    assistantMessageId: messageId,
    userMessageId: data.userMessageId,
    conversationId,
    mode: data.mode || 'RAG',
    confidence: data.confidence,
    sources: data.sources || [],
    sourceEvidence: asArray(data.sourceEvidence),
    groundingType: data.groundingType || null,
    answerStatus,
    teachingStrategy: getMessageTeachingStrategy(data),
    nextImproveSuggestions: Array.isArray(data.nextImproveSuggestions)
      ? data.nextImproveSuggestions
      : undefined,
    questionEscalationId: data.questionEscalationId || data.escalationId || null,
    outcome: outcome || (data.escalated ? 'NEEDS_MENTOR' : 'ANSWERED'),
    aiServiceError: isAiServiceError,
    retryable: isAiServiceError,
    pending: false,
    streamingAnswer: '',
    streamRetrying: false,
    // The backend composed the whole answer; the chat reveals it gradually.
    revealAnswer: !isAiServiceError,
  };
}

/** Turn answered by the student's own LLM over school materials. */
export function buildOwnLlmTurn(current, text, schoolAnswer) {
  const answerText = String(schoolAnswer?.answer || '');
  return {
    ...current,
    question: text,
    answer: answerText,
    rawAnswer: answerText,
    confidence: schoolAnswer?.grounded ? 0.9 : 0,
    sources: schoolAnswer?.grounded ? ['Tài liệu nhà trường'] : [],
    pending: false,
    revealAnswer: true,
    personalLlm: true,
    nextImproveSuggestions: Array.isArray(schoolAnswer?.nextImproveSuggestions)
      ? schoolAnswer.nextImproveSuggestions
      : current.nextImproveSuggestions,
  };
}

export function buildOwnLlmRequiredTurn(text) {
  return {
    question: text,
    answer: OWN_LLM_REQUIRED_MESSAGE,
    rawAnswer: OWN_LLM_REQUIRED_MESSAGE,
    confidence: 1,
    sources: [],
    pending: false,
    revealAnswer: true,
  };
}

export function buildSessionCompleteTurn(text) {
  return {
    question: text,
    answer: DAILY_SESSION_COMPLETE_MESSAGE,
    rawAnswer: DAILY_SESSION_COMPLETE_MESSAGE,
    confidence: 1,
    sources: [],
    sessionComplete: true,
    aiServiceError: false,
    retryable: false,
    pending: false,
  };
}

export function buildFailedTurn({ text, requestContext, friendlyError, retryable, escalation }) {
  return {
    question: text,
    answer: buildAiServiceErrorMessage(friendlyError),
    rawAnswer: friendlyError,
    confidence: 0,
    sources: [],
    clickedSuggestion: requestContext.clickedSuggestion || '',
    studySuggestionKey: requestContext.studySuggestionKey || '',
    aiServiceError: true,
    retryable,
    questionEscalationId: escalation?.questionEscalationId
      || escalation?.id
      || escalation?.escalationId
      || null,
    pending: false,
  };
}
