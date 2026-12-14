import { afterEach, expect, it, vi } from 'vitest';

vi.mock('../../src/services/conversationApi', () => ({
  conversationApi: { getMessages: vi.fn() },
}));

import { conversationApi } from '../../src/services/conversationApi';
import {
  isN8nTimeoutError,
  recoverInFlightAnswer,
} from '../../src/features/student/chat/chatAnswerRecovery';

afterEach(() => {
  vi.useRealTimers();
  vi.clearAllMocks();
});

it('recovers a persisted lesson and quiz after a gateway timeout without regenerating', async () => {
  vi.useFakeTimers();
  conversationApi.getMessages
    .mockResolvedValueOnce([])
    .mockResolvedValueOnce([
      { role: 'USER', content: 'Bài 4: Dùng JSP để hiển thị nội dung.' },
      {
        role: 'ASSISTANT',
        content: 'JSP hiển thị nội dung động.',
        understandingCheck: { question: 'JSP dùng để làm gì?', options: ['A', 'B'] },
      },
    ]);

  const recovery = recoverInFlightAnswer({
    conversationId: 'conversation-1',
    userId: 'student-1',
    question: 'Bài 4: Dùng JSP để hiển thị nội dung.',
  });
  await vi.runAllTimersAsync();
  const result = await recovery;

  expect(result.answer).toBe('JSP hiển thị nội dung động.');
  expect(result.understandingCheck.question).toBe('JSP dùng để làm gì?');
  expect(result.conversationId).toBe('conversation-1');
  expect(conversationApi.getMessages).toHaveBeenCalledTimes(2);
});

it('only treats transport timeouts as potentially in-flight answers', () => {
  expect(isN8nTimeoutError({ details: { code: 'N8N_HTTP_504' } })).toBe(true);
  expect(isN8nTimeoutError({ code: 'N8N_TIMEOUT' })).toBe(true);
  expect(isN8nTimeoutError({ details: { code: 'N8N_HTTP_502' } })).toBe(false);
  expect(isN8nTimeoutError({ details: { code: 'N8N_HTTP_401' } })).toBe(false);
});
