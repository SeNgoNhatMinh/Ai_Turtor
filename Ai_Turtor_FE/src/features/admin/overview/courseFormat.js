/** Labels and small helpers shared by the course and account pages of the admin. */

export const COURSE_STATUS_OPTIONS = [
  { value: 'ACTIVE', label: 'Đang hoạt động' },
  { value: 'INACTIVE', label: 'Ngừng hoạt động' },
];

/** Learning guide made from the syllabus (harness_curricula status). */
export const GUIDE_STATUS = {
  PENDING_REVIEW: { color: 'orange', label: 'Chờ phê duyệt' },
  APPROVED: { color: 'green', label: 'Đã phê duyệt' },
  REJECTED: { color: 'red', label: 'Bị từ chối' },
  FAILED: { color: 'red', label: 'Tạo lỗi' },
};

/** True when value (ISO date-time) is inside [from, to] of an antd RangePicker; no range = true. */
export function inDateRange(value, range) {
  if (!range || !range[0] || !range[1]) return true;
  if (!value) return false;
  const time = new Date(value).getTime();
  return time >= range[0].startOf('day').valueOf() && time <= range[1].endOf('day').valueOf();
}

/** dd/mm/yyyy hh:mm, '-' when empty. */
export function formatDateTime(value) {
  if (!value) return '-';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '-';
  return date.toLocaleString('vi-VN', {
    day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}
