/** Shared labels, formatters, sorters and CSV export for the statistics pages. */

export const STATISTICS_QUERY_ROOT = 'learning-statistics';
/** Statistics stay on screen this long before they are read again; the Làm mới button reads them at once. */
export const STATISTICS_STALE_MS = 5 * 60_000;
/** Query key of one statistics request; the admin home page uses the same keys. */
export const statisticsKey = (key, range) => [STATISTICS_QUERY_ROOT, key, range.from, range.to];

export const LEVELS = [
  { key: 'HIGH_SUPPORT', label: 'Hỗ trợ cao', color: 'volcano' },
  { key: 'STANDARD', label: 'Tiêu chuẩn', color: 'blue' },
  { key: 'CHALLENGE', label: 'Thử thách', color: 'green' },
  { key: 'UNKNOWN', label: 'Chưa xác định', color: 'default' },
];
export const LEVEL_BY_KEY = Object.fromEntries(LEVELS.map((level) => [level.key, level]));

export const formatCount = (value) => new Intl.NumberFormat('vi-VN').format(Number(value) || 0);
export const formatRate = (value) => (value === null || value === undefined ? '-' : `${value}%`);
export const formatDateTime = (value) => (value ? new Date(value).toLocaleString('vi-VN') : '-');
export const levelLabel = (value) => (value ? LEVEL_BY_KEY[value]?.label || value : '-');

/** Sorter on a (possibly nested) numeric field; null rates sort first. */
export const byNumber = (pick) => (left, right) => (pick(left) ?? -1) - (pick(right) ?? -1);
export const byText = (pick) => (left, right) => String(pick(left) || '').localeCompare(String(pick(right) || ''), 'vi');

/**
 * Download rows as a CSV file Excel opens with Vietnamese text.
 * columns: [{ title, value: (row) => any }]
 */
export function downloadCsv(fileName, columns, rows) {
  const escape = (value) => {
    let text = value === null || value === undefined ? '' : String(value);
    // Names and other typed text must not run as a spreadsheet formula (=, +, -, @); numbers stay as they are.
    if (typeof value === 'string' && /^[=+\-@\t\r]/.test(text) && !/^-?\d+([.,]\d+)?%?$/.test(text)) text = `'${text}`;
    return /[",\n;]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
  };
  const csvLines = [
    columns.map((column) => escape(column.title)).join(','),
    ...rows.map((row) => columns.map((column) => escape(column.value(row))).join(',')),
  ];
  const byteOrderMark = String.fromCharCode(0xfeff);
  const blob = new Blob([byteOrderMark + csvLines.join(String.fromCharCode(13, 10))], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

/** CSV columns shared by every list that shows learning totals. */
export const totalsCsvColumns = (pick = (row) => row) => [
  { title: 'Số SV', value: (row) => pick(row).studentCount },
  { title: 'SV đã hỏi', value: (row) => pick(row).askedStudentCount },
  { title: 'Số câu hỏi', value: (row) => pick(row).questionCount },
  { title: 'Lượt học', value: (row) => pick(row).sessionCount },
  { title: 'Nhờ giảng viên', value: (row) => pick(row).escalationCount },
  ...LEVELS.map((level) => ({ title: `Mức ${level.label}`, value: (row) => pick(row).studentsByLevel?.[level.key] ?? 0 })),
];
