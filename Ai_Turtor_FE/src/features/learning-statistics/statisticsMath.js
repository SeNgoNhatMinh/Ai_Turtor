/** Small statistics helpers for the learning statistics page (no chart code here). */

const NUMBER = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 });
const NUMBER_2 = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 });

/** Below this sample size a rate is shown with a "read with care" note. */
export const SMALL_SAMPLE = 30;

export const formatNumber = (value, digits = 1) => {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '-';
  return (digits === 2 ? NUMBER_2 : NUMBER).format(Number(value));
};

export const formatPercent = (value) => (value === null || value === undefined ? '-' : `${formatNumber(value)}%`);

/** k / n in percent with one decimal; null when n is 0. */
export function percent(k, n) {
  if (!n) return null;
  return Math.round((Number(k) / Number(n)) * 1000) / 10;
}

/**
 * Proportion with its 95% Wilson score interval, in percent. Wilson stays inside 0-100%
 * and behaves well for small n and for rates near 0 or 100%.
 */
export function wilson(k, n, z = 1.96) {
  if (!n) return { rate: null, low: null, high: null, k: Number(k) || 0, n: 0 };
  const p = k / n;
  const z2 = z * z;
  const centre = (p + z2 / (2 * n)) / (1 + z2 / n);
  const half = (z * Math.sqrt((p * (1 - p)) / n + z2 / (4 * n * n))) / (1 + z2 / n);
  const round = (value) => Math.round(value * 1000) / 10;
  return { rate: round(p), low: round(Math.max(0, centre - half)), high: round(Math.min(1, centre + half)), k, n };
}

/** "Khoảng tin cậy 95%: a-b%" text for a Wilson result. */
export function formatInterval(result) {
  if (!result || result.rate === null) return 'Chưa có dữ liệu';
  return `Khoảng tin cậy 95%: ${formatNumber(result.low)}-${formatNumber(result.high)}%`;
}

/** "10 / 40 sinh viên": the two counts behind a rate, in plain words. */
export function formatShare(result, unit) {
  if (!result || result.rate === null) return 'Chưa có dữ liệu';
  return `${formatNumber(result.k)} / ${formatNumber(result.n)} ${unit}`;
}

/** "mean ± sd" of a Distribution from the API. */
export function meanSd(distribution, digits = 1) {
  if (!distribution?.n) return '-';
  const mean = formatNumber(distribution.mean, digits);
  return distribution.sd === null || distribution.sd === undefined ? mean : `${mean} ± ${formatNumber(distribution.sd, digits)}`;
}

/** "median [q1-q3]" of a Distribution from the API. */
export function medianIqr(distribution, digits = 1) {
  if (!distribution?.n) return '-';
  return `${formatNumber(distribution.median, digits)} [${formatNumber(distribution.q1, digits)}-${formatNumber(distribution.q3, digits)}]`;
}

export function minMax(distribution, digits = 1) {
  if (!distribution?.n) return '-';
  return `${formatNumber(distribution.min, digits)}-${formatNumber(distribution.max, digits)}`;
}

const DAY_MS = 24 * 60 * 60 * 1000;
const toUtc = (text) => {
  const [year, month, day] = String(text).slice(0, 10).split('-').map(Number);
  return Date.UTC(year, month - 1, day);
};
const toIso = (time) => new Date(time).toISOString().slice(0, 10);
const mondayOf = (time) => {
  const weekday = (new Date(time).getUTCDay() + 6) % 7;
  return time - weekday * DAY_MS;
};

/** Days that a time series spans: the date filter when set, else the first to the last data point. */
function spanOf(points, range) {
  const first = range?.from || points[0]?.date;
  const last = range?.to || points[points.length - 1]?.date;
  if (!first || !last) return null;
  return { start: toUtc(first), end: toUtc(last) };
}

/**
 * The time series to plot: by day for up to 45 days, else by ISO week. Missing days or weeks
 * are filled with zeros so the time axis stays even (an empty day is a real zero, not a gap).
 */
export function timeSeries(insights, range) {
  const daily = insights?.daily || [];
  const span = spanOf(daily, range);
  if (!span) return { grain: 'day', points: [] };
  const days = Math.round((span.end - span.start) / DAY_MS) + 1;
  const grain = days <= 45 ? 'day' : 'week';
  const source = grain === 'day' ? daily : insights?.weekly || [];
  const byDate = new Map(source.map((point) => [String(point.date).slice(0, 10), point]));
  const start = grain === 'day' ? span.start : mondayOf(span.start);
  const step = grain === 'day' ? DAY_MS : 7 * DAY_MS;
  const points = [];
  for (let time = start; time <= span.end; time += step) {
    const date = toIso(time);
    const point = byDate.get(date) || {};
    const aiRequests = point.aiRequests || 0;
    const aiAnswered = point.aiAnswered || 0;
    points.push({
      date,
      questions: point.questions || 0,
      activeStudents: point.activeStudents || 0,
      sessions: point.sessions || 0,
      aiRequests,
      aiAnswered,
      escalations: point.escalations || 0,
      answeredRate: aiRequests ? percent(aiAnswered, aiRequests) : null,
    });
  }
  return { grain, points };
}

/** dd/MM label of an ISO date (for chart axes). */
export const shortDate = (iso) => {
  const [, month, day] = String(iso).slice(0, 10).split('-');
  return `${day}/${month}`;
};

export const longDate = (iso) => {
  const [year, month, day] = String(iso).slice(0, 10).split('-');
  return `${day}/${month}/${year}`;
};
