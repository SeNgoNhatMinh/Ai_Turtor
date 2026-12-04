import { useRef } from 'react';
import { aiTutorApi } from '../../../services/aiTutorApi';
import { createHarnessTraceId } from '../../ai-harness/trace';
import { streamDraftMarkdown } from './markdownReveal';
import {
  beginActiveChatGeneration,
  completeActiveChatGeneration,
  getActiveChatGeneration,
} from './activeChatGeneration';

/**
 * Owns the in-flight AI request: its id, trace, abort controller and the
 * conversation it was asked in, plus the "stop generating" action. Only one
 * request runs at a time; starting a new one aborts the previous one.
 */
export function useChatRequestLifecycle({ userId, courseId, setMessages, setMessagesForConversation }) {
  const activeAiRequestIdRef = useRef(0);
  const activeRequestOriginRef = useRef(null);
  const canceledAiRequestIdsRef = useRef(new Set());
  const activeAiAbortControllerRef = useRef(null);
  const activeGenerationTraceIdRef = useRef('');

  const startRequest = ({ userId: requestUserId, conversationId, suggestionKey }) => {
    const generationTraceId = createHarnessTraceId();
    activeGenerationTraceIdRef.current = generationTraceId;
    const requestId = activeAiRequestIdRef.current + 1;
    activeAiRequestIdRef.current = requestId;
    activeRequestOriginRef.current = { requestId, conversationId: conversationId || null };
    activeAiAbortControllerRef.current?.abort();
    const controller = new AbortController();
    activeAiAbortControllerRef.current = controller;
    const cancel = () => {
      canceledAiRequestIdsRef.current.add(requestId);
      controller.abort();
      if (generationTraceId) {
        aiTutorApi.cancelGeneration(generationTraceId).catch(() => {});
      }
    };
    beginActiveChatGeneration({
      requestId,
      userId: requestUserId,
      courseId,
      conversationId: conversationId || '',
      suggestionKey: suggestionKey || '',
      cancel,
    });

    return {
      requestId,
      generationTraceId,
      signal: controller.signal,
      /** True once, if the student stopped this request; clears the mark. */
      consumeCanceled: () => {
        if (!canceledAiRequestIdsRef.current.has(requestId)) return false;
        canceledAiRequestIdsRef.current.delete(requestId);
        return true;
      },
      finish: () => {
        completeActiveChatGeneration(requestId);
        if (activeGenerationTraceIdRef.current === generationTraceId) {
          activeGenerationTraceIdRef.current = '';
        }
        if (activeAiAbortControllerRef.current === controller) {
          activeAiAbortControllerRef.current = null;
        }
      },
    };
  };

  const stopGeneration = () => {
    const running = getActiveChatGeneration();
    const requestId = activeAiRequestIdRef.current;
    if (
      running?.status === 'running'
      && running.userId === userId
      && running.courseId === courseId
      && running.requestId !== requestId
    ) {
      running.cancel?.();
      return;
    }
    if (requestId) canceledAiRequestIdsRef.current.add(requestId);
    const traceId = activeGenerationTraceIdRef.current;
    activeAiAbortControllerRef.current?.abort();
    if (traceId) {
      aiTutorApi.cancelGeneration(traceId).catch(() => {});
    }
    // Mark the canceled turn in the conversation it belongs to, which is
    // not necessarily the one currently on screen.
    const origin = activeRequestOriginRef.current;
    const markCanceled = (prev) => {
      const updated = [...(Array.isArray(prev) ? prev : [])];
      let index = -1;
      for (let i = updated.length - 1; i >= 0; i -= 1) {
        if (updated[i]?.pending) {
          index = i;
          break;
        }
      }
      if (index >= 0) {
        // What was already written stays, with a note that it stopped.
        const partial = streamDraftMarkdown(updated[index].streamingAnswer || '');
        updated[index] = {
          ...updated[index],
          answer: partial
            ? `${partial}\n\n*Đã dừng tạo câu trả lời.*`
            : 'Đã dừng tạo câu trả lời. Bạn có thể chỉnh sửa câu hỏi hoặc thử nội dung khác.',
          streamingAnswer: '',
          pending: false,
          canceled: true,
        };
      }
      return updated;
    };
    if (origin?.requestId === requestId && origin.conversationId) {
      setMessagesForConversation(origin.conversationId, markCanceled);
    } else {
      setMessages(markCanceled);
    }
  };

  return { startRequest, stopGeneration };
}
