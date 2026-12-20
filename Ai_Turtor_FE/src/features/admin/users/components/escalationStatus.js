/** Status rules for mentor escalations shown to the admin. */

const upper = (value) => String(value || '').trim().toUpperCase();

/** Same rule as the backend's isTerminalEscalationStatus. */
export function isFinished(status) {
  const value = upper(status);
  return value === 'CANCELLED' || value === 'COMPLETED'
    || value.startsWith('RESOLVED') || value.startsWith('ANSWERED');
}

/** Group used by the status filter: waiting, chat, done or cancelled. */
export function escalationStage(status) {
  const value = upper(status);
  if (value === 'CANCELLED' || value === 'ARCHIVED') return 'cancelled';
  if (value === 'IN_CHAT') return 'chat';
  if (isFinished(value) || value.includes('ANSWERED')) return 'done';
  return 'waiting';
}

/** The backend refuses to archive a request whose chat is still open. */
export function chatIsOpen(record) {
  return upper(record.status) === 'IN_CHAT' || (Boolean(record.chatRoomId) && !isFinished(record.status));
}
