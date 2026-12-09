// Display helpers shared by the trace list and the trace drawer.

const TRACE_STATUS = {
  SUCCESS: { label: 'Thành công', color: 'success' },
  PARTIAL: { label: 'Timeout một phần', color: 'warning' },
  FAILED: { label: 'Lỗi', color: 'error' },
  ERROR: { label: 'Lỗi', color: 'error' },
  REJECTED: { label: 'Bị từ chối', color: 'error' },
  TIMED_OUT: { label: 'Timeout', color: 'warning' },
  SKIPPED: { label: 'Bỏ qua', color: 'default' },
  INCOMPLETE: { label: 'Không hoàn tất', color: 'orange' },
  RUNNING: { label: 'Đang chạy', color: 'processing' },
  STARTED: { label: 'Bắt đầu', color: 'processing' },
  OUTPUT: { label: 'Đã ghi output', color: 'purple' },
  CACHED: { label: 'Dùng cache', color: 'cyan' },
  UNKNOWN: { label: 'Chưa rõ', color: 'default' },
};

export const STATUS_FILTERS = [
  { value: '', label: 'Tất cả' },
  { value: 'FAILED', label: 'Lỗi' },
  { value: 'TIMED_OUT', label: 'Timeout' },
  { value: 'PARTIAL', label: 'Timeout một phần' },
  { value: 'INCOMPLETE', label: 'Không hoàn tất' },
  { value: 'SKIPPED', label: 'Bỏ qua' },
  { value: 'RUNNING', label: 'Đang chạy' },
  { value: 'SUCCESS', label: 'Thành công' },
];

const WORKER_LABELS = {
  'worker-1': { short: 'W1', name: 'Worker 1 · Sinh câu trả lời' },
  'worker-2': { short: 'W2', name: 'Worker 2 · Sinh quiz' },
  'worker-3': { short: 'W3', name: 'Worker 3 · Gợi ý học chuyên sâu' },
  request: { short: 'Q', name: 'Câu hỏi đưa vào tutor' },
  'guided-practice': { short: 'BT', name: 'Bài tập viết bù' },
  'final-answer': { short: 'TL', name: 'Câu trả lời gửi sinh viên' },
};

const STAGE_LABELS = {
  REQUEST: 'Toàn bộ yêu cầu',
  GENERATE_ANSWER: 'Sinh câu trả lời',
  GENERATE_QUIZ: 'Sinh quiz',
  GENERATE_DEEP_STUDY: 'Gợi ý học chuyên sâu',
  WORKER_TASK: 'Kiểm tra prompt',
  QUESTION: 'Câu hỏi',
  GENERATE_PRACTICE: 'Viết bài tập',
  FINAL_ANSWER: 'Câu trả lời cuối',
};

/** Records of what went in and out of the pipeline: shown as content, not as worker bars. */
export const CONTENT_RECORD_IDS = ['request', 'guided-practice', 'final-answer'];

/** Latest output an event of this record id carries, with whether storage cut it. */
export function contentRecord(events = [], recordId) {
  const event = [...events].reverse().find((item) => item.workerId === recordId && (item.output || item.outputPreview));
  if (!event) return null;
  return { text: event.output || event.outputPreview, truncated: Boolean(event.outputTruncated) };
}

export const MAIN_WORKERS = ['worker-1', 'worker-2', 'worker-3'];

export function traceStatus(value) {
  const key = String(value || '').toUpperCase();
  return TRACE_STATUS[key] || { label: value || 'Chưa rõ', color: 'default' };
}

export function workerLabel(workerId, fallbackName) {
  if (WORKER_LABELS[workerId]) return WORKER_LABELS[workerId];
  const guard = /^prompt-guard-worker-(\d+)$/.exec(String(workerId || ''));
  if (guard) return { short: `G${guard[1]}`, name: `Kiểm tra prompt · luồng ${guard[1]}` };
  return { short: '?', name: fallbackName || workerId || 'Worker' };
}

export function stageLabel(stage) {
  return STAGE_LABELS[String(stage || '').toUpperCase()] || stage || '—';
}

/** `bc17a229-991b-43e3-8fb0-0c99209a229f` → `bc17a229…9a229f`. */
export function shortTraceId(value) {
  const text = String(value || '');
  return text.length > 16 ? `${text.slice(0, 8)}…${text.slice(-6)}` : text;
}

export function formatDuration(ms) {
  const value = Number(ms);
  if (!Number.isFinite(value) || value < 0) return '—';
  if (value < 1000) return `${Math.round(value)} ms`;
  if (value < 60_000) {
    return `${(value / 1000).toLocaleString('vi-VN', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} s`;
  }
  const minutes = Math.floor(value / 60_000);
  const seconds = Math.round((value % 60_000) / 1000);
  return `${minutes} ph ${seconds} s`;
}

export function formatClock(value) {
  if (!value) return '—';
  return new Date(value).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

export function formatDay(value) {
  if (!value) return '';
  return new Date(value).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit' });
}

export function formatOffset(ms) {
  const value = Number(ms);
  if (!Number.isFinite(value)) return '';
  return `+${formatDuration(Math.max(0, value))}`;
}

/** Per-worker spans for the waterfall: first event to last terminal event. */
export function workerSpans(events = [], traceStart) {
  const start = new Date(traceStart || events[0]?.createdAt || 0).getTime();
  const spans = new Map();
  events.forEach((event) => {
    const workerId = event.workerId || 'unknown';
    if (CONTENT_RECORD_IDS.includes(workerId)) return;
    const at = new Date(event.createdAt).getTime();
    const span = spans.get(workerId) || {
      workerId,
      workerName: event.workerName,
      from: at,
      to: at,
      status: '',
      durationMs: null,
      model: '',
    };
    span.from = Math.min(span.from, at);
    span.to = Math.max(span.to, at);
    const status = String(event.status || '').toUpperCase();
    if (status && status !== 'OUTPUT') {
      span.status = status;
      if (status !== 'STARTED' && event.durationMs != null) span.durationMs = Number(event.durationMs);
    }
    if (event.model && event.model !== 'active-provider-chain') span.model = event.model;
    spans.set(workerId, span);
  });
  const order = (id) => {
    const main = MAIN_WORKERS.indexOf(id);
    return main >= 0 ? main : MAIN_WORKERS.length;
  };
  return [...spans.values()]
    .map((span) => ({
      ...span,
      offsetMs: span.from - start,
      spanMs: span.durationMs ?? span.to - span.from,
    }))
    .sort((a, b) => order(a.workerId) - order(b.workerId) || a.from - b.from);
}
