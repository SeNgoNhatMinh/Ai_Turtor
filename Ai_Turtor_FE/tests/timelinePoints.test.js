import test from 'node:test';
import assert from 'node:assert/strict';
import {
  courseEvents, levelPoints, questionBars, quizPoints, timeDomain, timeTicks, toTime,
} from '../src/features/learning-statistics/timelinePoints.js';

const course = {
  sessions: [
    { at: '2026-12-01T09:00:00', supportLevel: 'STANDARD' },
    { at: '2026-12-02T09:00:00', supportLevel: 'UNKNOWN' },
    { at: '2026-12-03T09:00:00', supportLevel: 'HIGH_SUPPORT' },
  ],
  quizzes: [{ at: '2026-12-02T10:00:00', percent: 40 }, { at: '2026-12-04T10:00:00', percent: null }],
  questionDays: [{ date: '2026-12-02', count: 3 }],
  escalations: [{ at: '2026-12-03T11:00:00', status: 'COMPLETED', teacherName: 'Teacher A' }],
};

test('levels rank higher when the student needs less support; sessions without a level are left out', () => {
  assert.deepEqual(levelPoints(course).map((point) => point.rank), [2, 1]);
  assert.deepEqual(quizPoints(course).map((point) => point.percent), [40]);
  assert.deepEqual(questionBars(course).map((point) => point.count), [3]);
});

test('the charts share one time axis with half a day of margin', () => {
  const [min, max] = timeDomain(course);
  assert.equal(min, toTime('2026-12-01T09:00:00') - 12 * 60 * 60 * 1000);
  assert.equal(max, toTime('2026-12-04T10:00:00') + 12 * 60 * 60 * 1000);
  assert.equal(timeDomain({ sessions: [] }), null);
  // One event only: a day on each side.
  const [one, two] = timeDomain({ sessions: [{ at: '2026-12-01T09:00:00', supportLevel: 'STANDARD' }] });
  assert.equal(two - one, 2 * 24 * 60 * 60 * 1000);
});

test('every chart gets the same evenly spaced day ticks inside the axis', () => {
  const domain = timeDomain(course);
  const ticks = timeTicks(domain);
  assert.equal(ticks.length, 4);
  assert.ok(ticks.every((tick) => tick >= domain[0] && tick <= domain[1]));
  assert.deepEqual(ticks.map((tick) => new Date(tick).getHours()), [12, 12, 12, 12].slice(0, ticks.length));
  assert.deepEqual(timeTicks(null), []);
});

test('events are listed newest first, a question day at noon', () => {
  const events = courseEvents(course);
  assert.deepEqual(events.map((event) => event.kind), ['QUIZ', 'ESCALATION', 'SESSION', 'QUESTIONS', 'QUIZ', 'SESSION', 'SESSION']);
  assert.equal(events.find((event) => event.kind === 'QUESTIONS').time, toTime('2026-12-02T12:00:00'));
  assert.deepEqual(courseEvents(null), []);
});
