/** Points and events of one course of a student (rows from /students/{studentId}/timeline). */

/** Higher = needs less support, so "up" on the chart reads as better. */
export const LEVEL_RANK = { HIGH_SUPPORT: 1, STANDARD: 2, CHALLENGE: 3 };
export const RANK_LABEL = { 1: 'Hỗ trợ cao', 2: 'Tiêu chuẩn', 3: 'Thử thách' };

export const TREND_TEXT = {
  IMPROVED: 'Cần ít hỗ trợ hơn',
  SAME: 'Giữ nguyên mức',
  DECLINED: 'Cần hỗ trợ nhiều hơn',
};

const DAY_MS = 24 * 60 * 60 * 1000;

/** API times have no zone (server local time); a date alone is read as noon of that day. */
export const toTime = (value) => {
  const text = String(value || '');
  return Date.parse(text.length === 10 ? `${text}T12:00:00` : text);
};

const two = (value) => String(value).padStart(2, '0');
export const dayMonth = (time) => {
  const date = new Date(time);
  return `${two(date.getDate())}/${two(date.getMonth() + 1)}`;
};
export const dateTimeText = (time) => {
  const date = new Date(time);
  return `${two(date.getHours())}:${two(date.getMinutes())} ${two(date.getDate())}/${two(date.getMonth() + 1)}/${date.getFullYear()}`;
};

export const levelPoints = (course) => (course?.sessions || [])
  .filter((session) => LEVEL_RANK[session.supportLevel])
  .map((session) => ({ time: toTime(session.at), rank: LEVEL_RANK[session.supportLevel] }));

export const quizPoints = (course) => (course?.quizzes || [])
  .filter((quiz) => quiz.percent !== null && quiz.percent !== undefined)
  .map((quiz) => ({ time: toTime(quiz.at), percent: quiz.percent }));

export const questionBars = (course) => (course?.questionDays || [])
  .map((day) => ({ time: toTime(day.date), count: day.count }));

/** One time axis for every chart of the course, so the charts line up; half a day of margin. */
export function timeDomain(course) {
  const times = [
    ...(course?.sessions || []).map((item) => toTime(item.at)),
    ...(course?.quizzes || []).map((item) => toTime(item.at)),
    ...(course?.questionDays || []).map((item) => toTime(item.date)),
    ...(course?.escalations || []).map((item) => toTime(item.at)),
  ].filter((time) => !Number.isNaN(time));
  if (!times.length) return null;
  const min = Math.min(...times);
  const max = Math.max(...times);
  const pad = max === min ? DAY_MS : DAY_MS / 2;
  return [min - pad, max + pad];
}

/** The same evenly spaced date ticks on every chart of the course (noon of each tick day). */
export function timeTicks(domain, count = 5) {
  if (!domain) return [];
  const [min, max] = domain;
  const step = (max - min) / (count - 1);
  const days = new Set();
  const ticks = [];
  for (let index = 0; index < count; index += 1) {
    const time = min + step * index;
    const day = new Date(time);
    day.setHours(12, 0, 0, 0);
    const value = day.getTime();
    const key = day.toDateString();
    if (value >= min && value <= max && !days.has(key)) {
      days.add(key);
      ticks.push(value);
    }
  }
  return ticks;
}

/** Every event of the course, newest first, for the table under the charts. */
export function courseEvents(course) {
  if (!course) return [];
  const events = [
    ...(course.sessions || []).map((item, index) => ({ key: `s${index}`, time: toTime(item.at), kind: 'SESSION', level: item.supportLevel })),
    ...(course.quizzes || []).map((item, index) => ({ key: `q${index}`, time: toTime(item.at), kind: 'QUIZ', percent: item.percent })),
    ...(course.questionDays || []).map((item, index) => ({ key: `d${index}`, time: toTime(item.date), kind: 'QUESTIONS', count: item.count, dateOnly: true })),
    ...(course.escalations || []).map((item, index) => ({
      key: `e${index}`, time: toTime(item.at), kind: 'ESCALATION', status: item.status, teacherName: item.teacherName,
    })),
  ];
  return events.sort((left, right) => right.time - left.time);
}
