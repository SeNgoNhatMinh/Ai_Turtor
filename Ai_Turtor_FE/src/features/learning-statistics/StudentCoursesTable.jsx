import { Table } from 'antd';
import { LevelTag, RateBar } from './StatisticsParts';
import { byNumber, byText, formatCount, formatDateTime } from './statisticsFormat';

const columns = [
  {
    title: 'Môn học',
    key: 'course',
    sorter: byText((row) => row.courseId),
    render: (_, row) => (
      <div>
        <strong>{row.courseId}</strong>
        {row.courseName && <div>{row.courseName}</div>}
      </div>
    ),
  },
  { title: 'Lớp', dataIndex: 'classId', width: 90, render: (value) => value || '-' },
  { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
  { title: 'Đã trả lời', dataIndex: 'answeredCount', align: 'right', width: 100, sorter: byNumber((row) => row.answeredCount), render: formatCount },
  { title: 'Đúng', dataIndex: 'correctCount', align: 'right', width: 80, render: formatCount },
  { title: 'Sai', dataIndex: 'wrongCount', align: 'right', width: 80, render: formatCount },
  { title: 'Tỉ lệ đúng', dataIndex: 'correctRate', width: 160, sorter: byNumber((row) => row.correctRate), render: (value) => <RateBar rate={value} /> },
  { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, render: formatCount },
  { title: 'Nhờ giảng viên', dataIndex: 'escalationCount', align: 'right', width: 120, render: formatCount },
  { title: 'Mức hiện tại', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
  { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, render: formatDateTime },
];

/** One row per course of one student (rows from /me or /students/{id}). */
export default function StudentCoursesTable({ rows, loading }) {
  return (
    <Table
      rowKey="courseId"
      size="small"
      loading={loading}
      columns={columns}
      dataSource={rows || []}
      pagination={false}
      scroll={{ x: 1200 }}
      locale={{ emptyText: 'Chưa có môn học nào.' }}
    />
  );
}
