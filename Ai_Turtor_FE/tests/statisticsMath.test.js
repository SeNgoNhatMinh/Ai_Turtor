import test from 'node:test';
import assert from 'node:assert/strict';
import {
  medianIqr, meanSd, percent, timeSeries, wilson,
} from '../src/features/learning-statistics/statisticsMath.js';
import { courseIndicators } from '../src/features/learning-statistics/courseInsights.js';

test('wilson gives the 95% score interval in percent and stays inside 0-100', () => {
  const half = wilson(50, 100);
  assert.equal(half.rate, 50);
  assert.equal(half.low, 40.4);
  assert.equal(half.high, 59.6);

  const none = wilson(0, 10);
  assert.equal(none.rate, 0);
  assert.equal(none.low, 0);
  assert.equal(none.high, 27.8);

  assert.equal(wilson(3, 0).rate, null);
});

test('percent rounds to one decimal and is null without a denominator', () => {
  assert.equal(percent(1, 3), 33.3);
  assert.equal(percent(5, 0), null);
});

test('mean ± sd and median [q1-q3] use the API distribution', () => {
  const distribution = { n: 4, mean: 2.5, sd: 1.29, median: 2.5, q1: 1.75, q3: 3.25 };
  assert.equal(meanSd(distribution), '2,5 ± 1,3');
  assert.equal(medianIqr(distribution), '2,5 [1,8-3,3]');
  assert.equal(meanSd({ n: 0 }), '-');
  assert.equal(meanSd({ n: 1, mean: 4, sd: null }), '4');
});

test('time series fills empty days with zeros and leaves the answered rate empty', () => {
  const insights = {
    daily: [
      { date: '2026-12-01', questions: 2, activeStudents: 1, aiRequests: 4, aiAnswered: 3 },
      { date: '2026-12-03', questions: 1, activeStudents: 1, aiRequests: 0, aiAnswered: 0 },
    ],
    weekly: [],
  };
  const { grain, points } = timeSeries(insights, { from: '', to: '' });
  assert.equal(grain, 'day');
  assert.deepEqual(points.map((point) => point.date), ['2026-12-01', '2026-12-02', '2026-12-03']);
  assert.equal(points[0].answeredRate, 75);
  assert.equal(points[1].questions, 0);
  assert.equal(points[2].answeredRate, null);
});

test('time series switches to weeks for spans over 45 days', () => {
  const insights = {
    daily: [{ date: '2026-09-02' }, { date: '2026-12-01' }],
    weekly: [{ date: '2026-08-31', questions: 5, activeStudents: 2 }, { date: '2026-11-30', questions: 1 }],
  };
  const { grain, points } = timeSeries(insights, { from: '', to: '' });
  assert.equal(grain, 'week');
  assert.equal(points[0].date, '2026-08-31');
  assert.equal(points[0].questions, 5);
  assert.equal(points[points.length - 1].date, '2026-11-30');
  assert.equal(points.length, 14);
});

test('course indicators', () => {
  const row = {
    studentCount: 40, activeStudentCount: 4, questionCount: 50, aiRequestCount: 20, aiAnsweredCount: 18,
    escalationCount: 5, progressPairs: 2, improved: 1,
  };
  assert.deepEqual(courseIndicators(row), {
    adoption: 10, questionsPerActive: 12.5, answered: 90, escalationsPer100: 10, improved: 50,
  });
});
