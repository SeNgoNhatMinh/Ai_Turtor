/** Formatters shared by the student profile page and the admin profile page. */

// Vietnamese order: Họ (first word), Đệm (middle words), Tên (last word).
export function splitVietnameseName(fullName) {
  const words = String(fullName || '').trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return {};
  if (words.length === 1) return { firstName: words[0] };
  return {
    lastName: words[0],
    middleName: words.slice(1, -1).join(' '),
    firstName: words[words.length - 1],
  };
}

// Family name and given name: Phạm Minh Long is PL.
export function getInitials(fullName) {
  const words = String(fullName || '').trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return 'SV';
  if (words.length === 1) return words[0].substring(0, 2).toUpperCase();
  return `${words[0][0]}${words[words.length - 1][0]}`.toUpperCase();
}

export function formatDate(value, withTime = false) {
  if (!value) return '';
  // Date-only strings (yyyy-MM-dd) are calendar dates; avoid a timezone shift.
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value));
  if (dateOnly) return `${dateOnly[3]}/${dateOnly[2]}/${dateOnly[1]}`;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    ...(withTime ? { hour: '2-digit', minute: '2-digit' } : {}),
  });
}

export function formatValue(value, input) {
  if (value === undefined || value === null || value === '') return '';
  if (input === 'date') return formatDate(value);
  return String(value);
}
