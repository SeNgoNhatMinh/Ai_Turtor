import { formatNumber } from './statisticsMath.js';

/** A wait in minutes as text: "dưới 1 phút", "12 phút", "2,5 giờ", "3,1 ngày". */
export function formatWait(minutes) {
  if (minutes === null || minutes === undefined || Number.isNaN(Number(minutes))) return '-';
  const value = Number(minutes);
  if (value < 1) return 'dưới 1 phút';
  if (value < 60) return `${value < 10 ? formatNumber(value) : Math.round(value)} phút`;
  if (value < 24 * 60) return `${formatNumber(value / 60)} giờ`;
  return `${formatNumber(value / (24 * 60))} ngày`;
}

/** "median (Q1 - Q3)", the usual wait and the middle half of the waits, of a Distribution of minutes; "-" when there is no reply. */
export function waitSpread(distribution) {
  if (!distribution?.n) return '-';
  return `${formatWait(distribution.median)} (${formatWait(distribution.q1)} - ${formatWait(distribution.q3)})`;
}

const fold = (value) => String(value || '').toLowerCase();

/** Teachers and waiting questions that match the search box of the Teachers tab. */
export function filterReplyTimes(data, keyword) {
  const word = fold(keyword).trim();
  const teachers = data?.teachers || [];
  const waiting = data?.waiting || [];
  if (!word) return { teachers, waiting };
  return {
    teachers: teachers.filter((row) => fold(row.name).includes(word)),
    waiting: waiting.filter((row) => [row.teacherName, row.studentName, row.courseId, row.courseName]
      .some((value) => fold(value).includes(word))),
  };
}
