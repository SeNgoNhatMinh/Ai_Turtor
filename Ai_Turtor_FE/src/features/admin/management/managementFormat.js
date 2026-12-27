/** Labels and small helpers shared by the admin management pages. */

export const SEMESTER_STATUS = {
  UPCOMING: { label: 'Sắp diễn ra', color: 'blue' },
  ONGOING: { label: 'Đang diễn ra', color: 'green' },
  ENDED: { label: 'Đã kết thúc', color: 'default' },
  NO_DATES: { label: 'Chưa có ngày', color: 'orange' },
};

export const ANNOUNCEMENT_STATUS = {
  SCHEDULED: { label: 'Chờ đăng', color: 'blue' },
  ACTIVE: { label: 'Đang hiển thị', color: 'green' },
  EXPIRED: { label: 'Hết hạn', color: 'default' },
};

export const PASSWORD_RESET_STATUS = {
  PENDING: { label: 'Chờ xử lý', color: 'gold' },
  DONE: { label: 'Đã đặt lại', color: 'green' },
  CLOSED: { label: 'Đã đóng', color: 'default' },
};

export const AUDIENCE_LABELS = {
  ALL: 'Tất cả người dùng',
  ROLE: 'Theo vai trò',
  COURSE: 'Một môn học',
  CLASS: 'Một lớp học phần',
};

export const ROLE_OPTIONS = [
  { value: 'STUDENT', label: 'Sinh viên' },
  { value: 'TEACHER', label: 'Giảng viên' },
  { value: 'SENIOR_MENTOR', label: 'Senior Mentor' },
  { value: 'ADMIN', label: 'Quản trị viên' },
];

export const roleLabel = (role) => ROLE_OPTIONS.find((option) => option.value === role)?.label || role || '-';

export const AUDIT_TARGETS = {
  ACCOUNT: 'Tài khoản',
  PROFILE: 'Hồ sơ',
  MENTOR: 'Giảng viên nhận hỗ trợ',
  ESCALATION: 'Yêu cầu hỗ trợ',
  COURSE: 'Môn học',
  CLASS: 'Lớp học phần',
  ENROLLMENT: 'Ghi danh',
  SEMESTER: 'Học kỳ',
  ANNOUNCEMENT: 'Thông báo',
  MATERIAL: 'Học liệu',
  AI_SETTING: 'Cấu hình AI',
  OTHER: 'Khác',
};

export const AUDIT_ACTIONS = {
  CREATE: { label: 'Tạo', color: 'green' },
  UPDATE: { label: 'Sửa', color: 'blue' },
  DELETE: { label: 'Xóa', color: 'red' },
};

export const TEACHING_PROBLEMS = {
  NO_TEACHER: 'Chưa có giảng viên',
  TEACHER_NOT_FOUND: 'Tài khoản giảng viên không còn',
  TEACHER_LOCKED: 'Giảng viên đã bị khóa',
  NOT_A_TEACHER: 'Người phụ trách không phải giảng viên',
};

/** dd/mm/yyyy from an ISO date or date-time; '-' when empty. */
export function formatDate(value) {
  if (!value) return '-';
  const [year, month, day] = String(value).slice(0, 10).split('-');
  return year && month && day ? `${day}/${month}/${year}` : '-';
}

/** Lower case without Vietnamese accents, for search that ignores both. */
export function fold(value) {
  return String(value || '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim();
}

export const matches = (keyword, ...values) => !keyword || values.some((value) => fold(value).includes(fold(keyword)));

/** A date-time for the API: local time without a zone (the server reads it as school time). */
export const toLocalDateTime = (value) => (value ? value.format('YYYY-MM-DDTHH:mm:ss') : null);
export const toLocalDate = (value) => (value ? value.format('YYYY-MM-DD') : null);

/** "Nguyễn Văn A, 20/12/2026 10:30" for created / updated columns. */
export function byLine(name, id, at, formatDateTime) {
  // Old rows have a date but no author: show just the date.
  const who = name || (id ? 'Tài khoản đã xóa' : '');
  const when = at ? formatDateTime(at) : '';
  return [who, when].filter(Boolean).join(', ') || '-';
}
