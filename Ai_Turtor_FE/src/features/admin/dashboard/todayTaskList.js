/** "Việc cần làm hôm nay" on the admin home page: which jobs are open and what each line says. */
import { formatWait } from '../../learning-statistics/replyTimes.js';
import { studentsToLookAt } from '../../learning-statistics/practiceStatistics.js';
import { formatCount } from '../../learning-statistics/statisticsFormat.js';

const NAMED_CLASSES = 3;

function classNames(classes) {
  const named = classes.slice(0, NAMED_CLASSES).map((row) => `${row.courseId}/${row.classId}`).join(', ');
  const rest = classes.length - NAMED_CLASSES;
  return rest > 0 ? `${named} và ${formatCount(rest)} lớp khác` : named;
}

/**
 * The open jobs, most urgent first; a job with nothing to do is left out. A part of the data that is not
 * loaded (undefined) gives no line, so one failed request does not hide the others.
 */
export function todayTasks({ replyTimes, unusedClasses, attention }) {
  const summary = replyTimes?.summary || {};
  const toLookAt = studentsToLookAt(attention?.students).length;
  const neverUsed = attention?.counts?.NEVER_USED || 0;
  const tasks = [];
  if (summary.overdue > 0) {
    tasks.push({
      key: 'overdue',
      urgent: true,
      count: summary.overdue,
      title: 'câu hỏi đã giao giảng viên hơn 1 ngày mà chưa có trả lời',
      detail: `Câu chờ lâu nhất: ${formatWait(replyTimes.waiting?.[0]?.waitedMinutes)}. Nên nhắc giảng viên.`,
      action: 'Xem câu đang chờ',
      to: '/admin/learning-statistics?tab=teachers',
    });
  }
  if (summary.notPicked > 0) {
    tasks.push({
      key: 'not-picked',
      count: summary.notPicked,
      title: 'câu hỏi sinh viên chưa chọn giảng viên',
      detail: `Câu cũ nhất: ${formatWait(summary.oldestNotPickedMinutes)} trước. Giảng viên chưa nhận được các câu này.`,
      action: 'Xem yêu cầu',
      to: '/admin/users/escalations?stage=waiting',
    });
  }
  if (toLookAt > 0) {
    tasks.push({
      key: 'attention',
      count: toLookAt,
      title: 'sinh viên đã học cần được để ý',
      detail: 'Cần hỗ trợ cao, học kém đi, điểm quiz thấp hoặc lâu không học.',
      action: 'Xem sinh viên',
      to: '/admin/learning-statistics?tab=attention',
    });
  }
  if (unusedClasses?.length > 0) {
    tasks.push({
      key: 'unused-classes',
      count: unusedClasses.length,
      title: 'lớp chưa có sinh viên nào hỏi gia sư AI',
      detail: classNames(unusedClasses),
      action: 'Xem lớp',
      to: '/admin/learning-statistics?tab=courses',
    });
  }
  if (neverUsed > 0) {
    tasks.push({
      key: 'never-used',
      count: neverUsed,
      title: 'sinh viên có ghi danh nhưng chưa dùng gia sư AI lần nào',
      detail: 'Có thể lọc theo lớp để nhờ giảng viên nhắc.',
      action: 'Xem danh sách',
      to: '/admin/learning-statistics?tab=attention&reason=NEVER_USED',
    });
  }
  return tasks;
}
