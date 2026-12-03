import test from 'node:test';
import assert from 'node:assert/strict';
import {
  nextRevealIndex,
  revealDurationMs,
  revealIndexAt,
  revealSourceMarkdown,
  safeRevealMarkdown,
  shouldRevealAnswer,
} from '../src/features/student/chat/markdownReveal.js';

test('streams the lesson body and holds the understanding-check section until the end', () => {
  const markdown = [
    'Cache L2 chia sẻ giúp các core đọc dữ liệu đã có sẵn.',
    '',
    '## Kiểm tra hiểu',
    'Câu hỏi: L2 chia sẻ giúp gì?',
    'A. Giảm độ trễ',
    'B. Xóa RAM',
    'Đáp án: A',
    'Giải thích: Core khác đọc được ngay.',
  ].join('\n');

  assert.equal(
    revealSourceMarkdown(markdown),
    'Cache L2 chia sẻ giúp các core đọc dữ liệu đã có sẵn.',
  );
  assert.equal(shouldRevealAnswer({ enabled: true, markdown }), true);
  assert.equal(shouldRevealAnswer({ enabled: false, markdown }), false);
  assert.equal(shouldRevealAnswer({ enabled: true, markdown, reducedMotion: true }), false);
});

test('does not animate a tiny reply', () => {
  assert.equal(shouldRevealAnswer({ enabled: true, markdown: 'OK.' }), false);
});

test('advances in whole words at a time-based pace', () => {
  const full = 'Servlet là Java component chạy trên máy chủ web để xử lý request.';
  const duration = revealDurationMs(full.length);
  assert.ok(duration >= 900, 'short replies still take long enough to read as typed');
  const halfway = revealIndexAt(full, duration / 2, duration);
  assert.ok(halfway > 0 && halfway < full.length);
  assert.ok(halfway === full.length || /\s/.test(full[halfway]), 'stops at the end of a word');
  assert.equal(revealIndexAt(full, duration, duration), full.length);
  assert.equal(nextRevealIndex(full, full.length - 2, 80), full.length);
});

test('caps the reveal of a long answer at a few seconds', () => {
  assert.equal(revealDurationMs(20000), 5500);
});

test('partial markdown renders like the finished answer', () => {
  assert.equal(safeRevealMarkdown('Dùng **HttpSession** để lưu **giỏ hàng**', 33), 'Dùng **HttpSession** để lưu ');
  assert.equal(
    safeRevealMarkdown('Ví dụ:\n```java\nsession.set(1);\n```', 22),
    'Ví dụ:\n```java\nsession\n```',
  );
  const table = 'Bảng:\n| A | B |\n|---|---|\n| 1 | 2 |\n';
  assert.equal(safeRevealMarkdown(table, 12), 'Bảng:\n', 'no header without its separator');
  assert.equal(safeRevealMarkdown(table, 32), 'Bảng:\n| A | B |\n|---|---|\n');
  assert.equal(safeRevealMarkdown('Xem [tài liệu](http://x) nhé', 15), 'Xem ');
  assert.equal(safeRevealMarkdown('Mảng `arr[i]` lấy phần tử', 25), 'Mảng `arr[i]` lấy phần tử');
});
