import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, DatePicker, Form, Input, Modal, Segmented, Select, Space, Table, Tag, message,
} from 'antd';
import {
  BookOpen, Download, MessageSquare, Plus, RefreshCw, Sparkles, Users,
} from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import MetricStrip from '../../../components/common/MetricStrip';
import StatusLabel from '../../../components/common/StatusLabel';
import { adminAcademicApi } from '../../../services/adminAcademicApi';
import { getUserFacingError } from '../../../services/apiClient';
import { studentProfileApi } from '../../../services/studentProfileApi';
import {
  STATISTICS_QUERY_ROOT, byNumber, byText, downloadCsv, formatCount,
} from '../../learning-statistics/statisticsFormat';
import { ADMIN_STUDENT_PROFILES_KEY } from '../../student/profile/useStudentProfileDetails';
import TempPasswordModal from '../users/components/TempPasswordModal';
import AuditCell from './AuditCell';
import CourseDrawer, { AiCompletion } from './CourseDrawer';
import CourseFields from './CourseFields';
import PersonDrawer from './PersonDrawer';
import { COURSE_STATUS_OPTIONS, formatDateTime, inDateRange } from './courseFormat';
import { useAdminCourses } from './useAdminCourses';
import { usePersonActions } from './useAdminOverview';
import './AdminOverview.css';

const count = (value) => (value === undefined || value === null ? '-' : formatCount(value));

const COVERAGE = [
  { value: 'all', label: 'Tất cả' },
  { value: 'studied', label: 'Có sinh viên học' },
  { value: 'empty', label: 'Chưa có sinh viên' },
  { value: 'noSyllabus', label: 'Chưa có syllabus' },
];

const columns = [
  { title: 'Mã môn', dataIndex: 'courseId', width: 110, fixed: 'left', sorter: byText((row) => row.courseId) },
  { title: 'Tên môn học', dataIndex: 'courseName', width: 220, sorter: byText((row) => row.courseName), render: (value) => value || '-' },
  { title: 'Tín chỉ', dataIndex: 'credits', width: 80, align: 'right', sorter: byNumber((row) => row.credits), render: (value) => value ?? '-' },
  { title: 'Số lớp', dataIndex: 'classCount', width: 80, align: 'right', sorter: byNumber((row) => row.classCount), render: count },
  { title: 'SV đang học', dataIndex: 'studentCount', width: 110, align: 'right', sorter: byNumber((row) => row.studentCount), render: count },
  { title: 'Câu hỏi', dataIndex: 'questionCount', width: 90, align: 'right', sorter: byNumber((row) => row.questionCount), render: count },
  {
    title: 'AI trả lời hoàn thành',
    dataIndex: 'aiCompletionRate',
    width: 170,
    sorter: byNumber((row) => row.aiCompletionRate),
    render: (value, row) => <AiCompletion rate={value} answered={row.aiAnsweredCount} requests={row.aiRequestCount} />,
  },
  {
    title: 'Syllabus',
    dataIndex: 'description',
    width: 100,
    render: (value) => (value ? <Tag color="green">Đã có</Tag> : <Tag color="orange">Chưa có</Tag>),
  },
  {
    title: 'Khởi tạo',
    dataIndex: 'createdAt',
    width: 170,
    sorter: byText((row) => row.createdAt),
    render: (value, row) => <AuditCell name={row.createdByName} time={value} />,
  },
  { title: 'Trạng thái', dataIndex: 'status', width: 140, render: (value) => <StatusLabel status={value || 'ACTIVE'} /> },
];

/** Why people were left out of the student counts, as returned by the statistics overview. */
const UNLINKED_LABELS = {
  LOCKED_STUDENT: 'sinh viên bị khóa',
  TEACHER: 'giảng viên dùng thử gia sư AI',
  SENIOR_MENTOR: 'Senior Mentor dùng thử gia sư AI',
  ADMIN: 'quản trị viên dùng thử gia sư AI',
  DELETED: 'tài khoản đã xóa',
  NO_ACCOUNT: 'mã không còn tài khoản nào',
};

function unlinkedText(reasons = {}) {
  const parts = Object.entries(reasons || {})
    .filter(([, value]) => value > 0)
    .map(([key, value]) => `${formatCount(value)} ${UNLINKED_LABELS[key] || key}`);
  return parts.length ? parts.join(', ') : 'không rõ';
}

function exportCourses(rows) {
  downloadCsv('mon-hoc.csv', [
    { title: 'Mã môn', value: (row) => row.courseId },
    { title: 'Tên môn', value: (row) => row.courseName },
    { title: 'Tín chỉ', value: (row) => row.credits },
    { title: 'Trạng thái', value: (row) => row.status || 'ACTIVE' },
    { title: 'Số lớp', value: (row) => row.classCount },
    { title: 'SV đang học', value: (row) => row.studentCount },
    { title: 'SV đã hỏi gia sư AI', value: (row) => row.askedStudentCount },
    { title: 'Câu hỏi', value: (row) => row.questionCount },
    { title: 'Yêu cầu AI', value: (row) => row.aiRequestCount },
    { title: 'AI trả lời', value: (row) => row.aiAnsweredCount },
    { title: 'AI hoàn thành (%)', value: (row) => row.aiCompletionRate ?? '' },
    { title: 'Có syllabus', value: (row) => (row.description ? 'Có' : 'Không') },
    { title: 'Ngày tạo', value: (row) => formatDateTime(row.createdAt) },
    { title: 'Người tạo', value: (row) => row.createdByName || '' },
    { title: 'Cập nhật', value: (row) => formatDateTime(row.updatedAt) },
    { title: 'Người cập nhật', value: (row) => row.updatedByName || '' },
  ], rows);
}

function AddCourseModal({ open, onClose, existingIds }) {
  const queryClient = useQueryClient();
  const [form] = Form.useForm();
  const [saving, setSaving] = useState(false);
  const submit = async (values) => {
    setSaving(true);
    try {
      await adminAcademicApi.createCourse({ ...values, courseId: values.courseId.trim() });
      message.success('Đã thêm môn học.');
      form.resetFields();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.adminCourses() }),
        queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] }),
      ]);
      onClose();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không thể thêm môn học.'));
    } finally {
      setSaving(false);
    }
  };
  return (
    <Modal
      title="Thêm môn học"
      open={open}
      width={720}
      onCancel={onClose}
      okText="Thêm"
      cancelText="Hủy"
      confirmLoading={saving}
      onOk={() => form.submit()}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={submit}
        initialValues={{ credits: 3, status: 'ACTIVE' }}
      >
        <CourseFields
          withId
          idRules={[{
            validator: (_, value) => (existingIds.has(String(value || '').trim().toUpperCase())
              ? Promise.reject(new Error('Mã môn học đã tồn tại.'))
              : Promise.resolve()),
          }]}
        />
      </Form>
    </Modal>
  );
}

/**
 * The admin course page: summary cards, a filterable table of every course with its learning
 * counts and AI answer rate, and a drawer to see who created / approved it, edit or delete it.
 */
export default function AdminCourses() {
  const data = useAdminCourses();
  const actions = usePersonActions();
  const queryClient = useQueryClient();
  const [keyword, setKeyword] = useState('');
  const [coverage, setCoverage] = useState('all');
  const [status, setStatus] = useState('');
  const [created, setCreated] = useState(null);
  const [courseId, setCourseId] = useState('');
  const [personId, setPersonId] = useState('');
  const [adding, setAdding] = useState(false);

  // Student profiles are only needed when a student is opened from a course.
  const students = useQuery({
    queryKey: ADMIN_STUDENT_PROFILES_KEY,
    queryFn: ({ signal }) => studentProfileApi.adminList({ signal }),
    enabled: Boolean(personId),
    staleTime: 30_000,
  });
  const person = (students.data || []).find((row) => row.userId === personId) || null;

  const text = keyword.trim().toLowerCase();
  const rows = data.rows.filter((row) => {
    if (coverage === 'studied' && !(row.studentCount > 0)) return false;
    if (coverage === 'empty' && row.studentCount > 0) return false;
    if (coverage === 'noSyllabus' && row.description) return false;
    if (status && (row.status || 'ACTIVE') !== status) return false;
    if (!inDateRange(row.createdAt, created)) return false;
    return !text || `${row.courseId} ${row.courseName || ''} ${row.createdByName || ''}`.toLowerCase().includes(text);
  });
  const course = data.rows.find((row) => row.courseId === courseId) || null;
  const overview = data.overview;
  const ai = overview?.ai;
  const noSyllabus = data.rows.filter((row) => !row.description).length;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: queryKeys.adminCourses() });
    queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] });
  };

  return (
    <div className="admin-overview">
      <MetricStrip
        ariaLabel="Tổng quan môn học"
        items={[
          {
            key: 'courses',
            label: 'Môn học',
            value: data.query.isPending ? '…' : formatCount(data.rows.length),
            description: `${formatCount(noSyllabus)} môn chưa có syllabus`,
            icon: BookOpen,
          },
          {
            key: 'students',
            label: 'Sinh viên đang học',
            value: overview ? formatCount(overview.totals?.studentCount) : '-',
            description: overview ? `${formatCount(overview.totals?.askedStudentCount)} SV đã hỏi gia sư AI` : undefined,
            icon: Users,
          },
          {
            key: 'questions',
            label: 'Câu hỏi đã hỏi',
            value: overview ? formatCount(overview.totals?.questionCount) : '-',
            description: overview ? `${formatCount(overview.totals?.sessionCount)} lượt học` : undefined,
            icon: MessageSquare,
          },
          {
            key: 'ai',
            label: 'AI trả lời hoàn thành',
            value: ai?.completionRate === null || ai?.completionRate === undefined ? '-' : `${ai.completionRate}%`,
            description: ai ? `${formatCount(ai.answeredCount)} / ${formatCount(ai.requestCount)} yêu cầu có gắn môn` : undefined,
            icon: Sparkles,
          },
        ]}
      />

      {overview?.unlinkedStudentCount > 0 && (
        <Alert
          type="info"
          showIcon
          className="admin-overview__alert"
          title={`${formatCount(overview.unlinkedStudentCount)} người có ghi danh hoặc đã hỏi gia sư AI nhưng không được tính là sinh viên đang học.`}
          description={`Gồm: ${unlinkedText(overview.unlinkedByReason)}. Số sinh viên ở đây khớp với trang Tài khoản.`}
        />
      )}
      {data.query.error && (
        <Alert type="error" showIcon className="admin-overview__alert" title={getUserFacingError(data.query.error, 'Không tải được danh sách môn học.')} />
      )}
      {data.statsError && (
        <Alert
          type="warning"
          showIcon
          className="admin-overview__alert"
          title="Chưa tải được số liệu học tập; các cột số lớp, sinh viên, câu hỏi và AI có thể trống."
        />
      )}

      <div className="admin-overview__toolbar">
        <Space wrap>
          <Input.Search
            allowClear
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            placeholder="Tìm mã, tên môn hoặc người tạo"
            className="admin-overview__search"
          />
          <Segmented value={coverage} onChange={setCoverage} options={COVERAGE} />
          <Select
            value={status}
            onChange={setStatus}
            className="admin-overview__select"
            options={[{ value: '', label: 'Mọi trạng thái' }, ...COURSE_STATUS_OPTIONS]}
            aria-label="Trạng thái"
          />
          <DatePicker.RangePicker
            value={created}
            onChange={setCreated}
            format="DD/MM/YYYY"
            placeholder={['Tạo từ ngày', 'đến ngày']}
            allowClear
          />
        </Space>
        <Space wrap>
          <span className="admin-overview__shown">{formatCount(rows.length)} / {formatCount(data.rows.length)}</span>
          <Button icon={<RefreshCw size={14} />} onClick={refresh}>Làm mới</Button>
          <Button icon={<Download size={14} />} onClick={() => exportCourses(rows)} disabled={!rows.length}>Xuất CSV</Button>
          <Button type="primary" icon={<Plus size={14} />} onClick={() => setAdding(true)}>Thêm môn học</Button>
        </Space>
      </div>

      <Table
        rowKey="courseId"
        size="middle"
        className="admin-overview__table"
        loading={data.query.isPending}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, showSizeChanger: true, pageSizeOptions: ['20', '50', '100'], hideOnSinglePage: true }}
        onRow={(row) => ({
          onClick: () => setCourseId(row.courseId),
          onKeyDown: (event) => { if (event.key === 'Enter') setCourseId(row.courseId); },
          tabIndex: 0,
          className: 'admin-overview__row',
        })}
        scroll={{ x: 1300 }}
        locale={{ emptyText: data.query.isPending ? 'Đang tải...' : 'Không có môn học phù hợp.' }}
      />
      <p className="admin-overview__hint">Bấm vào một môn để xem thông tin, người tạo, phê duyệt, chỉnh sửa hoặc xóa.</p>

      <CourseDrawer
        key={courseId}
        course={course}
        onClose={() => setCourseId('')}
        onOpenStudent={setPersonId}
      />
      <PersonDrawer
        key={personId}
        person={person}
        initialTab="courses"
        actions={actions}
        onClose={() => setPersonId('')}
        onOpenCourse={(id) => { setPersonId(''); setCourseId(id); }}
      />
      <AddCourseModal
        open={adding}
        onClose={() => setAdding(false)}
        existingIds={new Set(data.rows.map((row) => String(row.courseId).toUpperCase()))}
      />
      <TempPasswordModal reset={actions.passwordReset} onClose={actions.closePasswordReset} />
    </div>
  );
}
