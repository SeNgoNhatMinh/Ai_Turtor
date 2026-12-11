import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Alert, Button, Drawer, Input, Select, Space, Table, Tooltip } from 'antd';
import { Download, Eye } from 'lucide-react';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import { LevelSummary, LevelTag, LevelTags, RateBar, TotalsMetrics } from './StatisticsParts';
import {
  STATISTICS_QUERY_ROOT, byNumber, byText, downloadCsv, formatCount, formatDateTime, levelLabel,
} from './statisticsFormat';

const studentColumns = [
  { title: 'Mã SV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
  { title: 'Họ tên', dataIndex: 'studentName', sorter: byText((row) => row.studentName), render: (value, row) => value || row.studentId },
  { title: 'Lớp', dataIndex: 'classId', width: 90, render: (value) => value || '-' },
  { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
  { title: 'Đã trả lời', dataIndex: 'answeredCount', align: 'right', width: 100, sorter: byNumber((row) => row.answeredCount), render: formatCount },
  { title: 'Đúng', dataIndex: 'correctCount', align: 'right', width: 80, sorter: byNumber((row) => row.correctCount), render: formatCount },
  { title: 'Sai', dataIndex: 'wrongCount', align: 'right', width: 80, sorter: byNumber((row) => row.wrongCount), render: formatCount },
  { title: 'Tỉ lệ đúng', dataIndex: 'correctRate', width: 150, sorter: byNumber((row) => row.correctRate), render: (value) => <RateBar rate={value} /> },
  { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
  { title: 'Mức hiện tại', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
  { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
];

const studentCsvColumns = [
  { title: 'Mã SV', value: (row) => row.studentCode },
  { title: 'Họ tên', value: (row) => row.studentName },
  { title: 'Email', value: (row) => row.email },
  { title: 'Lớp', value: (row) => row.classId },
  { title: 'Câu hỏi', value: (row) => row.questionCount },
  { title: 'Đã trả lời', value: (row) => row.answeredCount },
  { title: 'Đúng', value: (row) => row.correctCount },
  { title: 'Sai', value: (row) => row.wrongCount },
  { title: 'Tỉ lệ đúng (%)', value: (row) => row.correctRate ?? '' },
  { title: 'Lượt học', value: (row) => row.sessionCount },
  { title: 'Nhờ giảng viên', value: (row) => row.escalationCount },
  { title: 'Mức hiện tại', value: (row) => levelLabel(row.supportLevel) },
  { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
];

const STUDENT_FILTERS = [
  { value: 'all', label: 'Tất cả sinh viên' },
  { value: 'asked', label: 'Đã hỏi AI Tutor' },
  { value: 'silent', label: 'Chưa hỏi lần nào' },
  { value: 'weak', label: 'Tỉ lệ đúng dưới 50%' },
];

function matchesFilter(row, filter, keyword) {
  if (filter === 'asked' && !(row.questionCount > 0)) return false;
  if (filter === 'silent' && row.questionCount > 0) return false;
  if (filter === 'weak' && !(row.correctRate !== null && row.correctRate !== undefined && row.correctRate < 50)) return false;
  if (!keyword) return true;
  const text = `${row.studentCode || ''} ${row.studentName || ''} ${row.email || ''}`.toLowerCase();
  return text.includes(keyword.toLowerCase());
}

function CourseDetailDrawer({ courseId, range, onClose }) {
  const [classId, setClassId] = useState('');
  const [filter, setFilter] = useState('all');
  const [keyword, setKeyword] = useState('');
  const detailQuery = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'course', courseId, classId, range.from, range.to],
    queryFn: ({ signal }) => learningStatisticsApi.course(courseId, { classId, ...range }, { signal }),
    enabled: Boolean(courseId),
  });
  const detail = detailQuery.data;
  const course = detail?.course;
  const students = (detail?.students || []).filter((row) => matchesFilter(row, filter, keyword.trim()));

  return (
    <Drawer
      open={Boolean(courseId)}
      onClose={onClose}
      size={1180}
      title={course ? `${course.courseId} - ${course.courseName || ''}` : courseId}
      extra={(
        <Button
          icon={<Download size={14} />}
          disabled={!students.length}
          onClick={() => downloadCsv(`thong-ke-${courseId}${classId ? `-${classId}` : ''}.csv`, studentCsvColumns, students)}
        >
          Xuất CSV
        </Button>
      )}
    >
      {detailQuery.isError && (
        <Alert type="error" showIcon title={getUserFacingError(detailQuery.error, 'Không tải được thống kê môn.')} />
      )}
      {course && (
        <>
          <TotalsMetrics totals={course.totals} />
          <LevelSummary totals={course.totals} />
          <Space wrap style={{ marginBottom: 12 }}>
            <Select
              style={{ minWidth: 150 }}
              value={classId}
              onChange={setClassId}
              options={[
                { value: '', label: 'Tất cả lớp' },
                ...(detail.classIds || []).map((id) => ({ value: id, label: `Lớp ${id}` })),
              ]}
            />
            <Select style={{ minWidth: 190 }} value={filter} onChange={setFilter} options={STUDENT_FILTERS} />
            <Input.Search
              allowClear
              placeholder="Tìm mã SV, họ tên, email"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              style={{ width: 260 }}
            />
            <span>{formatCount(students.length)} sinh viên</span>
          </Space>
          <Table
            rowKey="studentId"
            size="small"
            loading={detailQuery.isFetching}
            columns={studentColumns}
            dataSource={students}
            pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
            scroll={{ x: 1250 }}
            locale={{ emptyText: 'Không có sinh viên phù hợp.' }}
          />
        </>
      )}
    </Drawer>
  );
}

/** Course table + per-student drawer. range comes from the page toolbar. */
export default function CourseStatisticsPanel({ range, rows, loading, error }) {
  const [detailCourseId, setDetailCourseId] = useState('');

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
    { title: 'Lớp', dataIndex: 'classCount', align: 'right', width: 70, render: formatCount },
    {
      title: 'SV đã hỏi / tổng', key: 'asked', align: 'right', width: 140,
      sorter: byNumber((row) => row.totals?.askedStudentCount),
      render: (_, row) => `${formatCount(row.totals?.askedStudentCount)} / ${formatCount(row.totals?.studentCount)}`,
    },
    {
      title: 'Câu hỏi', key: 'questions', align: 'right', width: 90,
      sorter: byNumber((row) => row.totals?.questionCount),
      render: (_, row) => formatCount(row.totals?.questionCount),
    },
    {
      title: 'Đúng / sai', key: 'answers', align: 'right', width: 110,
      render: (_, row) => `${formatCount(row.totals?.correctCount)} / ${formatCount(row.totals?.wrongCount)}`,
    },
    {
      title: 'Tỉ lệ đúng', key: 'rate', width: 160,
      sorter: byNumber((row) => row.totals?.correctRate),
      render: (_, row) => <RateBar rate={row.totals?.correctRate} />,
    },
    {
      title: 'Lượt học', key: 'sessions', align: 'right', width: 90,
      sorter: byNumber((row) => row.totals?.sessionCount),
      render: (_, row) => formatCount(row.totals?.sessionCount),
    },
    { title: 'Số SV theo mức', key: 'levels', render: (_, row) => <LevelTags levels={row.totals?.studentsByLevel} /> },
    {
      title: '',
      key: 'actions',
      width: 60,
      fixed: 'right',
      render: (_, row) => (
        <Tooltip title="Xem từng sinh viên">
          <Button size="small" icon={<Eye size={14} />} onClick={() => setDetailCourseId(row.courseId)} />
        </Tooltip>
      ),
    },
  ];

  return (
    <>
      {error && (
        <Alert type="error" showIcon style={{ marginBottom: 16 }} title={getUserFacingError(error, 'Không tải được thống kê.')} />
      )}
      <Table
        rowKey="courseId"
        loading={loading}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 10, hideOnSinglePage: true }}
        scroll={{ x: 1150 }}
        locale={{ emptyText: 'Chưa có môn nào. Giảng viên chỉ thấy môn có lớp mình dạy.' }}
        onRow={(row) => ({ onDoubleClick: () => setDetailCourseId(row.courseId) })}
      />
      <CourseDetailDrawer key={detailCourseId} courseId={detailCourseId} range={range} onClose={() => setDetailCourseId('')} />
    </>
  );
}

