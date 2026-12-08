import test from 'node:test';
import assert from 'node:assert/strict';
import { inClientKeys } from '../src/features/student/chat/understandingCheck.js';

// 2026-12-08: the client showed the model's order; the server graded its shuffled copy.
test('maps the server answer back onto the options this client shows, by text', () => {
  const quiz = {
    options: [
      { key: 'A', text: 'Để tăng số lượng tiến trình có thể chạy đồng thời.' },
      { key: 'B', text: 'Để đảm bảo hệ thống hoạt động ổn định.' },
      { key: 'C', text: 'Để giảm thiểu lượng bộ nhớ cần thiết cho hệ thống.' },
    ],
  };
  const result = inClientKeys(
    { correct: true, selectedKey: 'C', correctKey: 'C', correctOptionText: 'Để đảm bảo hệ thống hoạt động ổn định.' },
    quiz,
    'B',
  );

  assert.equal(result.correct, true);
  assert.equal(result.selectedKey, 'B');
  assert.equal(result.correctKey, 'B');
});
