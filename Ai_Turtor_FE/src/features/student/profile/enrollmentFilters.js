/** Rows and filters of the enrolled course table on the student profile page. */

const ENROLLMENT_STATUS_LABELS = {
  ACTIVE: 'Đang học',
  COMPLETED: 'Đã hoàn thành',
};

export const EMPTY_FILTERS = { search: '', status: '', from: '', to: '', rate: '' };

// Correct rate = correct / answered understanding-check questions of the course.
export const RATE_FILTERS = [
  { key: 'low', label: 'Dưới 50%', match: (rate) => rate !== null && rate < 50 },
  { key: 'medium', label: 'Từ 50% đến dưới 70%', match: (rate) => rate !== null && rate >= 50 && rate < 70 },
  { key: 'high', label: 'Từ 70% trở lên', match: (rate) => rate !== null && rate >= 70 },
  { key: 'none', label: 'Chưa trả lời câu nào', match: (rate) => rate === null },
];

export const statusLabel = (status) => ENROLLMENT_STATUS_LABELS[status] || status || '';

/** Enrollment + the student's own numbers in that course; progress is undefined until loaded. */
export function buildEnrollmentRows(enrollments, courseProgress) {
  const progressByCourse = new Map((courseProgress || []).map((item) => [item.courseId, item]));
  return enrollments.map((item) => {
    const progress = progressByCourse.get(item.courseId);
    return {
      key: item.id || `${item.courseId}-${item.classId}`,
      courseId: item.courseId || '',
      // Enrollment rows are stored without a course name; the progress API has it.
      courseName: item.courseName || progress?.courseName || '',
      className: item.className || item.classId || '',
      status: item.status || '',
      enrolledAt: item.enrolledAt || item.createdAt || '',
      questionCount: progress?.questionCount ?? 0,
      answeredCount: progress?.answeredCount ?? 0,
      correctCount: progress?.correctCount ?? 0,
      correctRate: progress?.correctRate ?? null,
    };
  });
}

/** Lower case without Vietnamese accents, so "lap trinh" finds "Lập trình". */
const searchable = (value) => String(value || '')
  .toLowerCase()
  .normalize('NFD')
  .replace(/\p{M}/gu, '')
  .replace(/đ/g, 'd');

export function filterEnrollments(rows, { search, status, from, to, rate }) {
  const words = searchable(search).trim();
  const rateFilter = RATE_FILTERS.find((item) => item.key === rate);
  return rows.filter((row) => {
    // The server sends local time, so the first 10 characters are the calendar date.
    const date = String(row.enrolledAt).slice(0, 10);
    return (!words || searchable(`${row.courseId} ${row.courseName} ${row.className}`).includes(words))
      && (!status || row.status === status)
      && (!from || (date && date >= from))
      && (!to || (date && date <= to))
      && (!rateFilter || rateFilter.match(row.correctRate));
  });
}
