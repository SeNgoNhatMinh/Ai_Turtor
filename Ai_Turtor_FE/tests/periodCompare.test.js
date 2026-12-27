import test from 'node:test';
import assert from 'node:assert/strict';
import {
  formatMetric, metricChange, overviewMetrics, previousRange,
} from '../src/features/learning-statistics/periodCompare.js';
import { classIndicators } from '../src/features/learning-statistics/classComparison.js';

test('the previous period has the same number of days just before the range', () => {
  assert.deepEqual(previousRange({ from: '2026-12-01', to: '2026-12-31' }), { from: '2026-10-31', to: '2026-11-30' });
  assert.deepEqual(previousRange({ from: '2026-12-10', to: '2026-12-10' }), { from: '2026-12-09', to: '2026-12-09' });
  // Without an end the range ends today.
  assert.deepEqual(previousRange({ from: '2026-12-15', to: '' }, '2026-12-21'), { from: '2026-12-08', to: '2026-12-14' });
  // "From the beginning" has nothing before it.
  assert.equal(previousRange({ from: '', to: '2026-12-31' }), null);
  assert.equal(previousRange({ from: '', to: '' }), null);
  assert.equal(previousRange({ from: '2026-12-31', to: '2026-12-01' }), null);
});

test('rates change in percentage points, counts with their relative change', () => {
  assert.deepEqual(metricChange('adoption', 60, 55), { direction: 'up', tone: 'good', text: '+5 điểm %' });
  // Use under 50% is never called better, only "low"; a fall stays bad.
  assert.deepEqual(metricChange('adoption', 1.2, 0.8), { direction: 'up', tone: 'low', text: '+0,4 điểm %' });
  assert.equal(metricChange('adoption', 0.8, 1.2).tone, 'bad');
  assert.deepEqual(metricChange('declined', 20, 10), { direction: 'up', tone: 'bad', text: '+10 điểm %' });
  assert.deepEqual(metricChange('questions', 90, 120), { direction: 'down', tone: 'bad', text: '-30 (-25%)' });
  assert.deepEqual(metricChange('students', 40, 0), { direction: 'up', tone: 'neutral', text: '+40' });
  assert.deepEqual(metricChange('seconds', 8, 9.5), { direction: 'down', tone: 'good', text: '-1,5 giây' });
  assert.deepEqual(metricChange('stars', 4.2, 4.2), { direction: 'same', tone: 'neutral', text: 'Không đổi' });
  assert.deepEqual(metricChange('answered', 90, null), { direction: null, tone: 'neutral', text: 'Kỳ trước chưa có dữ liệu' });
  assert.equal(metricChange('improved', null, 50).text, 'Kỳ này chưa có dữ liệu');
  assert.equal(metricChange('stars', null, undefined).text, 'Cả hai kỳ chưa có dữ liệu');
  assert.equal(formatMetric('escalationsPer100', 4.17), '4,2 / 100 câu');
  assert.equal(formatMetric('adoption', null), '-');
});

test('overview metrics follow the stat cards', () => {
  const metrics = overviewMetrics({
    population: { studentCount: 40, activeStudentCount: 10, returningStudentCount: 4, questionCount: 120 },
    ai: { requestCount: 100, answeredCount: 90, responseSeconds: { n: 90, median: 8 } },
    escalations: { total: 5 },
    ratings: { stars: { n: 0 } },
    progress: { pairCount: 6, improved: 3, same: 2, declined: 1 },
  });
  assert.equal(metrics.adoption, 25);
  assert.equal(metrics.returning, 40);
  assert.equal(metrics.answered, 90);
  assert.equal(metrics.seconds, 8);
  assert.equal(Math.round(metrics.escalationsPer100 * 100) / 100, 4.17);
  assert.equal(metrics.stars, null);
  assert.equal(metrics.improved, 50);
  assert.equal(metrics.declined, 16.7);
});

test('class indicators take the high-support share over students with a known level', () => {
  const row = {
    totals: {
      studentCount: 10, askedStudentCount: 4, questionCount: 18,
      studentsByLevel: { HIGH_SUPPORT: 1, STANDARD: 2, CHALLENGE: 1, UNKNOWN: 3 },
    },
    progressPairs: 4, improved: 1, declined: 2,
  };
  const indicators = classIndicators(row);
  assert.equal(indicators.adoption, 40);
  assert.equal(indicators.questionsPerActive, 4.5);
  assert.equal(indicators.knownLevels, 4);
  assert.equal(indicators.highSupportShare, 25);
  assert.equal(indicators.improved, 25);
  assert.equal(indicators.declined, 50);
  assert.equal(classIndicators({ totals: { studentCount: 0 }, progressPairs: 0 }).highSupportShare, null);
});
