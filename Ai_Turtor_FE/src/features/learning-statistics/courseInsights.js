/** Indicators and CSV columns of the per-course table (rows from /insights). */
import { formatNumber, percent } from './statisticsMath.js';

/** Derived per-course indicators: adoption, questions per active student, AI answered rate, escalations per 100 questions. */
export function courseIndicators(row) {
  return {
    adoption: percent(row.activeStudentCount, row.studentCount),
    questionsPerActive: row.activeStudentCount ? row.questionCount / row.activeStudentCount : null,
    answered: percent(row.aiAnsweredCount, row.aiRequestCount),
    escalationsPer100: row.questionCount ? (row.escalationCount / row.questionCount) * 100 : null,
    improved: percent(row.improved, row.progressPairs),
  };
}

export const courseCsvColumns = [
  { title: 'Mã môn', value: (row) => row.courseId },
  { title: 'Tên môn', value: (row) => row.courseName },
  { title: 'Số SV', value: (row) => row.studentCount },
  { title: 'SV đã dùng gia sư AI', value: (row) => row.activeStudentCount },
  { title: 'Tỉ lệ SV đã dùng (%)', value: (row) => courseIndicators(row).adoption ?? '' },
  { title: 'Câu hỏi', value: (row) => row.questionCount },
  { title: 'Câu hỏi / SV đã dùng', value: (row) => formatNumber(courseIndicators(row).questionsPerActive) },
  { title: 'Lượt học', value: (row) => row.sessionCount },
  { title: 'Yêu cầu AI', value: (row) => row.aiRequestCount },
  { title: 'Yêu cầu AI phản hồi xong', value: (row) => row.aiAnsweredCount },
  { title: 'Tỉ lệ AI phản hồi xong (%)', value: (row) => courseIndicators(row).answered ?? '' },
  { title: 'Chuyển giảng viên', value: (row) => row.escalationCount },
  { title: 'Chuyển GV / 100 câu hỏi', value: (row) => formatNumber(courseIndicators(row).escalationsPer100) },
  { title: 'Cặp SV đủ dữ liệu mức', value: (row) => row.progressPairs },
  { title: 'Cần ít hỗ trợ hơn', value: (row) => row.improved },
  { title: 'Cần hỗ trợ nhiều hơn', value: (row) => row.declined },
];
