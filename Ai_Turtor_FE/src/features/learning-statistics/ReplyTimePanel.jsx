import { Alert, Skeleton, Table } from 'antd';
import { Section, Stat } from './InsightsOverview';
import { filterReplyTimes, formatWait, waitSpread } from './replyTimes';
import { byNumber, byText, formatCount, formatDateTime } from './statisticsFormat';
import { formatNumber } from './statisticsMath';
import './InsightsOverview.css';

const HOW = 'Tính từ lúc sinh viên chọn giảng viên (phòng chat được tạo) đến tin nhắn đầu tiên của giảng viên trong phòng chat. '
  + 'Câu sinh viên chưa chọn giảng viên không được tính.';

const teacherColumns = [
  { title: 'Giảng viên', key: 'name', sorter: byText((row) => row.name), render: (_, row) => <strong>{row.name || row.teacherId}</strong> },
  { title: 'Câu được giao', dataIndex: 'assigned', align: 'right', width: 120, sorter: byNumber((row) => row.assigned), render: formatCount },
  { title: 'Đã trả lời', dataIndex: 'replied', align: 'right', width: 100, sorter: byNumber((row) => row.replied), render: formatCount },
  {
    title: 'Thời gian chờ: trung vị (Q1 - Q3)',
    key: 'spread',
    width: 260,
    sorter: byNumber((row) => row.replyMinutes?.median),
    render: (_, row) => waitSpread(row.replyMinutes),
  },
  {
    title: 'Chờ lâu nhất',
    key: 'max',
    align: 'right',
    width: 120,
    sorter: byNumber((row) => row.replyMinutes?.max),
    render: (_, row) => formatWait(row.replyMinutes?.max),
  },
  {
    title: 'Đang chờ',
    key: 'waiting',
    align: 'right',
    width: 210,
    defaultSortOrder: 'descend',
    sorter: byNumber((row) => row.waiting),
    render: (_, row) => (row.waiting
      ? `${formatCount(row.waiting)} (lâu nhất ${formatWait(row.oldestWaitingMinutes)})`
      : '0'),
  },
  {
    title: 'Đóng khi chưa trả lời',
    dataIndex: 'closedWithoutReply',
    align: 'right',
    width: 160,
    sorter: byNumber((row) => row.closedWithoutReply),
    render: formatCount,
  },
];

const waitingColumns = [
  { title: 'Sinh viên', dataIndex: 'studentName', render: (value) => value || '-' },
  {
    title: 'Môn học',
    key: 'course',
    render: (_, row) => (
      <div className="entity-name-cell">
        <strong>{row.courseId || '-'}</strong>
        {row.courseName && <span>{row.courseName}</span>}
      </div>
    ),
  },
  { title: 'Giảng viên', key: 'teacher', render: (_, row) => row.teacherName || row.teacherId },
  { title: 'Chọn giảng viên lúc', dataIndex: 'assignedAt', width: 180, render: formatDateTime },
  {
    title: 'Đã chờ',
    dataIndex: 'waitedMinutes',
    align: 'right',
    width: 120,
    defaultSortOrder: 'descend',
    sorter: byNumber((row) => row.waitedMinutes),
    render: formatWait,
  },
];

/** "Thời gian chờ giảng viên": how fast teachers take the questions the AI tutor sent on. */
export default function ReplyTimePanel({ query, keyword }) {
  if (query.isPending) return <Skeleton active paragraph={{ rows: 6 }} />;
  if (!query.data) {
    return <Alert type="error" showIcon title="Không tải được thời gian chờ giảng viên. Bấm Làm mới để thử lại." />;
  }
  const { summary = {} } = query.data;
  const { teachers, waiting } = filterReplyTimes(query.data, keyword);
  const minutes = summary.replyMinutes;
  return (
    <div className="insights reply-times">
      <Section index={1} title="Thời gian chờ giảng viên trả lời" question="Khi gia sư AI chuyển câu hỏi lên, sinh viên phải chờ giảng viên bao lâu?">
        <div className="insight-stats">
          <Stat
            label="Câu được giao cho giảng viên"
            value={formatNumber(summary.assigned)}
            detail={`${formatNumber(summary.replied)} câu đã có trả lời`}
            hint="Câu hỏi sinh viên đã chọn giảng viên trong kỳ (theo giờ chọn)."
          />
          <Stat
            label="Thời gian chờ (trung vị)"
            value={minutes?.n ? formatWait(minutes.median) : '-'}
            detail={minutes?.n ? `Q1 - Q3: ${formatWait(minutes.q1)} - ${formatWait(minutes.q3)} · n = ${formatNumber(minutes.n)}` : 'Chưa có câu nào được trả lời'}
            n={minutes?.n}
            hint={`${HOW} Trung vị: một nửa số câu được trả lời nhanh hơn mốc này.`}
          />
          <Stat
            label="Chờ lâu nhất"
            value={minutes?.n ? formatWait(minutes.max) : '-'}
            detail={minutes?.n ? `90% số câu được trả lời trong ${formatWait(minutes.p90)}` : ''}
            hint="Thời gian chờ dài nhất trong các câu đã có trả lời, và mốc mà 90% số câu đã được trả lời."
          />
          <Stat
            label="Đang chờ giảng viên"
            value={formatNumber(summary.waiting)}
            detail={`${formatNumber(summary.closedWithoutReply)} câu đóng khi chưa có trả lời`}
            hint="Đang chờ: chưa có tin nhắn của giảng viên và câu hỏi chưa đóng. Đóng khi chưa trả lời: câu đã đóng hoặc bị hủy mà phòng chat không có tin nhắn của giảng viên."
          />
        </div>
        <Table
          rowKey="teacherId"
          size="small"
          loading={query.isFetching}
          columns={teacherColumns}
          dataSource={teachers}
          pagination={teachers.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
          locale={{ emptyText: 'Chưa có câu hỏi nào được giao cho giảng viên trong kỳ.' }}
          scroll={{ x: 1100 }}
        />
      </Section>
      <Section index={2} title="Câu hỏi đang chờ giảng viên" question="Câu nào sinh viên đã chọn giảng viên nhưng chưa được trả lời?">
        <Table
          rowKey="escalationId"
          size="small"
          loading={query.isFetching}
          columns={waitingColumns}
          dataSource={waiting}
          pagination={waiting.length > 10 ? { pageSize: 10, showSizeChanger: false } : false}
          locale={{ emptyText: 'Không có câu hỏi nào đang chờ.' }}
          scroll={{ x: 800 }}
        />
      </Section>
    </div>
  );
}
