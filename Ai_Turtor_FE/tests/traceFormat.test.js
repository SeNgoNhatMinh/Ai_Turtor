import test from 'node:test';
import assert from 'node:assert/strict';
import { contentRecord, workerSpans } from '../src/features/admin/ai-traces/traceFormat.js';

const at = (seconds) => new Date(Date.UTC(2026, 11, 9, 14, 0, seconds)).toISOString();

const events = [
  { workerId: 'request', status: 'OUTPUT', output: 'Microservices là gì?', createdAt: at(0) },
  { workerId: 'worker-1', status: 'STARTED', createdAt: at(1) },
  { workerId: 'worker-1', status: 'SUCCESS', durationMs: 4000, createdAt: at(5) },
  { workerId: 'worker-1', status: 'OUTPUT', outputPreview: 'Bản nháp… [truncated]', createdAt: at(5) },
  { workerId: 'guided-practice', status: 'OUTPUT', output: 'Bài tập', createdAt: at(6) },
  { workerId: 'final-answer', status: 'OUTPUT', output: 'Bản cũ', createdAt: at(6) },
  { workerId: 'final-answer', status: 'OUTPUT', output: 'Bản giao', outputTruncated: true, createdAt: at(7) },
];

test('contentRecord returns the latest full output of a record', () => {
  assert.deepEqual(contentRecord(events, 'final-answer'), { text: 'Bản giao', truncated: true });
  assert.deepEqual(contentRecord(events, 'request'), { text: 'Microservices là gì?', truncated: false });
});

test('contentRecord falls back to the preview of older events', () => {
  assert.equal(contentRecord(events, 'worker-1').text, 'Bản nháp… [truncated]');
});

test('contentRecord is null when the trace has no such record', () => {
  assert.equal(contentRecord(events, 'worker-3'), null);
  assert.equal(contentRecord(undefined, 'request'), null);
});

test('workerSpans draws workers only, not the question or answer records', () => {
  const spans = workerSpans(events, at(0));
  assert.deepEqual(spans.map((span) => span.workerId), ['worker-1']);
  assert.equal(spans[0].spanMs, 4000);
});
