import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Button, Drawer, Input, Segmented, Select, Space, Table, Tooltip,
} from 'antd';
import { Download, Eye } from 'lucide-react';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import ClassComparisonTable from './ClassComparisonTable';
import UnusedClassesTable from './UnusedClassesTable';
import { LevelSummary, LevelTag, TotalsMetrics } from './StatisticsParts';
import {
  STATISTICS_QUERY_ROOT, STATISTICS_STALE_MS, byNumber, byText, downloadCsv, formatCount, formatDateTime, levelLabel,
} from './statisticsFormat';
import { formatNumber, formatPercent } from './statisticsMath';
import { courseIndicators } from './courseInsights';

const studentColumns = [
  { title: 'Mã SV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
  { title: 'Họ tên', dataIndex: 'studentName', sorter: byText((row) => row.studentName), render: (value, row) => value || row.studentId },
  { title: 'Lớp', dataIndex: 'classId', width: 90, render: (value) => value || '-' },
  { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
  { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
  { title: 'Nhờ giảng viên', dataIndex: 'escalationCount', align: 'right', width: 120, sorter: byNumber((row) => row.escalationCount), render: formatCount },
  { title: 'Mức hiện tại', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
  { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
];

const studentCsvColumns = [
  { title: 'Mã SV', value: (row) => row.studentCode },
  { title: 'Họ tên', value: (row) => row.studentName },
  { title: 'Email', value: (row) => row.email },
  { title: 'Lớp', value: (row) => row.classId },
  { title: 'Câu hỏi', value: (row) => row.questionCount },
  { title: 'Lượt học', value: (row) => row.sessionCount },
  { title: 'Nhờ giảng viên', value: (row) => row.escalationCount },
  { title: 'Mức hiện tại', value: (row) => levelLabel(row.supportLevel) },
  { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
];

const STUDENT_FILTERS = [
  { value: 'all', label: 'Tất cả sinh viên' },
  { value: 'asked', label: 'Đã hỏi gia sư AI' },
  { value: 'silent', label: 'Chưa hỏi lần nào' },
  { value: 'high', label: 'Đang ở mức Hỗ trợ cao' },
];

function matchesFilter(row, filter, keyword) {
  if (filter === 'asked' && !(row.questionCount > 0)) return false;
  if (filter === 'silent' && row.questionCount > 0) return false;
  if (filter === 'high' && row.supportLevel !== 'HIGH_SUPPORT') return false;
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
    staleTime: STATISTICS_STALE_MS,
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
      size={1100}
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
          <TotalsMetrics totals={course.totals} ai={course.ai} />
          <LevelSummary totals={course.totals} />
          {!classId && <ClassComparisonTable courseId={courseId} range={range} onSelectClass={setClassId} />}
          <Space wrap style={{ marginBottom: 12 }}>
            <Select
              style={{ minWidth: 150 }}
              value={classId}
              onChange={setClassId}
              aria-label="Lọc theo lớp"
              options={[
                { value: '', label: 'Tất cả lớp' },
                ...(detail.classIds || []).map((id) => ({ value: id, label: `Lớp ${id}` })),
              ]}
            />
            <Select style={{ minWidth: 200 }} value={filter} onChange={setFilter} options={STUDENT_FILTERS} aria-label="Lọc sinh viên" />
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
            scroll={{ x: 1000 }}
            locale={{ emptyText: 'Không có sinh viên phù hợp.' }}
          />
        </>
      )}
    </Drawer>
  );
}

const COURSE_SCOPES = [
  { value: 'used', label: 'Môn có sinh viên' },
  { value: 'all', label: 'Tất cả môn' },
];

/** One row per course from /insights, with a per-student drawer. range comes from the page toolbar. */
export default function CourseStatisticsPanel({ range, rows, loading, error }) {
  const [detailCourseId, setDetailCourseId] = useState('');
  const [scope, setScope] = useState('used');
  const [keyword, setKeyword] = useState('');
  const term = keyword.trim().toLowerCase();
  const shown = rows
    .filter((row) => scope === 'all' || row.studentCount > 0)
    .filter((row) => !term || `${row.courseId} ${row.courseName || ''}`.toLowerCase().includes(term));

  const columns = [
    {
      title: 'Môn học',
      key: 'course',
      fixed: 'left',
      width: 240,
      sorter: byText((row) => row.courseId),
      render: (_, row) => (
        <div>
          <strong>{row.courseId}</strong>
          {row.courseName && <div className="statistics-subtext">{row.courseName}</div>}
        </div>
      ),
    },
    {
      title: <Tooltip title="Sinh viên ghi danh hoặc có hoạt động trong môn">Số SV</Tooltip>,
      dataIndex: 'studentCount', align: 'right', width: 90,
      sorter: byNumber((row) => row.studentCount), defaultSortOrder: 'descend', render: formatCount,
    },
    {
      title: <Tooltip title="SV đã hỏi gia sư AI ít nhất 1 lần / số SV">Đã dùng gia sư AI</Tooltip>,
      key: 'adoption', align: 'right', width: 150,
      sorter: byNumber((row) => courseIndicators(row).adoption),
      render: (_, row) => `${formatCount(row.activeStudentCount)} (${formatPercent(courseIndicators(row).adoption)})`,
    },
    {
      title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90,
      sorter: byNumber((row) => row.questionCount), render: formatCount,
    },
    {
      title: <Tooltip title="Trung bình số câu hỏi của một SV đã dùng gia sư AI">Câu hỏi / SV</Tooltip>,
      key: 'perStudent', align: 'right', width: 110,
      sorter: byNumber((row) => courseIndicators(row).questionsPerActive),
      render: (_, row) => formatNumber(courseIndicators(row).questionsPerActive),
    },
    {
      title: <Tooltip title="Yêu cầu AI đã phản hồi xong / yêu cầu gửi gia sư AI trong môn. Không cho biết câu trả lời đúng hay sai.">AI phản hồi xong</Tooltip>,
      key: 'answered', align: 'right', width: 150,
      sorter: byNumber((row) => courseIndicators(row).answered),
      render: (_, row) => (row.aiRequestCount
        ? `${formatPercent(courseIndicators(row).answered)} (${formatCount(row.aiAnsweredCount)}/${formatCount(row.aiRequestCount)})`
        : '-'),
    },
    {
      title: <Tooltip title="Số câu nhờ giảng viên trên 100 câu hỏi gửi gia sư AI">Chuyển GV / 100 câu</Tooltip>,
      key: 'escalations', align: 'right', width: 140,
      sorter: byNumber((row) => courseIndicators(row).escalationsPer100),
      render: (_, row) => (row.questionCount
        ? `${formatNumber(courseIndicators(row).escalationsPer100)} (${formatCount(row.escalationCount)})`
        : '-'),
    },
    {
      title: <Tooltip title="SV chuyển sang mức cần ít hỗ trợ hơn giữa lượt học đầu và gần nhất / SV có từ 2 lượt học">Cần ít hỗ trợ hơn</Tooltip>,
      key: 'progress', align: 'right', width: 150,
      sorter: byNumber((row) => courseIndicators(row).improved),
      render: (_, row) => (row.progressPairs
        ? `${formatCount(row.improved)}/${formatCount(row.progressPairs)} (${formatPercent(courseIndicators(row).improved)})`
        : '-'),
    },
    {
      title: '',
      key: 'actions',
      width: 60,
      fixed: 'right',
      render: (_, row) => (
        <Tooltip title="Xem từng sinh viên">
          <Button
            size="small"
            aria-label={`Xem sinh viên môn ${row.courseId}`}
            icon={<Eye size={14} />}
            onClick={() => setDetailCourseId(row.courseId)}
          />
        </Tooltip>
      ),
    },
  ];

  return (
    <>
      {error && (
        <Alert type="error" showIcon style={{ marginBottom: 16 }} title={getUserFacingError(error, 'Không tải được thống kê.')} />
      )}
      <Space wrap style={{ marginBottom: 12 }}>
        <Segmented value={scope} onChange={setScope} options={COURSE_SCOPES} />
        <Input.Search
          allowClear
          placeholder="Tìm mã môn, tên môn"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          style={{ width: 260 }}
        />
        <span>{formatCount(shown.length)} môn</span>
      </Space>
      <Table
        rowKey="courseId"
        size="small"
        loading={loading}
        columns={columns}
        dataSource={shown}
        pagination={{ pageSize: 15, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 1180 }}
        locale={{ emptyText: 'Chưa có môn nào.' }}
        onRow={(row) => ({ onDoubleClick: () => setDetailCourseId(row.courseId) })}
      />
      <UnusedClassesTable />
      <CourseDetailDrawer key={detailCourseId} courseId={detailCourseId} range={range} onClose={() => setDetailCourseId('')} />
    </>
  );
}
