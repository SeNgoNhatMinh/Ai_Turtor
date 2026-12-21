import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  Alert, Badge, Button, DatePicker, Input, Segmented, Select, Space, Table, Tabs, Tag,
} from 'antd';
import {
  BookOpen, Download, IdCard, Lock, RefreshCw, School, Upload, UserCheck,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import MetricStrip from '../../../components/common/MetricStrip';
import { getAccountRoleLabel } from '../../../constants/roles';
import { getUserFacingError } from '../../../services/apiClient';
import {
  byNumber, byText, downloadCsv, formatCount,
} from '../../learning-statistics/statisticsFormat';
import DeletedAccountsTab from '../management/DeletedAccountsTab';
import TempPasswordModal from '../users/components/TempPasswordModal';
import CourseDrawer from './CourseDrawer';
import PersonDrawer from './PersonDrawer';
import { formatDateTime, inDateRange } from './courseFormat';
import { ADMIN_OVERVIEW_TABS } from './overviewTabs';
import { useAdminCourses } from './useAdminCourses';
import { useAdminOverviewData, useCourseStudents, usePersonActions } from './useAdminOverview';
import './AdminOverview.css';

const dash = (value) => value || '-';
const count = (value) => (value === undefined || value === null ? '-' : formatCount(value));
const textOf = (row, keys) => keys.map((key) => row[key] || '').join(' ').toLowerCase();

const PERSON_STATUS = [
  { value: 'all', label: 'Tất cả' },
  { value: 'active', label: 'Đang hoạt động' },
  { value: 'locked', label: 'Đã khóa' },
];
/** What "working" means per staff tab: teachers teach a class, seniors did review or expert work. */
const STAFF_ACTIVITY = {
  teachers: {
    field: 'classCount', on: 'Đang dạy lớp', off: 'Chưa dạy lớp nào',
    hint: 'Giảng viên phụ trách ít nhất một lớp học phần.',
  },
  seniors: {
    field: 'seniorWork', on: 'Đang hỗ trợ chuyên môn', off: 'Chưa có việc chuyên môn',
    hint: 'Senior Mentor đã duyệt câu trả lời AI, duyệt tri thức hoặc tạo nhiệm vụ chuyên môn.',
  },
};

// Course filter values: students in at least one class or course, and students in none yet.
const IN_CLASS = '__in_class__';
const NO_CLASS = '__no_class__';
const CLASS_FILTERS = new Set([IN_CLASS, NO_CLASS]);

const PROFILE_FILTER = [
  { value: 'all', label: 'Hồ sơ: tất cả' },
  { value: 'has', label: 'Đã có hồ sơ' },
  { value: 'none', label: 'Chưa có hồ sơ' },
];

function personStatusTag(row) {
  return row.active ? <Tag color="green">Hoạt động</Tag> : <Tag color="red">Đã khóa</Tag>;
}

function nameCell(value, row) {
  return (
    <div className="admin-overview__name">
      <strong>{value || '-'}</strong>
      <small>{row.email}</small>
    </div>
  );
}

const profileColumn = {
  title: 'Hồ sơ', dataIndex: 'hasProfile', width: 100, render: (value) => (value ? <Tag color="green">Đã có</Tag> : <Tag>Chưa có</Tag>),
};
const auditColumns = [
  {
    title: 'Ngày tạo', dataIndex: 'accountCreatedAt', width: 150,
    sorter: byText((row) => row.accountCreatedAt), render: formatDateTime,
  },
  {
    title: 'Đăng nhập gần nhất', dataIndex: 'lastLoginAt', width: 160,
    sorter: byText((row) => row.lastLoginAt), render: formatDateTime,
  },
];
const accountColumn = { title: 'Tài khoản', dataIndex: 'active', width: 110, render: (_, row) => personStatusTag(row) };

// With a course chosen, "Câu hỏi" counts the questions asked to the AI in that course only.
const studentColumns = (courseId) => [
  { title: 'MSSV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: dash },
  { title: 'Họ tên', dataIndex: 'fullName', width: 230, sorter: byText((row) => row.fullName), render: nameCell },
  { title: 'Ngành', dataIndex: 'major', width: 170, responsive: ['xl'], render: dash },
  { title: 'Khóa', dataIndex: 'cohort', width: 70, responsive: ['xl'], render: dash },
  { title: 'Số môn học', dataIndex: 'courseCount', width: 100, align: 'right', sorter: byNumber((row) => row.courseCount), render: count },
  {
    title: courseId ? `Câu hỏi ${courseId}` : 'Câu hỏi',
    dataIndex: 'questionCount',
    width: 120,
    align: 'right',
    sorter: byNumber((row) => row.questionCount),
    render: count,
  },
  ...auditColumns,
  accountColumn,
  profileColumn,
];

const staffColumns = (withClasses) => [
  { title: 'Mã', dataIndex: 'staffCode', width: 100, sorter: byText((row) => row.staffCode), render: dash },
  { title: 'Họ tên', dataIndex: 'fullName', width: 230, sorter: byText((row) => row.fullName), render: nameCell },
  { title: 'Bộ môn', dataIndex: 'department', width: 170, responsive: ['xl'], render: dash },
  withClasses
    ? { title: 'Số lớp', dataIndex: 'classCount', width: 80, align: 'right', sorter: byNumber((row) => row.classCount), render: count }
    : {
      title: 'Việc chuyên môn', dataIndex: 'seniorWork', width: 130, align: 'right',
      sorter: byNumber((row) => row.seniorWork), render: count,
    },
  ...auditColumns,
  accountColumn,
  profileColumn,
];

const adminColumns = [
  { title: 'Họ tên', dataIndex: 'fullName', sorter: byText((row) => row.fullName), render: nameCell },
  ...auditColumns,
  accountColumn,
];

/** Profile columns an admin can add to the table; hidden by default so the table stays narrow. */
const EXTRA_COLUMNS = {
  students: [
    { key: 'currentTerm', title: 'Kỳ hiện tại', width: 110 },
    { key: 'academicStatus', title: 'Trạng thái học', width: 140 },
  ],
  staff: [
    { key: 'jobTitle', title: 'Chức danh', width: 140 },
    { key: 'degree', title: 'Học vị', width: 100 },
    { key: 'employmentStatus', title: 'Trạng thái làm việc', width: 150 },
  ],
};

/** Puts the chosen extra columns right after the profile columns (index `at`). */
function withExtras(columns, extras, chosen, at) {
  const added = extras
    .filter((item) => chosen.includes(item.key))
    .map((item) => ({ title: item.title, dataIndex: item.key, width: item.width, render: dash }));
  return [...columns.slice(0, at), ...added, ...columns.slice(at)];
}

function matchesPerson(row, { keyword, status, profile, created }, keys) {
  if (status === 'active' && !row.active) return false;
  if (status === 'locked' && row.active) return false;
  if (profile === 'has' && !row.hasProfile) return false;
  if (profile === 'none' && row.hasProfile) return false;
  if (!inDateRange(row.accountCreatedAt, created)) return false;
  return !keyword || textOf(row, ['fullName', 'email', ...keys]).includes(keyword);
}

function exportPeople(label, rows, courseId) {
  downloadCsv(`tai-khoan-${label}${courseId ? `-${courseId}` : ''}.csv`, [
    { title: 'Mã', value: (row) => row.studentCode || row.staffCode || '' },
    { title: 'Họ tên', value: (row) => row.fullName },
    { title: 'Email', value: (row) => row.email },
    { title: 'Vai trò', value: (row) => getAccountRoleLabel(row.role || 'STUDENT') },
    { title: 'Ngành / Bộ môn', value: (row) => row.major || row.department || '' },
    { title: 'Kỳ hiện tại', value: (row) => row.currentTerm || '' },
    { title: 'Trạng thái học', value: (row) => row.academicStatus || '' },
    { title: 'Chức danh', value: (row) => row.jobTitle || '' },
    { title: 'Học vị', value: (row) => row.degree || '' },
    { title: 'Trạng thái làm việc', value: (row) => row.employmentStatus || '' },
    { title: 'Số môn học', value: (row) => row.courseCount ?? '' },
    { title: 'Số lớp', value: (row) => row.classCount ?? '' },
    { title: courseId ? `Câu hỏi ${courseId}` : 'Câu hỏi', value: (row) => row.questionCount ?? '' },
    { title: 'Trạng thái', value: (row) => (row.active ? 'Hoạt động' : 'Đã khóa') },
    { title: 'Có hồ sơ', value: (row) => (row.hasProfile ? 'Có' : 'Không') },
    { title: 'Ngày tạo', value: (row) => formatDateTime(row.accountCreatedAt) },
    { title: 'Đăng nhập gần nhất', value: (row) => formatDateTime(row.lastLoginAt) },
  ], rows);
}

/**
 * The account page: summary cards, a tab per role with its count, search / status / created-date
 * filters, a table and a drawer that shows and manages one account. A student's course opens the
 * course drawer on the same page.
 * `tab` / `onTabChange` let the page keep the tab in the URL; without them the tab is local.
 * `selfId` is the signed-in admin: their own account cannot be locked, deleted or reset here.
 */
export default function AdminOverview({ tab: controlledTab, onTabChange, selfId = '' }) {
  const data = useAdminOverviewData();
  const courses = useAdminCourses();
  const actions = usePersonActions();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [localTab, setLocalTab] = useState(ADMIN_OVERVIEW_TABS[0]);
  const tab = controlledTab || localTab;
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('all');
  const [profile, setProfile] = useState('all');
  const [created, setCreated] = useState(null);
  const [courseFilter, setCourseFilter] = useState('');
  const [extraKeys, setExtraKeys] = useState([]);
  const [activity, setActivity] = useState('all');
  const [personId, setPersonId] = useState('');
  const [personTab, setPersonTab] = useState('');
  const [courseId, setCourseId] = useState('');
  const courseStudents = useCourseStudents(CLASS_FILTERS.has(courseFilter) ? '' : courseFilter);

  const people = [...data.students.rows, ...data.teachers.rows, ...data.seniors.rows, ...data.admins.rows];
  const person = people.find((row) => row.userId === personId) || null;
  const course = courses.rows.find((row) => row.courseId === courseId) || null;
  const text = keyword.trim().toLowerCase();

  const sections = {
    students: {
      label: 'Sinh viên',
      source: data.students,
      columns: withExtras(studentColumns(CLASS_FILTERS.has(courseFilter) ? '' : courseFilter), EXTRA_COLUMNS.students, extraKeys, 4),
      extras: EXTRA_COLUMNS.students,
      placeholder: 'Tìm MSSV, họ tên, email, ngành',
      keys: ['studentCode', 'major', 'cohort'],
    },
    teachers: {
      label: 'Giảng viên',
      source: data.teachers,
      columns: withExtras(staffColumns(true), EXTRA_COLUMNS.staff, extraKeys, 3),
      extras: EXTRA_COLUMNS.staff,
      placeholder: 'Tìm mã, họ tên, email, bộ môn',
      keys: ['staffCode', 'department'],
    },
    seniors: {
      label: 'Senior Mentor',
      source: data.seniors,
      columns: withExtras(staffColumns(false), EXTRA_COLUMNS.staff, extraKeys, 3),
      extras: EXTRA_COLUMNS.staff,
      placeholder: 'Tìm mã, họ tên, email, bộ môn',
      keys: ['staffCode', 'department'],
    },
    admins: {
      label: 'Quản trị viên',
      source: data.admins,
      columns: adminColumns,
      placeholder: 'Tìm họ tên hoặc email',
      keys: [],
      noProfile: true,
    },
  };
  const current = sections[tab] || sections.students;
  // A chosen course keeps only its students and puts their question count in that course.
  const filterByCourse = tab === 'students' && Boolean(courseFilter) && !CLASS_FILTERS.has(courseFilter);
  const noClassOnly = tab === 'students' && courseFilter === NO_CLASS;
  const inClassOnly = tab === 'students' && courseFilter === IN_CLASS;
  const inCourse = new Map((courseStudents.data?.students || []).map((row) => [row.studentId, row.questionCount]));
  const baseRows = filterByCourse
    ? current.source.rows.filter((row) => inCourse.has(row.userId)).map((row) => ({ ...row, questionCount: inCourse.get(row.userId) }))
    : current.source.rows.filter((row) => (noClassOnly ? row.courseCount === 0 : !inClassOnly || row.courseCount > 0));
  const tableLoading = current.source.query.isPending || (filterByCourse && courseStudents.isPending);
  const staffActivity = STAFF_ACTIVITY[tab];
  const isWorking = (row) => Number(row[staffActivity.field]) > 0;
  const isIdle = (row) => row[staffActivity.field] !== undefined && !isWorking(row);
  const rows = baseRows.filter((row) => matchesPerson(row, {
    keyword: text, status, profile: current.noProfile ? 'all' : profile, created,
  }, current.keys)
    && (!staffActivity || activity === 'all' || (activity === 'on' ? isWorking(row) : isIdle(row))));
  const shownCount = (source) => (source.query.isPending ? '…' : formatCount(source.rows.length));
  // The cards describe the open tab only; the tab badges already give each role's total.
  const tabCount = (test) => (tableLoading ? '…' : formatCount(baseRows.filter(test).length));
  const openPerson = (row) => {
    setPersonTab(filterByCourse ? 'courses' : '');
    setPersonId(row.userId);
  };
  const tabMetrics = [
    { key: 'active', label: 'Đang hoạt động', value: tabCount((row) => row.active), icon: UserCheck },
    { key: 'locked', label: 'Đã khóa', value: tabCount((row) => !row.active), icon: Lock },
    ...(current.noProfile ? [] : [
      { key: 'noProfile', label: 'Chưa có hồ sơ', value: tabCount((row) => !row.hasProfile), icon: IdCard },
    ]),
    ...(tab === 'students' && !filterByCourse ? [
      { key: 'inClass', label: 'Đang học', value: tabCount((row) => row.courseCount > 0), icon: BookOpen },
      { key: 'noClass', label: 'Chưa vào lớp nào', value: tabCount((row) => row.courseCount === 0), icon: School },
    ] : []),
    ...(staffActivity ? [
      { key: 'working', label: staffActivity.on, value: tabCount(isWorking), icon: BookOpen },
      { key: 'idle', label: staffActivity.off, value: tabCount(isIdle), icon: School },
    ] : []),
  ];

  const changeTab = (key) => {
    setLocalTab(key);
    onTabChange?.(key);
    setKeyword('');
    setStatus('all');
    setProfile('all');
    setCreated(null);
    setCourseFilter('');
    setExtraKeys([]);
    setActivity('all');
  };
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['admin'] });
    queryClient.invalidateQueries({ queryKey: ['learning-statistics'] });
  };

  const tabsBar = (
    <Tabs
      activeKey={tab}
      onChange={changeTab}
      items={[
        ...Object.entries(sections).map(([key, section]) => ({
          key,
          label: (
            <span className="admin-overview__tab">
              {section.label}
              <Badge
                count={shownCount(section.source)}
                overflowCount={1_000_000}
                showZero
                className="admin-overview__count"
              />
            </span>
          ),
        })),
        { key: 'deleted', label: <span className="admin-overview__tab">Đã xóa</span> },
      ]}
    />
  );

  if (tab === 'deleted') {
    return (
      <div className="admin-overview">
        {tabsBar}
        <DeletedAccountsTab />
      </div>
    );
  }

  return (
    <div className="admin-overview">
      {tabsBar}

      <MetricStrip ariaLabel={`Tài khoản ${current.label.toLowerCase()}`} items={tabMetrics} maxColumns={5} />

      {current.source.query.error && (
        <Alert
          type="error"
          showIcon
          className="admin-overview__alert"
          title={getUserFacingError(current.source.query.error, `Không tải được danh sách ${current.label.toLowerCase()}.`)}
        />
      )}
      {filterByCourse && courseStudents.error && (
        <Alert
          type="error"
          showIcon
          className="admin-overview__alert"
          title={getUserFacingError(courseStudents.error, `Không tải được sinh viên của môn ${courseFilter}.`)}
        />
      )}
      {data.statsError && (
        <Alert
          type="warning"
          showIcon
          className="admin-overview__alert"
          title="Chưa tải được số liệu học tập; các cột số môn và số lớp có thể trống."
        />
      )}

      <div className="admin-overview__toolbar">
        <Space wrap>
          <Input.Search
            allowClear
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            placeholder={current.placeholder}
            className="admin-overview__search"
          />
          {tab === 'students' && (
            <Select
              allowClear
              showSearch
              value={courseFilter || undefined}
              onChange={(value) => setCourseFilter(value || '')}
              placeholder="Lọc theo môn"
              optionFilterProp="label"
              loading={courses.query.isPending}
              options={[
                { value: IN_CLASS, label: 'Đang học (đã vào lớp)' },
                { value: NO_CLASS, label: 'Chưa vào lớp nào' },
                ...courses.rows.map((row) => ({
                  value: row.courseId,
                  label: row.courseName ? `${row.courseId} - ${row.courseName}` : row.courseId,
                })),
              ]}
              className="admin-overview__course-filter"
              aria-label="Lọc theo môn"
            />
          )}
          <Segmented value={status} onChange={setStatus} options={PERSON_STATUS} />
          {staffActivity && (
            <Select
              aria-label="Lọc theo hoạt động"
              value={activity}
              onChange={setActivity}
              options={[
                { value: 'all', label: 'Hoạt động: tất cả' },
                { value: 'on', label: staffActivity.on },
                { value: 'off', label: staffActivity.off },
              ]}
              className="admin-overview__profile-filter"
            />
          )}
          {!current.noProfile && (
            <Select
              value={profile}
              onChange={setProfile}
              options={PROFILE_FILTER}
              className="admin-overview__profile-filter"
              aria-label="Lọc theo hồ sơ"
            />
          )}
          <DatePicker.RangePicker
            value={created}
            onChange={setCreated}
            format="DD/MM/YYYY"
            placeholder={['Tạo từ ngày', 'đến ngày']}
            allowClear
          />
        </Space>
        <Space wrap>
          {current.extras && (
            <Select
              mode="multiple"
              aria-label="Thêm cột"
              placeholder="Thêm cột"
              value={extraKeys}
              onChange={setExtraKeys}
              options={current.extras.map((item) => ({ value: item.key, label: item.title }))}
              maxTagCount="responsive"
              allowClear
              className="admin-overview__columns"
            />
          )}
          <span className="admin-overview__shown">{formatCount(rows.length)} / {formatCount(baseRows.length)}</span>
          <Button icon={<RefreshCw size={14} />} onClick={refresh}>Làm mới</Button>
          <Button icon={<Download size={14} />} onClick={() => exportPeople(tab, rows, filterByCourse ? courseFilter : '')} disabled={!rows.length}>Xuất CSV</Button>
          {tab === 'students' && (
            <Button icon={<Upload size={14} />} onClick={() => navigate('/admin/academic/import')}>Nhập từ Excel</Button>
          )}
        </Space>
      </div>

      <Table
        rowKey="userId"
        size="middle"
        className="admin-overview__table"
        loading={tableLoading}
        columns={current.columns}
        dataSource={rows}
        pagination={{ pageSize: 20, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], hideOnSinglePage: true }}
        onRow={(row) => ({
          onClick: () => openPerson(row),
          onKeyDown: (event) => { if (event.key === 'Enter') openPerson(row); },
          tabIndex: 0,
          className: 'admin-overview__row',
        })}
        scroll={{ x: 1000 }}
        locale={{ emptyText: tableLoading ? 'Đang tải...' : 'Không có dữ liệu phù hợp.' }}
      />
      <p className="admin-overview__hint">
        {filterByCourse && `Cột "Câu hỏi ${courseFilter}" là số lần sinh viên hỏi gia sư AI trong môn này. Bấm vào một dòng để xem từng môn.`}
        {inClassOnly && 'Sinh viên đã được ghi danh vào ít nhất một lớp hoặc đã hỏi gia sư AI ở ít nhất một môn.'}
        {noClassOnly && 'Sinh viên chưa được ghi danh vào lớp nào và chưa hỏi gia sư AI ở môn nào. Ghi danh ở Học vụ > Ghi danh hoặc Import sinh viên.'}
        {tab === 'students' && !filterByCourse && !noClassOnly && !inClassOnly && 'Bấm vào một dòng để xem chi tiết và quản lý tài khoản. Cột "Câu hỏi" là tổng số lần hỏi gia sư AI.'}
        {staffActivity && `"${staffActivity.on}": ${staffActivity.hint} Bấm vào một dòng để xem chi tiết và quản lý tài khoản.`}
        {tab === 'admins' && 'Bấm vào một dòng để xem chi tiết và quản lý tài khoản.'}
      </p>

      <PersonDrawer
        key={personId}
        person={person}
        initialTab={personTab}
        isSelf={Boolean(selfId) && personId === selfId}
        actions={actions}
        onClose={() => setPersonId('')}
        onOpenCourse={setCourseId}
      />
      <CourseDrawer
        key={courseId}
        course={course}
        onClose={() => setCourseId('')}
        onOpenStudent={(studentId) => { setCourseId(''); setPersonTab('courses'); setPersonId(studentId); }}
      />
      <TempPasswordModal reset={actions.passwordReset} onClose={actions.closePasswordReset} />
    </div>
  );
}
