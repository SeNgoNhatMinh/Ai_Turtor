import { useQuery } from '@tanstack/react-query';
import { outreachApi } from '../../services/adminManagementApi';
import { formatNumber } from './statisticsMath';
import { formatDateTime } from './statisticsFormat';

export const OUTREACH_KEY = ['admin', 'outreach'];
export const MESSAGE_MAX = 500;
const REMIND_AGAIN_MS = 24 * 60 * 60 * 1000;

/** Latest message per student and latest reminder per question. The page works without it. */
export function useOutreach() {
  return useQuery({
    queryKey: OUTREACH_KEY,
    queryFn: ({ signal }) => outreachApi.overview({ signal }),
    staleTime: 30_000,
    retry: false,
  });
}

export const findSent = (list, targetId) => (list || []).find((item) => item.targetId === targetId) || null;

/** "27/12/2026 10:00, đã xem" */
export const sentText = (sent) => `${formatDateTime(sent.sentAt)}, ${sent.readAt ? 'đã xem' : 'chưa xem'}`;

export function canRemind(sent, now = Date.now()) {
  return !sent || now - new Date(sent.sentAt).getTime() >= REMIND_AGAIN_MS;
}

/** A first draft from the reasons the student is on the list; the admin can change every word. */
export function suggestedMessage(name, reasons = []) {
  const of = (...types) => reasons.filter((reason) => types.includes(reason.type));
  const lines = [`Chào ${name || 'bạn'},`];
  const hard = [...new Set(of('HIGH_SUPPORT', 'DECLINED').map((reason) => reason.courseId).filter(Boolean))].slice(0, 5);
  if (hard.length) {
    lines.push(`Bạn đang gặp khó ở môn ${hard.join(', ')}. Bạn hãy hỏi lại gia sư AI phần chưa hiểu, hoặc nhờ giảng viên giúp.`);
  }
  const quizzes = of('LOW_QUIZ').slice(0, 3).map((reason) => `${reason.courseId} (trung bình ${formatNumber(reason.quizAverage)}%)`);
  if (quizzes.length) {
    lines.push(`Điểm quiz luyện tập đang thấp ở môn ${quizzes.join(', ')}. Bạn hãy xem lại phần chưa hiểu rồi làm lại quiz.`);
  }
  const [inactive] = of('INACTIVE');
  if (inactive) lines.push(`Đã ${inactive.inactiveDays} ngày bạn chưa học với gia sư AI. Bạn hãy vào học lại nhé.`);
  if (of('NEVER_USED').length) lines.push('Bạn chưa dùng gia sư AI lần nào. Bạn hãy vào thử và hỏi một câu trong bài đang học.');
  return lines.join('\n').slice(0, MESSAGE_MAX);
}
