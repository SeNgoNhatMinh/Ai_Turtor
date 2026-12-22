import test from 'node:test';
import assert from 'node:assert/strict';
import { filterReplyTimes, formatWait, waitSpread } from '../src/features/learning-statistics/replyTimes.js';

test('waits are shown in minutes, hours or days', () => {
  assert.equal(formatWait(null), '-');
  assert.equal(formatWait(0.4), 'dưới 1 phút');
  assert.equal(formatWait(3.5), '3,5 phút');
  assert.equal(formatWait(42.4), '42 phút');
  assert.equal(formatWait(90), '1,5 giờ');
  assert.equal(formatWait(3 * 24 * 60), '3 ngày');
});

test('median with Q1 - Q3, or "-" when nothing was answered', () => {
  assert.equal(waitSpread({ n: 3, median: 10, q1: 4, q3: 90 }), '10 phút (4 phút - 1,5 giờ)');
  assert.equal(waitSpread({ n: 0 }), '-');
  assert.equal(waitSpread(undefined), '-');
});

test('the search word matches teachers by name and waiting questions by teacher, student or course', () => {
  const data = {
    teachers: [{ name: 'Cô Hai' }, { name: 'Thầy Một' }],
    waiting: [
      { teacherName: 'Thầy Một', studentName: 'Bình', courseId: 'PRF192' },
      { teacherName: 'Cô Hai', studentName: 'Chi', courseId: 'DBI202', courseName: 'Database' },
    ],
  };
  assert.equal(filterReplyTimes(data, '').teachers.length, 2);
  const result = filterReplyTimes(data, 'hai');
  assert.deepEqual(result.teachers.map((row) => row.name), ['Cô Hai']);
  assert.deepEqual(result.waiting.map((row) => row.studentName), ['Chi']);
  assert.deepEqual(filterReplyTimes(data, 'database').waiting.map((row) => row.studentName), ['Chi']);
  assert.deepEqual(filterReplyTimes(undefined, 'x'), { teachers: [], waiting: [] });
});
