import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Tooltip } from 'antd';
import {
  Activity,
  AlertTriangle,
  ArrowUpRight,
  BookOpenCheck,
  CheckCircle2,
  Database,
  GraduationCap,
  Library,
  MessageCircleQuestion,
  RefreshCw,
  ShieldCheck,
  Users,
} from 'lucide-react';
import { adminAiLogsApi } from '../../../services/adminAiLogsApi';
import { harnessQualityApi } from '../../../services/harnessQualityApi';
import { formatClock, formatDuration, traceStatus } from '../ai-traces/traceFormat';
import './AdminDashboard.css';

const PULSE_SIZE = 40;
const ANSWERED = ['SUCCESS', 'PARTIAL', 'SKIPPED'];
const PROBLEMS = ['FAILED', 'TIMED_OUT', 'INCOMPLETE'];

const KPIS = [
  { key: 'users', label: 'Tài khoản', hint: 'Sinh viên, giảng viên, quản trị', icon: Users, tone: 'orange', to: '/admin/users/students', value: (s) => s.users ?? s.totalUsers },
  { key: 'mentors', label: 'Giảng viên', hint: 'Hồ sơ đang có trong hệ thống', icon: GraduationCap, tone: 'green', to: '/admin/users/teachers', value: (s) => s.mentors },
  { key: 'courses', label: 'Môn học', hint: 'Môn đang được quản lý', icon: Library, tone: 'blue', to: '/admin/academic/courses', value: (s) => s.courses ?? s.totalCourses },
  { key: 'escalations', label: 'Yêu cầu hỗ trợ', hint: 'Câu hỏi sinh viên chuyển lên', icon: AlertTriangle, tone: 'amber', to: '/admin/users/escalations', value: (s) => s.escalations },
];

const HUBS = [
  {
    key: 'people',
    title: 'Con người',
    description: 'Tài khoản, vai trò và hồ sơ giảng viên.',
    icon: Users,
    links: [
      { label: 'Sinh viên', to: '/admin/users/students' },
      { label: 'Giảng viên', to: '/admin/users/teachers' },
      { label: 'Yêu cầu hỗ trợ', to: '/admin/users/escalations' },
    ],
  },
  {
    key: 'academic',
    title: 'Học vụ',
    description: 'Môn học, lớp học phần, ghi danh và học liệu.',
    icon: BookOpenCheck,
    links: [
      { label: 'Môn học', to: '/admin/academic/courses' },
      { label: 'Ghi danh', to: '/admin/academic/enrollments' },
      { label: 'Học liệu', to: '/admin/academic/materials' },
    ],
  },
  {
    key: 'ai',
    title: 'Giám sát AI',
    description: 'Provider LLM, truy vết yêu cầu và cache câu trả lời.',
    icon: ShieldCheck,
    links: [
      { label: 'Truy vết yêu cầu', to: '/admin/ai-traces' },
      { label: 'LLM provider', to: '/admin/ai-logs/providers' },
      { label: 'Cache câu trả lời', to: '/admin/answer-cache' },
    ],
  },
  {
    key: 'knowledge',
    title: 'Tri thức',
    description: 'Nạp lại tài liệu và quản lý ghi chú đã duyệt.',
    icon: Database,
    links: [
      { label: 'Reindex tài liệu', to: '/admin/reindex' },
      { label: 'Index Senior', to: '/admin/indexed-teaching-notes' },
      { label: 'Góp ý trải nghiệm', to: '/admin/feedback' },
    ],
  },
];

function formatCount(value) {
  const number = Number(value);
  return Number.isFinite(number) ? number.toLocaleString('vi-VN') : '0';
}

function median(values) {
  if (!values.length) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
}

/** Bar height on a log scale, so a 30 s timeout doesn't flatten every normal answer. */
function barHeight(ms) {
  const value = Math.max(300, Number(ms) || 300);
  const ratio = Math.log10(value / 300) / Math.log10(60_000 / 300);
  return `${Math.round(18 + 82 * Math.min(1, Math.max(0, ratio)))}%`;
}

function AiPulse({ onNavigate }) {
  const query = useQuery({
    queryKey: ['admin', 'ai-traces', 'pulse'],
    queryFn: ({ signal }) => adminAiLogsApi.getTraceRequests({ page: 0, size: PULSE_SIZE }, { signal }),
    refetchInterval: 30_000,
    refetchIntervalInBackground: false,
    staleTime: 15_000,
  });
  const data = query.data;
  const recent = useMemo(() => [...(data?.items || [])].reverse(), [data]);
  const counts = data?.statusCounts || {};
  const total = Object.values(counts).reduce((sum, value) => sum + Number(value || 0), 0);
  const answered = ANSWERED.reduce((sum, key) => sum + Number(counts[key] || 0), 0);
  const problems = PROBLEMS.reduce((sum, key) => sum + Number(counts[key] || 0), 0);
  const rate = total ? Math.round((answered / total) * 1000) / 10 : null;
  const typical = median(recent
    .filter((item) => ['SUCCESS', 'PARTIAL'].includes(item.status) && item.durationMs != null)
    .map((item) => Number(item.durationMs)));
  const ready = Boolean(data);

  return (
    <section className="admin-pulse" aria-labelledby="admin-pulse-title">
      <header className="admin-pulse__head">
        <div>
          <span className="admin-pulse__eyebrow"><Activity size={14} aria-hidden /> Nhịp AI</span>
          <h2 id="admin-pulse-title">Gia sư AI đang trả lời thế nào</h2>
        </div>
        <button type="button" className="admin-link-button" onClick={() => onNavigate?.('/admin/ai-traces')}>
          Mở truy vết <ArrowUpRight size={15} aria-hidden />
        </button>
      </header>

      {query.isError ? (
        <div className="admin-pulse__empty">
          <p>Chưa tải được dữ liệu AI.</p>
          <button type="button" className="admin-link-button" onClick={() => query.refetch()}>
            <RefreshCw size={14} aria-hidden /> Thử lại
          </button>
        </div>
      ) : (
        <div className="admin-pulse__body">
          <dl className="admin-pulse__stats">
            <div className="admin-pulse__stat admin-pulse__stat--hero">
              <dt>Trả lời được</dt>
              <dd className="admin-num">{ready ? (rate == null ? '—' : `${rate.toLocaleString('vi-VN')}%`) : '—'}</dd>
              <span className="admin-pulse__sub">{ready ? `${formatCount(answered)} / ${formatCount(total)} yêu cầu đang lưu` : 'Đang tải…'}</span>
            </div>
            <div className="admin-pulse__stat">
              <dt>Thời gian điển hình</dt>
              <dd className="admin-num">{ready ? formatDuration(typical) : '—'}</dd>
              <span className="admin-pulse__sub">trung vị {PULSE_SIZE} yêu cầu gần nhất</span>
            </div>
            <div className={`admin-pulse__stat ${problems ? 'admin-pulse__stat--alert' : ''}`}>
              <dt>Cần xem lại</dt>
              <dd className="admin-num">{ready ? formatCount(problems) : '—'}</dd>
              <span className="admin-pulse__sub">lỗi, timeout hoặc dừng giữa chừng</span>
            </div>
          </dl>

          <div className="admin-pulse__strip-wrap">
            <div
              className="admin-pulse__strip"
              role="img"
              aria-label={`${recent.length} yêu cầu gần nhất; cột cao hơn là xử lý lâu hơn`}
            >
              {Array.from({ length: PULSE_SIZE }, (_, index) => {
                const item = recent[index - (PULSE_SIZE - recent.length)];
                if (!item) return <span key={`empty-${index}`} className="admin-pulse__bar admin-pulse__bar--empty" />;
                const meta = traceStatus(item.status);
                return (
                  <Tooltip key={item.traceId} title={`${formatClock(item.startedAt)} · ${formatDuration(item.durationMs)} · ${meta.label}`}>
                    <span
                      className={`admin-pulse__bar admin-pulse__bar--${meta.color}`}
                      style={{ height: barHeight(item.durationMs) }}
                      onClick={() => onNavigate?.(`/admin/ai-traces?trace=${encodeURIComponent(item.traceId)}`)}
                    />
                  </Tooltip>
                );
              })}
            </div>
            <div className="admin-pulse__axis">
              <span>Cũ hơn</span>
              <ul className="admin-pulse__legend">
                <li><i className="admin-pulse__dot admin-pulse__dot--success" />Thành công</li>
                <li><i className="admin-pulse__dot admin-pulse__dot--warning" />Timeout</li>
                <li><i className="admin-pulse__dot admin-pulse__dot--error" />Lỗi</li>
                <li><i className="admin-pulse__dot admin-pulse__dot--default" />Bỏ qua</li>
              </ul>
              <span>Mới nhất</span>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}

function formatRate(value) {
  return value == null ? '—' : `${String(value).replace('.', ',')}%`;
}

/** The three numbers a school needs about the tutor (last 30 days). */
function HarnessQuality() {
  const summaryQuery = useQuery({
    queryKey: ['admin', 'harness-summary', 30],
    queryFn: ({ signal }) => harnessQualityApi.getSummary(30, { signal }),
    staleTime: 30_000,
  });
  const summary = summaryQuery.data || {};
  const ready = Boolean(summaryQuery.data);
  const cards = [
    {
      key: 'questions',
      label: 'Câu hỏi của sinh viên',
      value: ready ? formatCount(summary.totalQuestions) : '—',
      hint: '30 ngày gần nhất',
      icon: MessageCircleQuestion,
      tone: 'blue',
    },
    {
      key: 'correct',
      label: 'Trả lời đúng',
      value: ready ? formatRate(summary.correctRate) : '—',
      hint: ready
        ? `${formatCount(summary.correctAnswers)}/${formatCount(summary.reviewedAnswers)} câu đã được đánh giá`
        : 'Trên các câu đã được đánh giá',
      icon: CheckCircle2,
      tone: 'green',
      title: summary.correctRule,
    },
    {
      key: 'offtopic',
      label: 'Câu hỏi ngoài môn',
      value: ready ? formatCount(summary.offTopicQuestions) : '—',
      hint: ready ? `${formatRate(summary.offTopicRate)} tổng số câu hỏi` : 'AI đã từ chối vì ngoài môn',
      icon: AlertTriangle,
      tone: 'amber',
    },
  ];
  return (
    <section aria-labelledby="admin-quality-title">
      <h2 id="admin-quality-title" className="admin-home__section-title">Chất lượng AI Tutor</h2>
      <ul className="admin-home__kpis admin-home__kpis--three">
        {cards.map((card) => {
          const Icon = card.icon;
          return (
            <li key={card.key}>
              <div className={`admin-kpi admin-kpi--${card.tone}`} title={card.title}>
                <span className="admin-kpi__icon"><Icon size={18} aria-hidden /></span>
                <span className="admin-kpi__label">{card.label}</span>
                <span className="admin-kpi__value admin-num">{card.value}</span>
                <span className="admin-kpi__hint">{card.hint}</span>
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function AdminDashboard({ adminStats = {}, statsReady = true, onNavigate }) {
  return (
    <div className="admin-home">
      <ul className="admin-home__kpis">
        {KPIS.map((kpi) => {
          const Icon = kpi.icon;
          return (
            <li key={kpi.key}>
              <button
                type="button"
                className={`admin-kpi admin-kpi--${kpi.tone}`}
                onClick={() => onNavigate?.(kpi.to)}
                aria-label={`${kpi.label}: mở danh sách`}
              >
                <span className="admin-kpi__icon"><Icon size={18} aria-hidden /></span>
                <span className="admin-kpi__label">{kpi.label}</span>
                <span className="admin-kpi__value admin-num">
                  {statsReady ? formatCount(kpi.value(adminStats)) : '—'}
                </span>
                <span className="admin-kpi__hint">{kpi.hint}</span>
                <ArrowUpRight size={16} className="admin-kpi__arrow" aria-hidden />
              </button>
            </li>
          );
        })}
      </ul>

      <HarnessQuality />

      <AiPulse onNavigate={onNavigate} />

      <section aria-labelledby="admin-hubs-title">
        <h2 id="admin-hubs-title" className="admin-home__section-title">Khu quản trị</h2>
        <div className="admin-hubs">
          {HUBS.map((hub) => {
            const Icon = hub.icon;
            return (
              <article key={hub.key} className={`admin-hub admin-hub--${hub.key}`}>
                <div className="admin-hub__head">
                  <span className="admin-hub__icon"><Icon size={18} aria-hidden /></span>
                  <div>
                    <h3>{hub.title}</h3>
                    <p>{hub.description}</p>
                  </div>
                </div>
                <div className="admin-hub__links">
                  {hub.links.map((link) => (
                    <button key={link.to} type="button" onClick={() => onNavigate?.(link.to)}>
                      {link.label}
                      <ArrowUpRight size={14} aria-hidden />
                    </button>
                  ))}
                </div>
              </article>
            );
          })}
        </div>
      </section>
    </div>
  );
}

export default AdminDashboard;
