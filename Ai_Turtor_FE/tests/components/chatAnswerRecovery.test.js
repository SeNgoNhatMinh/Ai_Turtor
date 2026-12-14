import { beforeEach, describe, expect, it, vi } from 'vitest';
import { conversationApi } from '../../src/services/conversationApi';
import { recoverNewConversationAnswer } from '../../src/features/student/chat/chatAnswerRecovery';

vi.mock('../../src/services/conversationApi', () => ({
  conversationApi: { getMessages: vi.fn() },
}));

describe('recovery when n8n omits the new conversation ID', () => {
  beforeEach(() => vi.clearAllMocks());

  it('uses only a newly persisted conversation with the exact question and answer', async () => {
    const question = 'Explain interfaces';
    conversationApi.getMessages.mockResolvedValue({ messages: [
      { role: 'USER', content: question },
      { role: 'ASSISTANT', content: 'An interface declares a contract.' },
    ] });
    const loadSessions = vi.fn().mockResolvedValue([
      { id: 'old-chat' }, { id: 'new-chat' },
    ]);

    const recovered = await recoverNewConversationAnswer({
      userId: 'student-1', question, loadSessions, knownSessionIds: ['old-chat'],
    });

    expect(recovered).toEqual(expect.objectContaining({
      conversationId: 'new-chat',
      answer: 'An interface declares a contract.',
    }));
    expect(conversationApi.getMessages).toHaveBeenCalledTimes(1);
    expect(conversationApi.getMessages).toHaveBeenCalledWith(
      'new-chat', 'student-1', expect.any(Object),
    );
  });

  it('does not inspect previous chats after cancellation', async () => {
    const controller = new AbortController();
    controller.abort();
    const loadSessions = vi.fn();

    expect(await recoverNewConversationAnswer({
      userId: 'student-1', question: 'Explain interfaces',
      signal: controller.signal, loadSessions, knownSessionIds: ['old-chat'],
    })).toBeNull();
    expect(loadSessions).not.toHaveBeenCalled();
    expect(conversationApi.getMessages).not.toHaveBeenCalled();
  });
});
