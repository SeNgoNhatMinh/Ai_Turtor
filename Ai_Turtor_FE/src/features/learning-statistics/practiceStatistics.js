// Shared helpers for the quiz practice and attention panels (kept out of the .jsx files for fast refresh).
import { formatDateTime, levelLabel } from './statisticsFormat.js';
import { formatNumber } from './statisticsMath.js';

const WEEK_MS = 7 * 24 * 60 * 60 * 1000;
export const LOW_QUIZ_PERCENT = 50;

/** Every week from the first to the last one with a quiz, so weeks without quizzes show as 0. */
export function weeklyPoints(weeks = []) {
  if (!weeks.length) return [];
  const byDate = new Map(weeks.map((week) => [String(week.date).slice(0, 10), week]));
  const first = Date.parse(`${String(weeks[0].date).slice(0, 10)}T00:00:00Z`);
  const last = Date.parse(`${String(weeks[weeks.length - 1].date).slice(0, 10)}T00:00:00Z`);
  const points = [];
  for (let time = first; time <= last; time += WEEK_MS) {
    const date = new Date(time).toISOString().slice(0, 10);
    const week = byDate.get(date);
    points.push({ date, attempts: week?.attemptCount || 0, average: week?.averagePercent ?? null });
  }
  return points;
}

/** Course rows for the table and the CSV export. */
export const quizCourseCsv = [
  { title: 'Mã môn', value: (row) => row.courseId },
  { title: 'Tên môn', value: (row) => row.courseName },
  { title: 'SV đã làm quiz', value: (row) => row.studentCount },
  { title: 'Bài đã nộp', value: (row) => row.attemptCount },
  { title: 'Bài bỏ dở', value: (row) => row.unfinishedCount },
  { title: 'Điểm trung bình (%)', value: (row) => row.averagePercent ?? '' },
  { title: `Bài dưới ${LOW_QUIZ_PERCENT}%`, value: (row) => row.lowCount },
];

export const fold = (value) => String(value || '').normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd')
  .replace(/Đ/g, 'D').toLowerCase();

/** Label, colour and one-line rule of each reason; the rule uses the thresholds the API sent. */
export const ATTENTION_REASONS = {
  HIGH_SUPPORT: {
    label: 'Hỗ trợ cao',
    color: 'volcano',
    rule: () => 'Lượt học gần nhất trong kỳ của môn đang ở mức Hỗ trợ cao.',
  },
  DECLINED: {
    label: 'Học kém đi',
    color: 'orange',
    rule: () => 'Mức hỗ trợ của môn tăng lên giữa lượt học đầu và lượt học gần nhất trong kỳ (cần nhiều hỗ trợ hơn).',
  },
  LOW_QUIZ: {
    label: 'Điểm quiz thấp',
    color: 'gold',
    rule: (data) => `Điểm quiz trung bình của môn dưới ${formatNumber(data?.lowQuizPercent ?? 50, 0)}%, tính trên từ ${data?.minQuizCount ?? 2} bài trở lên trong kỳ.`,
  },
  INACTIVE: {
    label: 'Lâu không học',
    color: 'default',
    rule: (data) => `Đã từng học nhưng ${data?.inactiveDays ?? 14} ngày gần đây (tính đến hôm nay) không hỏi AI, không học, không làm quiz.`,
  },
  NEVER_USED: {
    label: 'Chưa dùng AI',
    color: 'blue',
    rule: () => 'Có ghi danh môn học nhưng từ trước đến nay chưa hỏi AI, chưa học, chưa làm quiz lần nào.',
  },
};

export const isNeverUsed = (row) => row.reasons.some((reason) => reason.type === 'NEVER_USED');

/** Students who have learned and need a look; the usually long "Chưa dùng AI" list is kept apart. */
export const studentsToLookAt = (students = []) => students.filter((row) => !isNeverUsed(row));

/** "PRF192: Tiêu chuẩn → Hỗ trợ cao" and the like. */
export function reasonText(reason) {
  const course = reason.courseId ? `${reason.courseId}: ` : '';
  switch (reason.type) {
    case 'HIGH_SUPPORT':
      return `${course}lượt học gần nhất`;
    case 'DECLINED':
      return `${course}${levelLabel(reason.fromLevel)} → ${levelLabel(reason.toLevel)}`;
    case 'LOW_QUIZ':
      return `${course}quiz TB ${formatNumber(reason.quizAverage)}% (${reason.quizCount} bài)`;
    case 'INACTIVE':
      return `${reason.inactiveDays} ngày`;
    case 'NEVER_USED':
      return '';
    default:
      return `${course}${reason.type}`;
  }
}

/** "Học kém đi: PRF192: ..."; only the label when a reason has no more to say. */
const reasonLabel = (reason) => [ATTENTION_REASONS[reason.type]?.label || reason.type, reasonText(reason)].filter(Boolean).join(': ');

export const attentionCsv = [
  { title: 'Mã SV', value: (row) => row.studentCode },
  { title: 'Họ tên', value: (row) => row.studentName },
  { title: 'Email', value: (row) => row.email },
  { title: 'Lớp', value: (row) => (row.classes || []).join('; ') },
  { title: 'Lý do', value: (row) => row.reasons.map(reasonLabel).join('; ') },
  { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
];
