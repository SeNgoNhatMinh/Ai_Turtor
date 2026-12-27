/** "So với kỳ trước": the period just before the chosen one, and the change of each overview number. */
import { formatCount } from './statisticsFormat.js';
import { formatNumber, percent } from './statisticsMath.js';

const DAY_MS = 24 * 60 * 60 * 1000;
const toTime = (date) => Date.parse(`${date}T00:00:00Z`);
const toDate = (time) => new Date(time).toISOString().slice(0, 10);

/** Today as YYYY-MM-DD in local time. */
export const today = () => {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
};

/**
 * The same number of days just before the range: 01/12-31/12 gives 31/10-30/11.
 * A range without a start ("from the beginning") has no previous period; a range without an end ends today.
 */
export function previousRange(range, now = today()) {
  if (!range?.from) return null;
  const to = range.to || now;
  const start = toTime(range.from);
  const end = toTime(to);
  if (Number.isNaN(start) || Number.isNaN(end) || end < start) return null;
  const days = Math.round((end - start) / DAY_MS) + 1;
  return { from: toDate(start - days * DAY_MS), to: toDate(start - DAY_MS) };
}

/**
 * Each overview number and how to compare it: rate = difference in percentage points;
 * count = difference and relative change; number = difference with a unit.
 * better: 'up' or 'down' when one direction is the good one, null when neither is.
 * enough: below this value a rise is not called "tốt hơn" (1.2% after 0.8% is still very low use).
 */
export const OVERVIEW_METRICS = {
  students: { kind: 'count', better: null },
  adoption: { kind: 'rate', better: 'up', enough: 50 },
  returning: { kind: 'rate', better: 'up' },
  questions: { kind: 'count', better: 'up' },
  answered: { kind: 'rate', better: 'up' },
  seconds: { kind: 'number', unit: ' giây', better: 'down' },
  escalationsPer100: { kind: 'number', unit: ' / 100 câu', better: 'down' },
  stars: { kind: 'number', unit: ' sao', better: 'up' },
  pairs: { kind: 'count', better: null },
  improved: { kind: 'rate', better: 'up' },
  same: { kind: 'rate', better: null },
  declined: { kind: 'rate', better: 'down' },
};

/** The overview numbers of one /insights result (the same rules as the stat cards). */
export function overviewMetrics(insights) {
  if (!insights) return null;
  const { population = {}, ai = {}, escalations = {}, ratings = {}, progress = {} } = insights;
  return {
    students: population.studentCount ?? null,
    adoption: percent(population.activeStudentCount, population.studentCount),
    returning: percent(population.returningStudentCount, population.activeStudentCount),
    questions: population.questionCount ?? null,
    answered: percent(ai.answeredCount, ai.requestCount),
    seconds: ai.responseSeconds?.n ? ai.responseSeconds.median : null,
    escalationsPer100: population.questionCount ? ((escalations.total || 0) / population.questionCount) * 100 : null,
    stars: ratings.stars?.n ? ratings.stars.mean : null,
    pairs: progress.pairCount ?? null,
    improved: percent(progress.improved, progress.pairCount),
    same: percent(progress.same, progress.pairCount),
    declined: percent(progress.declined, progress.pairCount),
  };
}

/** A metric value written the way its card writes it. */
export function formatMetric(key, value) {
  if (value === null || value === undefined) return '-';
  const meta = OVERVIEW_METRICS[key];
  if (meta.kind === 'rate') return `${formatNumber(value)}%`;
  if (meta.kind === 'count') return formatCount(value);
  return `${formatNumber(value)}${meta.unit || ''}`;
}

/**
 * Change of one metric against the previous period:
 * { direction: 'up' | 'down' | 'same', tone: 'good' | 'bad' | 'neutral' | 'low', text } or
 * { direction: null, text } when one of the two periods has no value.
 */
export function metricChange(key, current, previous) {
  const meta = OVERVIEW_METRICS[key];
  const noCurrent = current === null || current === undefined;
  const noPrevious = previous === null || previous === undefined;
  if (noCurrent || noPrevious) {
    const text = noCurrent && noPrevious ? 'Cả hai kỳ chưa có dữ liệu' : (noCurrent ? 'Kỳ này chưa có dữ liệu' : 'Kỳ trước chưa có dữ liệu');
    return { direction: null, tone: 'neutral', text };
  }
  const diff = current - previous;
  if (Math.abs(diff) < 0.05) return { direction: 'same', tone: 'neutral', text: 'Không đổi' };
  const direction = diff > 0 ? 'up' : 'down';
  const sign = diff > 0 ? '+' : '-';
  const size = Math.abs(diff);
  let text;
  if (meta.kind === 'rate') {
    text = `${sign}${formatNumber(size)} điểm %`;
  } else if (meta.kind === 'count') {
    text = `${sign}${formatCount(size)}${previous > 0 ? ` (${sign}${formatNumber((size / previous) * 100)}%)` : ''}`;
  } else {
    text = `${sign}${formatNumber(size)}${meta.unit || ''}`;
  }
  let tone = !meta.better ? 'neutral' : (meta.better === direction ? 'good' : 'bad');
  if (tone === 'good' && meta.enough && current < meta.enough) tone = 'low';
  return { direction, tone, text };
}
