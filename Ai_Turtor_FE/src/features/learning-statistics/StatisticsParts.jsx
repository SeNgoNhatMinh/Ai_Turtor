import {
  Button, Input, Select, Space, Tag,
} from 'antd';
import {
  Bot, BookOpen, Download, MessageSquare, Printer, RefreshCw, UserCheck, Users,
} from 'lucide-react';
import MetricStrip from '../../components/common/MetricStrip';
import { LEVELS, LEVEL_BY_KEY, formatCount, formatRate } from './statisticsFormat';

export function LevelTag({ level }) {
  if (!level) return <span>-</span>;
  const meta = LEVEL_BY_KEY[level];
  return <Tag color={meta?.color}>{meta?.label || level}</Tag>;
}

/** Number of students at each support level. */
export function LevelTags({ levels = {} }) {
  return (
    <Space size={[4, 4]} wrap>
      {LEVELS.map(({ key, label, color }) => (
        <Tag key={key} color={color}>{label}: {formatCount(levels?.[key])}</Tag>
      ))}
    </Space>
  );
}

/**
 * Date range, refresh and CSV export, shown in every page header. With `semesters`
 * (rows with code, name, startDate, endDate) a term picker fills the range with the term dates.
 */
export function StatisticsToolbar({
  range, onRangeChange, onRefresh, onExport, exportDisabled, semesters, onPrint, printDisabled,
}) {
  const termOfRange = semesters?.find((term) => term.startDate === range.from && term.endDate === range.to);
  return (
    <Space wrap>
      {semesters?.length > 0 && (
        <Select
          aria-label="Theo học kỳ"
          placeholder="Theo học kỳ"
          allowClear
          style={{ minWidth: 170 }}
          value={termOfRange?.code}
          onChange={(code) => {
            const term = semesters.find((row) => row.code === code);
            onRangeChange(term ? { from: term.startDate, to: term.endDate } : { from: '', to: '' });
          }}
          options={semesters.map((term) => ({ value: term.code, label: `${term.code} - ${term.name}` }))}
        />
      )}
      <Input
        type="date"
        aria-label="Từ ngày"
        value={range.from}
        max={range.to || undefined}
        onChange={(event) => onRangeChange({ ...range, from: event.target.value })}
      />
      <Input
        type="date"
        aria-label="Đến ngày"
        value={range.to}
        min={range.from || undefined}
        onChange={(event) => onRangeChange({ ...range, to: event.target.value })}
      />
      {(range.from || range.to) && (
        <Button onClick={() => onRangeChange({ from: '', to: '' })}>Xóa lọc ngày</Button>
      )}
      <Button icon={<RefreshCw size={14} />} onClick={onRefresh}>Làm mới</Button>
      {onExport && (
        <Button icon={<Download size={14} />} onClick={onExport} disabled={exportDisabled}>Xuất CSV</Button>
      )}
      {onPrint && (
        <Button icon={<Printer size={14} />} onClick={onPrint} disabled={printDisabled}>In báo cáo</Button>
      )}
    </Space>
  );
}

/** Summary cards for a Totals object (and the AI completion of the same scope) from the API. */
export function TotalsMetrics({ totals, ai, studentLabel = 'Sinh viên' }) {
  if (!totals) return null;
  return (
    <MetricStrip
      ariaLabel="Chỉ số học tập"
      items={[
        {
          key: 'students',
          label: studentLabel,
          value: formatCount(totals.studentCount),
          description: `${formatCount(totals.askedStudentCount)} SV đã hỏi gia sư AI`,
          icon: Users,
        },
        {
          key: 'questions',
          label: 'Số câu hỏi',
          value: formatCount(totals.questionCount),
          description: `${formatCount(totals.sessionCount)} lượt học`,
          icon: MessageSquare,
        },
        {
          key: 'ai',
          label: 'AI phản hồi xong',
          value: formatRate(ai?.completionRate),
          description: ai ? `${formatCount(ai.answeredCount)} / ${formatCount(ai.requestCount)} yêu cầu` : 'Chưa có yêu cầu',
          icon: Bot,
        },
        {
          key: 'escalations',
          label: 'Nhờ giảng viên',
          value: formatCount(totals.escalationCount),
          description: 'Câu hỏi SV chuyển cho giảng viên',
          icon: UserCheck,
        },
      ]}
    />
  );
}

/** One line under the cards: students per level and escalations. */
export function LevelSummary({ totals }) {
  if (!totals) return null;
  return (
    <Space wrap style={{ margin: '12px 0 16px' }}>
      <span><BookOpen size={14} style={{ verticalAlign: -2 }} /> Số SV theo mức (buổi học gần nhất):</span>
      <LevelTags levels={totals.studentsByLevel} />
    </Space>
  );
}
