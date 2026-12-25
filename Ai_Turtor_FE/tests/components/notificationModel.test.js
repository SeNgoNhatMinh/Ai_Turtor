import { describe, expect, it } from 'vitest';
import {
  formatRelativeTime,
  groupNotificationsByDay,
  notificationFromRealtimeEvent,
  notificationKind,
  resolveNotificationPath,
  supportLevelChange,
  upsertNotification,
} from '../../src/features/notifications/notificationModel';

describe('shared notifications model', () => {
  it('builds a stored notification from the teacher reply event', () => {
    const notification = notificationFromRealtimeEvent({
      type: 'SUPPORT_ESCALATION_ANSWERED',
      entityId: 'escalation-1',
      data: {
        notificationId: 'notice-1',
        studentId: 'student-1',
        title: 'Cô Lan đã phản hồi yêu cầu hỗ trợ',
        body: 'JDK khác JRE ở điểm nào?',
        questionEscalationId: 'escalation-1',
        createdAt: '2026-11-01T00:40:00',
      },
    });

    expect(notification).toMatchObject({
      id: 'notice-1',
      title: 'Cô Lan đã phản hồi yêu cầu hỗ trợ',
      body: 'JDK khác JRE ở điểm nào?',
      questionEscalationId: 'escalation-1',
      unread: true,
    });
  });

  it('ignores support events that are not a stored reply', () => {
    expect(notificationFromRealtimeEvent({
      type: 'SUPPORT_ESCALATION_CREATED',
      data: { questionEscalationId: 'escalation-1' },
    })).toBeNull();
    expect(notificationFromRealtimeEvent({
      type: 'SUPPORT_ESCALATION_ANSWERED',
      data: { questionEscalationId: 'escalation-1' },
    })).toBeNull();
  });

  it('resolves role-specific paths from notification type', () => {
    expect(resolveNotificationPath({
      type: 'SUPPORT_REQUEST',
      linkPath: '/teacher/review-queue',
    }, 'TEACHER')).toBe('/teacher/review-queue');
    expect(resolveNotificationPath({ type: 'KNOWLEDGE_REVIEW' }, 'SENIOR_MENTOR')).toBe('/senior/review');
    expect(resolveNotificationPath({ type: 'GOLD_QA_REVIEW', courseId: 'PRJ301' }, 'SENIOR_MENTOR'))
      .toBe('/senior/v2?tab=review&courseId=PRJ301');
    expect(resolveNotificationPath({ type: 'SUPPORT_REQUEST' }, 'ADMIN')).toBe('/admin/users/escalations');
  });

  it('puts a new reply at the top and counts it unread once', () => {
    const current = {
      notifications: [{ id: 'older', title: 'Cũ', body: '', unread: false, readAt: '2026-10-01T00:00:00' }],
      unreadCount: 0,
    };
    const next = upsertNotification(current, {
      id: 'notice-1',
      title: 'Mới',
      body: 'Câu hỏi',
      unread: true,
    });

    expect(next.notifications.map((item) => item.id)).toEqual(['notice-1', 'older']);
    expect(next.unreadCount).toBe(1);
    expect(upsertNotification(next, next.notifications[0])).toBe(next);
  });

  it('reads the support-level change the AI announced to the teacher', () => {
    const applied = {
      type: 'SUPPORT_LEVEL',
      title: 'AI đã chuyển Lan Anh sang mức Hỗ trợ cao',
      body: 'Tiêu chuẩn → Hỗ trợ cao · Sai liên tiếp, đúng 0/2 câu kiểm tra gần nhất. '
        + 'Đã áp dụng ngay; bạn có thể giữ, sửa hoặc hoàn tác.',
    };

    expect(supportLevelChange(applied)).toMatchObject({
      from: 'Tiêu chuẩn',
      to: 'Hỗ trợ cao',
      fromTone: 'standard',
      toTone: 'high',
      applied: true,
    });
    expect(supportLevelChange(applied).detail).toMatch(/^Sai liên tiếp/);
    expect(supportLevelChange({
      type: 'SUPPORT_LEVEL',
      title: 'AI đề xuất chuyển Lan Anh sang mức Tiêu chuẩn',
      body: 'Hỗ trợ cao → Tiêu chuẩn. Chờ bạn duyệt trước khi áp dụng.',
    })).toMatchObject({ applied: false, detail: 'Chờ bạn duyệt trước khi áp dụng.' });
    expect(supportLevelChange({ type: 'SUPPORT_REPLY', body: 'Tiêu chuẩn → Hỗ trợ cao' })).toBeNull();
    expect(notificationKind(applied).key).toBe('support-level');
    expect(notificationKind({ type: 'UNKNOWN' }).key).toBe('general');
  });

  it('opens the student a support-level notification is about', () => {
    expect(resolveNotificationPath({
      type: 'SUPPORT_LEVEL',
      linkPath: '/teacher/ai-tutoring?focus=support&courseId=PRJ301&classId=SE1832&studentId=student-1',
    }, 'TEACHER')).toBe('/teacher/ai-tutoring?focus=support&courseId=PRJ301&classId=SE1832&studentId=student-1');
    expect(resolveNotificationPath({ type: 'SUPPORT_LEVEL' }, 'TEACHER')).toBe('/teacher/ai-tutoring');
  });

  it('writes short relative times and groups by day', () => {
    const now = new Date('2026-12-25T10:00:00').getTime();

    expect(formatRelativeTime('2026-12-25T09:59:40', now)).toBe('Vừa xong');
    expect(formatRelativeTime('2026-12-25T09:30:00', now)).toBe('30 phút trước');
    expect(formatRelativeTime('2026-12-25T01:00:00', now)).toBe('9 giờ trước');
    expect(formatRelativeTime('2026-12-24T08:15:00', now)).toBe('Hôm qua, 08:15');
    expect(formatRelativeTime('2026-12-21T08:15:00', now)).toBe('4 ngày trước');
    expect(formatRelativeTime('', now)).toBe('');
    expect(groupNotificationsByDay([
      { id: 'a', createdAt: '2026-12-25T09:00:00' },
      { id: 'b', createdAt: '2026-12-24T23:00:00' },
      { id: 'c', createdAt: '2026-12-01T00:00:00' },
      { id: 'd' },
    ], now).map((group) => [group.label, group.items.map((item) => item.id)])).toEqual([
      ['Hôm nay', ['a']],
      ['Hôm qua', ['b']],
      ['Trước đó', ['c', 'd']],
    ]);
  });
});
