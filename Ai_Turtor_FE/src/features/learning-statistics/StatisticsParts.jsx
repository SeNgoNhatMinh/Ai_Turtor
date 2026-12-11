import { Button, Input, Progress, Space, Tag, Tooltip } from 'antd';
import {
  BookOpen, CheckCircle2, Download, MessageSquare, RefreshCw, Target, Users, XCircle,
} from 'lucide-react';
import MetricStrip from '../../components/common/MetricStrip';
import { LEVELS, LEVEL_BY_KEY, formatCount, formatRate } from './statisticsFormat';

/** Correct rate as a small bar: green from 70%, red under 40%. */
export function RateBar({ rate }) {
  if (rate === null || rate === undefined) {
    return <Tooltip title="Chưa trả lời câu Kiểm tra hiểu nào"><span>-</span></Tooltip>;
  }
  const status = rate >= 70 ? 'success' : rate >= 40 ? 'normal' : 'exception';
  return <Progress percent={rate} size="small" status={status} format={(value) => `${value}%`} />;
}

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

/** Date range, refresh and CSV export, shown in every page header. */
export function StatisticsToolbar({ range, onRangeChange, onRefresh, onExport, exportDisabled }) {
  return (
    <Space wrap>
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
    </Space>
  );
}

/** Summary cards for a Totals object from the API. */
export function TotalsMetrics({ totals, studentLabel = 'Sinh viên' }) {
  if (!totals) return null;
  return (
    <MetricStrip
      ariaLabel="Chỉ số học tập"
      items={[
        {
          key: 'students',
          label: studentLabel,
          value: formatCount(totals.studentCount),
          description: `${formatCount(totals.askedStudentCount)} SV đã hỏi AI Tutor`,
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
          key: 'answers',
          label: 'Trả lời Kiểm tra hiểu',
          value: formatCount(totals.answeredCount),
          description: `${formatCount(totals.correctCount)} đúng, ${formatCount(totals.wrongCount)} sai`,
          icon: totals.wrongCount > totals.correctCount ? XCircle : CheckCircle2,
        },
        {
          key: 'rate',
          label: 'Tỉ lệ đúng',
          value: formatRate(totals.correctRate),
          description: `${formatCount(totals.answeredStudentCount)} SV đã trả lời`,
          icon: Target,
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
      <Tag>Nhờ giảng viên: {formatCount(totals.escalationCount)}</Tag>
    </Space>
  );
}
