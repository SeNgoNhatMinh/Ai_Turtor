import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import {
  Alert, Button, Drawer, Input, Space, Table, Tabs, Tag, Tooltip,
} from 'antd';
import { Eye, MessageSquare, Users } from 'lucide-react';
import PageHeader from '../../components/common/PageHeader';
import { semestersApi } from '../../services/adminManagementApi';
import { getUserFacingError } from '../../services/apiClient';
import { SEMESTERS_KEY } from '../admin/management/managementQueries';
import { learningStatisticsApi } from '../../services/learningStatisticsApi';
import AttentionPanel from './AttentionPanel';
import CourseStatisticsPanel from './CourseStatisticsPanel';
import { courseCsvColumns } from './courseInsights';
import InsightsOverview from './InsightsOverview';
import MessageStudentModal from './MessageStudentModal';
import { attentionCsv, quizCourseCsv, studentsToLookAt } from './practiceStatistics';
import { previousRange } from './periodCompare';
import QuizPracticePanel from './QuizPracticePanel';
import ReplyTimePanel from './ReplyTimePanel';
import { LevelTag, LevelTags, StatisticsToolbar } from './StatisticsParts';
import StudentCoursesTable from './StudentCoursesTable';
import StudentTimeline from './StudentTimeline';
import {
  STATISTICS_QUERY_ROOT, STATISTICS_STALE_MS, byNumber, byText, downloadCsv, formatCount, formatDateTime,
  levelLabel, statisticsKey, totalsCsvColumns,
} from './statisticsFormat';
import { formatPercent, percent } from './statisticsMath';
import './StatisticsPrint.css';

const TAB_LABELS = {
  overview: 'Tổng quan',
  attention: 'Cần chú ý',
  courses: 'Theo môn',
  quizzes: 'Quiz luyện tập',
  students: 'Sinh viên',
  teachers: 'Giảng viên',
  seniors: 'Senior Mentor',
};

function useStatistics(key, loader, range, enabled = true) {
  return useQuery({
    queryKey: statisticsKey(key, range),
    staleTime: STATISTICS_STALE_MS,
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

// ---------------------------------------------------------------- Students

function StudentDetailDrawer({ studentId, range, onClose }) {
  const [messaging, setMessaging] = useState(false);
  const query = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'student', studentId, range.from, range.to],
    staleTime: STATISTICS_STALE_MS,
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
      extra={student && <Button icon={<MessageSquare size={14} />} onClick={() => setMessaging(true)}>Nhắn sinh viên</Button>}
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
      <StudentTimeline studentId={studentId} range={range} />
      {messaging && <MessageStudentModal student={student} onClose={() => setMessaging(false)} />}
    </Drawer>
  );
}

const studentCsv = [
  { title: 'Mã SV', value: (row) => row.studentCode },
  { title: 'Họ tên', value: (row) => row.studentName },
  { title: 'Email', value: (row) => row.email },
  { title: 'Số môn', value: (row) => row.courseCount },
  { title: 'Câu hỏi', value: (row) => row.questionCount },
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
    { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
    { title: 'Nhờ giảng viên', dataIndex: 'escalationCount', align: 'right', width: 120, sorter: byNumber((row) => row.escalationCount), render: formatCount },
    { title: 'Mức gần nhất', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
    { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 170, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
    {
      title: '', key: 'actions', width: 60, fixed: 'right',
      render: (_, row) => (
        <Tooltip title="Xem theo từng môn">
          <Button size="small" aria-label={`Xem ${row.studentName || row.studentCode || 'sinh viên'} theo từng môn`} icon={<Eye size={14} />} onClick={() => setStudentId(row.studentId)} />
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
        scroll={{ x: 1200 }}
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

function TeachersTab({ query, replyQuery, keyword, setKeyword }) {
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
      title: <Tooltip title="SV đã hỏi gia sư AI / SV trong các lớp">Tỉ lệ SV dùng AI</Tooltip>, key: 'adoption', align: 'right', width: 130,
      sorter: byNumber((row) => percent(row.totals?.askedStudentCount, row.totals?.studentCount)),
      render: (_, row) => formatPercent(percent(row.totals?.askedStudentCount, row.totals?.studentCount)),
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
      <ReplyTimePanel query={replyQuery} keyword={keyword} />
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
  // The tab is in the address (?tab=teachers), so the admin home page can link to it.
  const [params, setParams] = useSearchParams();
  const tab = TAB_LABELS[params.get('tab')] ? params.get('tab') : 'overview';
  const setTab = (next) => setParams(next === 'overview' ? {} : { tab: next }, { replace: true });
  const [keywords, setKeywords] = useState({ students: '', teachers: '', seniors: '' });
  const [attentionStudentId, setAttentionStudentId] = useState('');
  const setKeyword = (key) => (value) => setKeywords((current) => ({ ...current, [key]: value }));

  const insightsQuery = useStatistics('insights', learningStatisticsApi.insights, range, tab === 'overview' || tab === 'courses');
  // The same number of days just before the range, for "so với kỳ trước" on the overview.
  const previous = previousRange(range);
  const previousQuery = useStatistics('insights', learningStatisticsApi.insights,
    previous || { from: '', to: '' }, tab === 'overview' && Boolean(previous));
  const studentsQuery = useStatistics('students', learningStatisticsApi.students, range, tab === 'students');
  // Loaded with the overview too, so the tab shows how many students need a look.
  const attentionQuery = useStatistics('attention', learningStatisticsApi.attention, range, tab === 'overview' || tab === 'attention');
  const quizzesQuery = useStatistics('quizzes', learningStatisticsApi.quizzes, range, tab === 'quizzes');
  const teachersQuery = useStatistics('teachers', learningStatisticsApi.teachers, range, tab === 'teachers');
  const replyTimesQuery = useStatistics('reply-times', learningStatisticsApi.replyTimes, range, tab === 'teachers');
  const seniorsQuery = useStatistics('seniors', learningStatisticsApi.seniors, range, tab === 'seniors');
  // Terms only fill the date range; without them the page still works with plain dates.
  const semestersQuery = useQuery({
    queryKey: SEMESTERS_KEY,
    queryFn: ({ signal }) => semestersApi.list({ signal }),
    staleTime: 60_000,
    retry: false,
  });

  const exports = {
    attention: () => downloadCsv('sinh-vien-can-chu-y.csv', attentionCsv, attentionQuery.data?.students || []),
    courses: () => downloadCsv('thong-ke-theo-mon.csv', courseCsvColumns, insightsQuery.data?.courses || []),
    quizzes: () => downloadCsv('quiz-luyen-tap-theo-mon.csv', quizCourseCsv, quizzesQuery.data?.courses || []),
    students: () => downloadCsv('thong-ke-sinh-vien.csv', studentCsv, studentsQuery.data || []),
    teachers: () => downloadCsv('thong-ke-giang-vien.csv', teacherCsv, teachersQuery.data || []),
    seniors: () => downloadCsv('thong-ke-senior.csv', seniorCsv, seniorsQuery.data || []),
  };
  const exportData = {
    attention: attentionQuery.data?.students,
    courses: insightsQuery.data?.courses,
    quizzes: quizzesQuery.data?.courses,
    students: studentsQuery.data,
    teachers: teachersQuery.data,
    seniors: seniorsQuery.data,
  }[tab];
  // Only students who have learned; the "Chưa dùng AI" list is often most of the school.
  const attentionCount = attentionQuery.data ? studentsToLookAt(attentionQuery.data.students).length : undefined;

  return (
    <div className="learning-statistics-page">
      <PageHeader
        eyebrow="Hệ thống"
        title="Thống kê học tập"
        description="Hệ thống được dùng thế nào, gia sư AI trả lời có tốt không, sinh viên có tiến bộ không và ai cần được để ý. Lọc theo ngày, xem theo môn, quiz, sinh viên, giảng viên và xuất CSV."
        actions={(
          <StatisticsToolbar
            range={range}
            onRangeChange={setRange}
            semesters={semestersQuery.data?.filter((term) => term.startDate && term.endDate)}
            onRefresh={() => queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] })}
            onExport={exports[tab]}
            exportDisabled={!exportData?.length}
            onPrint={tab === 'overview' ? () => window.print() : undefined}
            printDisabled={!insightsQuery.data}
          />
        )}
      />
      <Tabs
        activeKey={tab}
        onChange={setTab}
        items={[
          {
            key: 'overview',
            label: TAB_LABELS.overview,
            children: (
              <>
                <ErrorAlert error={insightsQuery.data ? insightsQuery.error : null} />
                <InsightsOverview query={insightsQuery} range={range} previous={{ range: previous, query: previousQuery }} />
              </>
            ),
          },
          {
            key: 'attention',
            label: attentionCount === undefined ? TAB_LABELS.attention : `${TAB_LABELS.attention} (${formatCount(attentionCount)})`,
            children: <AttentionPanel query={attentionQuery} onOpenStudent={setAttentionStudentId} initialReason={params.get('reason')} />,
          },
          {
            key: 'courses',
            label: TAB_LABELS.courses,
            children: (
              <CourseStatisticsPanel
                range={range}
                rows={insightsQuery.data?.courses || []}
                loading={insightsQuery.isFetching}
                error={insightsQuery.error}
              />
            ),
          },
          {
            key: 'quizzes',
            label: TAB_LABELS.quizzes,
            children: <QuizPracticePanel query={quizzesQuery} />,
          },
          {
            key: 'students',
            label: <span><Users size={14} style={{ verticalAlign: -2 }} /> {TAB_LABELS.students}</span>,
            children: <StudentsTab query={studentsQuery} range={range} keyword={keywords.students} setKeyword={setKeyword('students')} />,
          },
          {
            key: 'teachers',
            label: TAB_LABELS.teachers,
            children: <TeachersTab query={teachersQuery} replyQuery={replyTimesQuery} keyword={keywords.teachers} setKeyword={setKeyword('teachers')} />,
          },
          {
            key: 'seniors',
            label: TAB_LABELS.seniors,
            children: <SeniorsTab query={seniorsQuery} keyword={keywords.seniors} setKeyword={setKeyword('seniors')} />,
          },
        ]}
      />
      <StudentDetailDrawer
        key={attentionStudentId}
        studentId={attentionStudentId}
        range={range}
        onClose={() => setAttentionStudentId('')}
      />
    </div>
  );
}
