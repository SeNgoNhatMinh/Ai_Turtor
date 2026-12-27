import { describe, expect, it } from 'vitest';
import { notificationKind, resolveNotificationPath } from '../../src/features/notifications/notificationModel';
import { canRemind, findSent, suggestedMessage } from '../../src/features/learning-statistics/outreach';

describe('admin messages and reminders', () => {
  it('drafts a message from the reasons, without repeating a line', () => {
    expect(suggestedMessage('Trần Bình', [
      { type: 'HIGH_SUPPORT', courseId: 'PRF192' },
      { type: 'HIGH_SUPPORT', courseId: 'PRJ301' },
      { type: 'DECLINED', courseId: 'PRF192' },
      { type: 'LOW_QUIZ', courseId: 'PRF192', quizAverage: 35.25 },
      { type: 'INACTIVE', inactiveDays: 44 },
    ])).toBe('Chào Trần Bình,\n'
      + 'Bạn đang gặp khó ở môn PRF192, PRJ301. Bạn hãy hỏi lại gia sư AI phần chưa hiểu, hoặc nhờ giảng viên giúp.\n'
      + 'Điểm quiz luyện tập đang thấp ở môn PRF192 (trung bình 35,3%). Bạn hãy xem lại phần chưa hiểu rồi làm lại quiz.\n'
      + 'Đã 44 ngày bạn chưa học với gia sư AI. Bạn hãy vào học lại nhé.');
    expect(suggestedMessage('An', [{ type: 'NEVER_USED' }])).toContain('chưa dùng gia sư AI lần nào');
    expect(suggestedMessage('', undefined)).toBe('Chào bạn,');
  });

  it('lets a question be reminded again after 24 hours', () => {
    const now = new Date('2026-12-27T10:00:00').getTime();
    expect(canRemind(null, now)).toBe(true);
    expect(canRemind({ sentAt: '2026-12-26T11:00:00' }, now)).toBe(false);
    expect(canRemind({ sentAt: '2026-12-26T10:00:00' }, now)).toBe(true);
    expect(findSent([{ targetId: 'a' }], 'b')).toBeNull();
    expect(findSent(undefined, 'b')).toBeNull();
  });

  it('has its own kinds in the bell and opens the stored link', () => {
    expect(notificationKind({ type: 'ADMIN_MESSAGE' }).label).toBe('Tin nhắn');
    expect(notificationKind({ type: 'REPLY_REMINDER' }).label).toBe('Nhắc trả lời');
    expect(resolveNotificationPath({ type: 'REPLY_REMINDER', linkPath: '/teacher/review-queue' }, 'TEACHER')).toBe('/teacher/review-queue');
  });
});
