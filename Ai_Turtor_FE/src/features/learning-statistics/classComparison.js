/** Indicators and CSV columns of the class comparison table (rows from /courses/{courseId}/classes). */
import { formatNumber, percent } from './statisticsMath.js';

export const NO_CLASS_LABEL = 'Chưa xếp lớp';

/** Students with a known support level (the share at "Hỗ trợ cao" is taken over them). */
const knownLevels = (totals) => ['HIGH_SUPPORT', 'STANDARD', 'CHALLENGE']
  .reduce((sum, key) => sum + (totals?.studentsByLevel?.[key] || 0), 0);

export function classIndicators(row) {
  const totals = row.totals || {};
  const known = knownLevels(totals);
  return {
    adoption: percent(totals.askedStudentCount, totals.studentCount),
    questionsPerActive: totals.askedStudentCount ? totals.questionCount / totals.askedStudentCount : null,
    highSupport: totals.studentsByLevel?.HIGH_SUPPORT || 0,
    knownLevels: known,
    highSupportShare: percent(totals.studentsByLevel?.HIGH_SUPPORT || 0, known),
    improved: percent(row.improved, row.progressPairs),
    declined: percent(row.declined, row.progressPairs),
  };
}

export const classCsvColumns = [
  { title: 'Lớp', value: (row) => row.classId || NO_CLASS_LABEL },
  { title: 'Học kỳ', value: (row) => row.semesterId },
  { title: 'Trạng thái', value: (row) => row.status },
  { title: 'Giảng viên', value: (row) => row.teacherName },
  { title: 'Số SV', value: (row) => row.totals?.studentCount },
  { title: 'SV đã dùng gia sư AI', value: (row) => row.totals?.askedStudentCount },
  { title: 'Tỉ lệ SV đã dùng (%)', value: (row) => classIndicators(row).adoption ?? '' },
  { title: 'Câu hỏi', value: (row) => row.totals?.questionCount },
  { title: 'Câu hỏi / SV đã dùng', value: (row) => formatNumber(classIndicators(row).questionsPerActive) },
  { title: 'Nhờ giảng viên', value: (row) => row.totals?.escalationCount },
  { title: 'SV mức Hỗ trợ cao', value: (row) => classIndicators(row).highSupport },
  { title: 'SV có mức', value: (row) => classIndicators(row).knownLevels },
  { title: 'SV đủ dữ liệu so mức', value: (row) => row.progressPairs },
  { title: 'Cần ít hỗ trợ hơn', value: (row) => row.improved },
  { title: 'Cần hỗ trợ nhiều hơn', value: (row) => row.declined },
  { title: 'SV đã làm quiz', value: (row) => row.quizStudentCount },
  { title: 'Bài quiz đã nộp', value: (row) => row.quizAttemptCount },
  { title: 'Điểm quiz trung bình (%)', value: (row) => row.quizAverage ?? '' },
  { title: 'Bài quiz dưới 50%', value: (row) => row.quizLowCount },
];
