import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Card, Drawer, Input, Space, Table, Tabs, Tag, Tooltip,
} from 'antd';
import { BookOpen, Eye, GraduationCap, School, ShieldCheck, Users } from 'lucide-react';
import MetricStrip from '../../components/common/MetricStrip';
import PageHeader from '../../components/common/PageHeader';
import { getUserFacingError } from '../../services/apiClient';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import CourseStatisticsPanel from './CourseStatisticsPanel';
import {
  LevelSummary, LevelTag, LevelTags, RateBar, StatisticsToolbar, TotalsMetrics,
} from './StatisticsParts';
import StudentCoursesTable from './StudentCoursesTable';
import {
  STATISTICS_QUERY_ROOT, byNumber, byText, downloadCsv, exportCourseRows, formatCount, formatDateTime,
  levelLabel, totalsCsvColumns,
} from './statisticsFormat';

const TAB_LABELS = {
  overview: 'Tổng quan',
  courses: 'Theo môn',
  students: 'Sinh viên',
  teachers: 'Giảng viên',
  seniors: 'Senior Mentor',
};

function useStatistics(key, loader, range, enabled = true) {
  return useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, key, range.from, range.to],
    queryFn: ({ signal }) => loader(range, { signal }),
    enabled,
  });
}

function ErrorAlert({ error }) {
  if (!error) return null;
  return <Alert type="error" showIcon style={{ marginBottom: 16 }} title={getUserFacingError(error, 'Không tải được thống kê.')} />;
}

function SearchBox({ value, onChange, placeholder }) {
  return (
    <Input.Search
      allowClear
      value={value}
      onChange={(event) => onChange(event.target.value)}
      placeholder={placeholder}
      style={{ width: 280, marginBottom: 12 }}
    />
  );
}

const contains = (keyword, ...values) => !keyword
  || values.some((value) => String(value || '').toLowerCase().includes(keyword.toLowerCase()));

// ---------------------------------------------------------------- Overview

function OverviewTab({ query }) {
  const overview = query.data;
  if (!overview) return <ErrorAlert error={query.error} />;
  return (
    <>
      <ErrorAlert error={query.error} />
      <MetricStrip
        ariaLabel="Quy mô hệ thống"
        items={[
          { key: 'courses', label: 'Môn học', value: formatCount(overview.courseCount), description: `${formatCount(overview.classCount)} lớp`, icon: BookOpen },
          { key: 'students', label: 'Tài khoản sinh viên', value: formatCount(overview.studentAccountCount), description: 'Đang hoạt động', icon: GraduationCap },
          { key: 'teachers', label: 'Giảng viên', value: formatCount(overview.teacherAccountCount), description: 'Đang hoạt động', icon: School },
          { key: 'seniors', label: 'Senior Mentor', value: formatCount(overview.seniorAccountCount), description: 'Đang hoạt động', icon: ShieldCheck },
        ]}
      />
      <Card title="Hoạt động học tập" style={{ marginTop: 16 }}>
        <TotalsMetrics totals={overview.totals} studentLabel="SV có ghi danh hoặc hoạt động" />
        <LevelSummary totals={overview.totals} />
        <div>Hoạt động gần nhất: {formatDateTime(overview.totals?.lastActivityAt)}</div>
      </Card>
    </>
  );
}

// ---------------------------------------------------------------- Students

function StudentDetailDrawer({ studentId, range, onClose }) {
  const query = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'student', studentId, range.from, range.to],
    queryFn: ({ signal }) => learningStatisticsApi.student(studentId, range, { signal }),
    enabled: Boolean(studentId),
  });
  const student = query.data?.student;
  return (
    <Drawer
      open={Boolean(studentId)}
      onClose={onClose}
      size={1180}
      title={student ? `${student.studentCode || ''} ${student.studentName || ''}`.trim() : 'Sinh viên'}
    >
      <ErrorAlert error={query.error} />
      {student && (
        <Space wrap style={{ marginBottom: 12 }}>
          <span>Email: {student.email || '-'}</span>
          <span>Mức gần nhất: <LevelTag level={student.supportLevel} /></span>
          <span>Hoạt động gần nhất: {formatDateTime(student.lastActivityAt)}</span>
        </Space>
      )}
      <StudentCoursesTable rows={query.data?.courses} loading={query.isFetching} />
    </Drawer>
  );
}

const studentCsv = [
  { title: 'Mã SV', value: (row) => row.studentCode },
  { title: 'Họ tên', value: (row) => row.studentName },
  { title: 'Email', value: (row) => row.email },
  { title: 'Số môn', value: (row) => row.courseCount },
  { title: 'Câu hỏi', value: (row) => row.questionCount },
  { title: 'Đã trả lời', value: (row) => row.answeredCount },
  { title: 'Đúng', value: (row) => row.correctCount },
  { title: 'Sai', value: (row) => row.wrongCount },
  { title: 'Tỉ lệ đúng (%)', value: (row) => row.correctRate ?? '' },
  { title: 'Lượt học', value: (row) => row.sessionCount },
  { title: 'Nhờ giảng viên', value: (row) => row.escalationCount },
  { title: 'Mức gần nhất', value: (row) => levelLabel(row.supportLevel) },
  { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
];

function StudentsTab({ query, range, keyword, setKeyword }) {
  const [studentId, setStudentId] = useState('');
  const rows = (query.data || []).filter((row) => contains(keyword, row.studentCode, row.studentName, row.email));
  const columns = [
    { title: 'Mã SV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
    { title: 'Họ tên', dataIndex: 'studentName', sorter: byText((row) => row.studentName), render: (value, row) => value || row.studentId },
    { title: 'Email', dataIndex: 'email', render: (value) => value || '-' },
    { title: 'Số môn', dataIndex: 'courseCount', align: 'right', width: 80, render: formatCount },
    { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
    { title: 'Đúng / sai', key: 'answers', align: 'right', width: 100, render: (_, row) => `${formatCount(row.correctCount)} / ${formatCount(row.wrongCount)}` },
    { title: 'Tỉ lệ đúng', dataIndex: 'correctRate', width: 150, sorter: byNumber((row) => row.correctRate), render: (value) => <RateBar rate={value} /> },
    { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
    { title: 'Mức gần nhất', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
    { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
    {
      title: '', key: 'actions', width: 60, fixed: 'right',
      render: (_, row) => (
        <Tooltip title="Xem theo từng môn">
          <Button size="small" icon={<Eye size={14} />} onClick={() => setStudentId(row.studentId)} />
        </Tooltip>
      ),
    },
  ];
  return (
    <>
      <ErrorAlert error={query.error} />
      <SearchBox value={keyword} onChange={setKeyword} placeholder="Tìm mã SV, họ tên, email" />
      <Table
        rowKey="studentId"
        size="small"
        loading={query.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 1350 }}
        onRow={(row) => ({ onDoubleClick: () => setStudentId(row.studentId) })}
      />
      <StudentDetailDrawer key={studentId} studentId={studentId} range={range} onClose={() => setStudentId('')} />
    </>
  );
}

// ---------------------------------------------------------------- Teachers

const teacherCsv = [
  { title: 'Giảng viên', value: (row) => row.name },
  { title: 'Email', value: (row) => row.email },
  { title: 'Số lớp', value: (row) => row.classCount },
  { title: 'Các lớp', value: (row) => (row.classes || []).join(' ') },
  ...totalsCsvColumns((row) => row.totals || {}),
  { title: 'Câu được chuyển lên', value: (row) => row.escalationAssigned },
  { title: 'Đã xử lý', value: (row) => row.escalationResolved },
  { title: 'Đang mở', value: (row) => row.escalationOpen },
];

function TeachersTab({ query, keyword, setKeyword }) {
  const rows = (query.data || []).filter((row) => contains(keyword, row.name, row.email, ...(row.classes || [])));
  const columns = [
    {
      title: 'Giảng viên', key: 'teacher', sorter: byText((row) => row.name),
      render: (_, row) => <div><strong>{row.name || row.teacherId}</strong><div>{row.email}</div></div>,
    },
    {
      title: 'Lớp phụ trách', key: 'classes', width: 220,
      render: (_, row) => (row.classes?.length
        ? <Space size={[4, 4]} wrap>{row.classes.map((item) => <Tag key={item}>{item}</Tag>)}</Space>
        : <span>Chưa có lớp</span>),
    },
    {
      title: 'SV đã hỏi / tổng', key: 'students', align: 'right', width: 130,
      sorter: byNumber((row) => row.totals?.studentCount),
      render: (_, row) => `${formatCount(row.totals?.askedStudentCount)} / ${formatCount(row.totals?.studentCount)}`,
    },
    {
      title: 'Câu hỏi của SV', key: 'questions', align: 'right', width: 120,
      sorter: byNumber((row) => row.totals?.questionCount), render: (_, row) => formatCount(row.totals?.questionCount),
    },
    {
      title: 'Tỉ lệ đúng của SV', key: 'rate', width: 160,
      sorter: byNumber((row) => row.totals?.correctRate), render: (_, row) => <RateBar rate={row.totals?.correctRate} />,
    },
    { title: 'SV theo mức', key: 'levels', width: 250, render: (_, row) => <LevelTags levels={row.totals?.studentsByLevel} /> },
    {
      title: 'Câu chuyển lên (xử lý / mở)', key: 'escalations', align: 'right', width: 170,
      sorter: byNumber((row) => row.escalationAssigned),
      render: (_, row) => `${formatCount(row.escalationAssigned)} (${formatCount(row.escalationResolved)} / ${formatCount(row.escalationOpen)})`,
    },
  ];
  return (
    <>
      <ErrorAlert error={query.error} />
      <SearchBox value={keyword} onChange={setKeyword} placeholder="Tìm tên, email, lớp" />
      <Table
        rowKey="teacherId"
        size="small"
        loading={query.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, hideOnSinglePage: true }}
        scroll={{ x: 1300 }}
      />
    </>
  );
}

// ----------------------------------------------------------------- Seniors

const seniorCsv = [
  { title: 'Senior Mentor', value: (row) => row.name },
  { title: 'Email', value: (row) => row.email },
  { title: 'Duyệt câu trả lời AI', value: (row) => row.answerReviewsDecided },
  { title: 'Tri thức đã duyệt', value: (row) => row.knowledgeApproved },
  { title: 'Tri thức đã từ chối', value: (row) => row.knowledgeRejected },
  { title: 'Nhiệm vụ đánh giá đã tạo', value: (row) => row.expertTasksCreated },
  { title: 'Hoạt động gần nhất', value: (row) => formatDateTime(row.lastActivityAt) },
];

function SeniorsTab({ query, keyword, setKeyword }) {
  const rows = (query.data || []).filter((row) => contains(keyword, row.name, row.email));
  const columns = [
    {
      title: 'Senior Mentor', key: 'senior', sorter: byText((row) => row.name),
      render: (_, row) => <div><strong>{row.name || row.seniorId}</strong><div>{row.email}</div></div>,
    },
    { title: 'Duyệt câu trả lời AI', dataIndex: 'answerReviewsDecided', align: 'right', width: 160, sorter: byNumber((row) => row.answerReviewsDecided), render: formatCount },
    { title: 'Tri thức đã duyệt', dataIndex: 'knowledgeApproved', align: 'right', width: 150, sorter: byNumber((row) => row.knowledgeApproved), render: formatCount },
    { title: 'Tri thức đã từ chối', dataIndex: 'knowledgeRejected', align: 'right', width: 150, sorter: byNumber((row) => row.knowledgeRejected), render: formatCount },
    { title: 'Nhiệm vụ đánh giá đã tạo', dataIndex: 'expertTasksCreated', align: 'right', width: 190, sorter: byNumber((row) => row.expertTasksCreated), render: formatCount },
    { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
  ];
  return (
    <>
      <ErrorAlert error={query.error} />
      <SearchBox value={keyword} onChange={setKeyword} placeholder="Tìm tên, email" />
      <Table
        rowKey="seniorId"
        size="small"
        loading={query.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, hideOnSinglePage: true }}
        scroll={{ x: 1000 }}
      />
    </>
  );
}

// -------------------------------------------------------------------- Page

/**
 * Admin statistics: overview, courses, students, teachers and Senior Mentors.
 * Read-only. Accounts, courses, classes and enrollments are managed in the existing
 * "Tài khoản" and "Đào tạo" pages.
 */
export default function AdminLearningStatisticsPage() {
  const queryClient = useQueryClient();
  const [range, setRange] = useState({ from: '', to: '' });
  const [tab, setTab] = useState('overview');
  const [keywords, setKeywords] = useState({ students: '', teachers: '', seniors: '' });
  const setKeyword = (key) => (value) => setKeywords((current) => ({ ...current, [key]: value }));

  const overviewQuery = useStatistics('overview', learningStatisticsApi.overview, range, tab === 'overview');
  const coursesQuery = useStatistics('courses', learningStatisticsApi.courses, range, tab === 'courses');
  const studentsQuery = useStatistics('students', learningStatisticsApi.students, range, tab === 'students');
  const teachersQuery = useStatistics('teachers', learningStatisticsApi.teachers, range, tab === 'teachers');
  const seniorsQuery = useStatistics('seniors', learningStatisticsApi.seniors, range, tab === 'seniors');

  const exports = {
    courses: () => exportCourseRows(coursesQuery.data || []),
    students: () => downloadCsv('thong-ke-sinh-vien.csv', studentCsv, studentsQuery.data || []),
    teachers: () => downloadCsv('thong-ke-giang-vien.csv', teacherCsv, teachersQuery.data || []),
    seniors: () => downloadCsv('thong-ke-senior.csv', seniorCsv, seniorsQuery.data || []),
  };
  const exportData = { courses: coursesQuery.data, students: studentsQuery.data, teachers: teachersQuery.data, seniors: seniorsQuery.data }[tab];

  return (
    <div className="learning-statistics-page">
      <PageHeader
        eyebrow="Hệ thống"
        title="Thống kê học tập"
        description="Toàn hệ thống: theo môn, theo sinh viên, theo giảng viên và Senior Mentor. Lọc theo ngày và xuất CSV."
        actions={(
          <StatisticsToolbar
            range={range}
            onRangeChange={setRange}
            onRefresh={() => queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] })}
            onExport={exports[tab]}
            exportDisabled={!exportData?.length}
          />
        )}
      />
      <Tabs
        activeKey={tab}
        onChange={setTab}
        items={[
          { key: 'overview', label: TAB_LABELS.overview, children: <OverviewTab query={overviewQuery} /> },
          {
            key: 'courses',
            label: TAB_LABELS.courses,
            children: (
              <CourseStatisticsPanel
                range={range}
                rows={coursesQuery.data || []}
                loading={coursesQuery.isFetching}
                error={coursesQuery.error}
              />
            ),
          },
          {
            key: 'students',
            label: <span><Users size={14} style={{ verticalAlign: -2 }} /> {TAB_LABELS.students}</span>,
            children: <StudentsTab query={studentsQuery} range={range} keyword={keywords.students} setKeyword={setKeyword('students')} />,
          },
          {
            key: 'teachers',
            label: TAB_LABELS.teachers,
            children: <TeachersTab query={teachersQuery} keyword={keywords.teachers} setKeyword={setKeyword('teachers')} />,
          },
          {
            key: 'seniors',
            label: TAB_LABELS.seniors,
            children: <SeniorsTab query={seniorsQuery} keyword={keywords.seniors} setKeyword={setKeyword('seniors')} />,
          },
        ]}
      />
    </div>
  );
}
