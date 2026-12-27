export function normalizeNotification(item) {
  const readAt = item?.readAt || null;
  return {
    id: item?.id || item?.notificationId || '',
    type: item?.type || '',
    title: item?.title || 'Thông báo mới',
    body: item?.body || '',
    questionEscalationId: item?.questionEscalationId || '',
    courseId: item?.courseId || '',
    classId: item?.classId || '',
    linkPath: item?.linkPath || '',
    entityType: item?.entityType || '',
    entityId: item?.entityId || '',
    readAt,
    createdAt: item?.createdAt || '',
    unread: !readAt,
  };
}

export function notificationFromRealtimeEvent(event) {
  const data = event?.data || {};
  if (!data.notificationId) return null;
  return normalizeNotification({
    id: data.notificationId,
    type: data.type,
    title: data.title,
    body: data.body,
    questionEscalationId: data.questionEscalationId || event.entityId,
    courseId: data.courseId,
    classId: data.classId,
    linkPath: data.linkPath,
    entityType: data.entityType || event.entityType,
    entityId: data.entityId || event.entityId,
    createdAt: data.createdAt,
    readAt: null,
  });
}

export function upsertNotification(current, incoming) {
  const notifications = current?.notifications || [];
  if (!incoming?.id || notifications.some((item) => item.id === incoming.id)) return current;
  const next = [incoming, ...notifications].slice(0, 30);
  return {
    notifications: next,
    unreadCount: next.filter((item) => item.unread).length,
  };
}

export function resolveNotificationPath(item, accountRole) {
  if (item?.linkPath) return item.linkPath;
  const role = String(accountRole || '').toUpperCase();
  const ticketId = item?.questionEscalationId || '';
  const type = String(item?.type || '').toUpperCase();

  if (type === 'SUPPORT_REPLY' || (ticketId && role === 'STUDENT')) {
    return ticketId ? `/student/mentor-review?ticket=${encodeURIComponent(ticketId)}` : '/student/mentor-review';
  }
  if (type === 'SUPPORT_REQUEST') {
    if (role === 'ADMIN') return '/admin/users/escalations';
    return '/teacher/review-queue';
  }
  if (type === 'KNOWLEDGE_REVIEW') {
    return role === 'ADMIN' ? '/admin/indexed-teaching-notes' : '/senior/review';
  }
  if (type === 'SUPPORT_LEVEL') {
    return role === 'ADMIN' ? '/admin/dashboard' : '/teacher/ai-tutoring';
  }
  if (type === 'GOLD_QA_REVIEW') {
    if (role === 'ADMIN') return '/admin/expert-training';
    const courseId = item?.courseId ? `&courseId=${encodeURIComponent(item.courseId)}` : '';
    return `/senior/v2?tab=review${courseId}`;
  }
  if (role === 'TEACHER') return '/teacher/review-queue';
  if (role === 'SENIOR_MENTOR') return '/senior/review';
  if (role === 'ADMIN') return '/admin/dashboard';
  return '/student/dashboard';
}

const KINDS = Object.freeze({
  SUPPORT_LEVEL: { key: 'support-level', label: 'Mức hỗ trợ' },
  SUPPORT_REPLY: { key: 'support-reply', label: 'Phản hồi hỗ trợ' },
  SUPPORT_REQUEST: { key: 'support-request', label: 'Yêu cầu hỗ trợ' },
  KNOWLEDGE_REVIEW: { key: 'knowledge', label: 'Duyệt kiến thức' },
  GOLD_QA_REVIEW: { key: 'gold-qa', label: 'Câu trả lời mẫu' },
  ADMIN_MESSAGE: { key: 'admin-message', label: 'Tin nhắn' },
  REPLY_REMINDER: { key: 'reply-reminder', label: 'Nhắc trả lời' },
});
const GENERAL_KIND = Object.freeze({ key: 'general', label: 'Thông báo' });

/** Visual kind of a notification: an icon, a colour and a short label per type. */
export function notificationKind(item) {
  return KINDS[String(item?.type || '').toUpperCase()] || GENERAL_KIND;
}

const LEVEL_LABEL = '(Hỗ trợ cao|Tiêu chuẩn|Thử thách)';
const LEVEL_CHANGE = new RegExp(`^${LEVEL_LABEL}\\s*→\\s*${LEVEL_LABEL}\\s*(?:·\\s*)?([\\s\\S]*)$`);
const LEVEL_TONE = { 'Hỗ trợ cao': 'high', 'Tiêu chuẩn': 'standard', 'Thử thách': 'challenge' };

/**
 * The support-level change a SUPPORT_LEVEL notification announces, read from its
 * stored text ("Tiêu chuẩn → Hỗ trợ cao · reason. action"), or null.
 */
export function supportLevelChange(item) {
  if (String(item?.type || '').toUpperCase() !== 'SUPPORT_LEVEL') return null;
  const match = String(item?.body || '').trim().match(LEVEL_CHANGE);
  if (!match) return null;
  return {
    from: match[1],
    to: match[2],
    fromTone: LEVEL_TONE[match[1]],
    toTone: LEVEL_TONE[match[2]],
    detail: match[3].replace(/^\.\s*/, '').trim(),
    applied: /^AI đã chuyển/i.test(String(item?.title || '').trim()),
  };
}

function toTime(value) {
  if (!value) return NaN;
  const time = value instanceof Date ? value.getTime() : new Date(value).getTime();
  return Number.isFinite(time) ? time : NaN;
}

function startOfDay(time) {
  const day = new Date(time);
  day.setHours(0, 0, 0, 0);
  return day.getTime();
}

const DAY = 24 * 60 * 60 * 1000;

/** "Vừa xong", "5 phút trước", "Hôm qua, 08:15", "3 ngày trước", then the date. */
export function formatRelativeTime(value, now = Date.now()) {
  const time = toTime(value);
  if (!Number.isFinite(time)) return '';
  const elapsed = Math.max(0, now - time);
  const minutes = Math.floor(elapsed / 60_000);
  if (minutes < 1) return 'Vừa xong';
  if (minutes < 60) return `${minutes} phút trước`;
  const days = Math.round((startOfDay(now) - startOfDay(time)) / DAY);
  if (days === 0) return `${Math.floor(minutes / 60)} giờ trước`;
  const clock = new Date(time).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
  if (days === 1) return `Hôm qua, ${clock}`;
  if (days < 7) return `${days} ngày trước`;
  return new Date(time).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

/** Today / yesterday / earlier groups, newest first, empty groups left out. */
export function groupNotificationsByDay(items, now = Date.now()) {
  const groups = [
    { key: 'today', label: 'Hôm nay', items: [] },
    { key: 'yesterday', label: 'Hôm qua', items: [] },
    { key: 'earlier', label: 'Trước đó', items: [] },
  ];
  const today = startOfDay(now);
  (Array.isArray(items) ? items : []).forEach((item) => {
    const time = toTime(item?.createdAt);
    const days = Number.isFinite(time) ? Math.round((today - startOfDay(time)) / DAY) : Infinity;
    groups[days <= 0 ? 0 : days === 1 ? 1 : 2].items.push(item);
  });
  return groups.filter((group) => group.items.length > 0);
}
