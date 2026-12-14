import test from 'node:test';
import assert from 'node:assert/strict';
import { reconcileChatTurn } from '../src/features/student/chat/reconcileChatTurn.js';

test('replaces the pending turn when it is still in the cache', () => {
  const pending = { requestId: 'request-1', question: 'Bài 2', pending: true };
  const result = reconcileChatTurn([pending], 'request-1', (current) => ({
    ...current, answer: 'Bài học', pending: false,
  }));
  assert.equal(result.length, 1);
  assert.equal(result[0].answer, 'Bài học');
});

test('does not append a second answer after server history replaced the pending turn', () => {
  const persisted = {
    id: 'user-1', userMessageId: 'user-1', assistantMessageId: 'assistant-1',
    question: 'Bài 2', answer: 'Bài học',
  };
  const result = reconcileChatTurn([persisted], 'request-1', () => ({
    userMessageId: 'user-1', assistantMessageId: 'assistant-1',
    question: 'Bài 2', answer: 'Bài học', revealAnswer: true,
  }));
  assert.equal(result.length, 1);
  assert.equal(result[0].revealAnswer, true);
});
