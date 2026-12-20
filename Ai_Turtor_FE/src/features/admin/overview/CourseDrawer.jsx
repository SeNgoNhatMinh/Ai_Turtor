import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Descriptions, Drawer, Dropdown, Form, Input, Progress, Select, Space, Table, Tabs, Tag, Tooltip, message,
} from 'antd';
import { MoreHorizontal, Save, Trash2 } from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { confirmDanger } from '../../../components/common/confirmDialog';
import MetricStrip from '../../../components/common/MetricStrip';
import StatusLabel from '../../../components/common/StatusLabel';
import { adminAcademicApi } from '../../../services/adminAcademicApi';
import { getUserFacingError } from '../../../services/apiClient';
import { learningStatisticsApi } from '../../../services/learningStatisticsApi';
import { courseDetailKey } from './useAdminOverview';
import { LevelTag } from '../../learning-statistics/StatisticsParts';
import {
  STATISTICS_QUERY_ROOT, byNumber, byText, formatCount,
} from '../../learning-statistics/statisticsFormat';
import AuditCell from './AuditCell';
import CourseFields from './CourseFields';
import { GUIDE_STATUS, formatDateTime } from './courseFormat';
import { COURSE_COUNT_KEYS } from './useAdminCourses';

const NO_CLASS = '__no_class__';
const NO_CLASS_HINT = 'Sinh viên đã hỏi gia sư AI trong môn này nhưng không có trong lớp nào của môn.';
const studentName = (row) => row.studentName || row.email || row.studentCode || row.studentId;

const studentColumns = [
  { title: 'MSSV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
  { title: 'Họ tên', dataIndex: 'studentName', sorter: byText((row) => row.studentName), render: (value, row) => studentName(row) },
  {
    title: 'Lớp',
    dataIndex: 'classId',
    width: 110,
    sorter: byText((row) => row.classId),
    render: (value) => value || <Tooltip title={NO_CLASS_HINT}><span className="admin-muted">Không có lớp</span></Tooltip>,
  },
  { title: 'Câu hỏi', dataIndex: 'questionCount', align: 'right', width: 90, sorter: byNumber((row) => row.questionCount), render: formatCount },
  { title: 'Lượt học', dataIndex: 'sessionCount', align: 'right', width: 90, sorter: byNumber((row) => row.sessionCount), render: formatCount },
  { title: 'Mức hiện tại', dataIndex: 'supportLevel', width: 130, render: (value) => <LevelTag level={value} /> },
  { title: 'Hoạt động gần nhất', dataIndex: 'lastActivityAt', width: 160, sorter: byText((row) => row.lastActivityAt), render: formatDateTime },
];

/** Share of AI tutor requests the AI answered, as a bar with "answered / requests" under it. */
export function AiCompletion({ rate, answered, requests }) {
  if (rate === null || rate === undefined) {
    return <span className="admin-muted">Chưa có yêu cầu</span>;
  }
  return (
    <div className="admin-ai-rate">
      <Progress percent={rate} size="small" status={rate >= 80 ? 'success' : rate >= 50 ? 'normal' : 'exception'} format={(value) => `${value}%`} />
      <small>{formatCount(answered)} / {formatCount(requests)} yêu cầu</small>
    </div>
  );
}

const who = (name, time) => <AuditCell name={name} time={time} />;

/**
 * The students of one course: count per class, filter by class, search, and remove a student
 * from a class. Removing deletes only the class enrollment; the AI tutor history stays.
 */
function CourseStudents({ courseId, rows, loading, onOpenStudent, onChanged }) {
  const [classId, setClassId] = useState();
  const [search, setSearch] = useState('');

  const classOptions = useMemo(() => {
    const counts = new Map();
    let noClass = 0;
    rows.forEach((row) => {
      if (row.classId) counts.set(row.classId, (counts.get(row.classId) || 0) + 1);
      else noClass += 1;
    });
    const options = [...counts.entries()]
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([id, count]) => ({ value: id, label: `${id} (${formatCount(count)} SV)` }));
    if (noClass) options.push({ value: NO_CLASS, label: `Không có lớp (${formatCount(noClass)} SV)` });
    return options;
  }, [rows]);

  const term = search.trim().toLowerCase();
  const shown = rows.filter((row) => {
    if (classId === NO_CLASS ? row.classId : classId && row.classId !== classId) return false;
    if (!term) return true;
    return [row.studentCode, row.studentName, row.email].some((value) => value?.toLowerCase().includes(term));
  });

  const askRemove = (row) => confirmDanger({
    title: `Xóa ${studentName(row)} khỏi lớp ${row.classId}?`,
    content: `Sinh viên sẽ không còn trong lớp ${row.classId} của môn ${courseId}. Lịch sử hỏi gia sư AI của sinh viên vẫn được giữ lại.`,
    okText: 'Xóa khỏi lớp',
    onOk: async () => {
      try {
        await adminAcademicApi.removeStudentFromClass(courseId, row.classId, row.studentId);
        message.success('Đã xóa sinh viên khỏi lớp.');
        await onChanged();
      } catch (error) {
        message.error(getUserFacingError(error, 'Không xóa được sinh viên khỏi lớp.'));
      }
    },
  });

  const columns = [
    ...studentColumns,
    {
      title: '',
      key: 'remove',
      width: 56,
      fixed: 'right',
      render: (_, row) => (row.classId ? (
        <Tooltip title="Xóa khỏi lớp">
          <Button
            type="text"
            danger
            size="small"
            aria-label={`Xóa ${studentName(row)} khỏi lớp ${row.classId}`}
            icon={<Trash2 size={14} />}
            onClick={(event) => {
              event.stopPropagation();
              askRemove(row);
            }}
          />
        </Tooltip>
      ) : null),
    },
  ];

  const filtered = Boolean(classId || term);
  return (
    <div className="admin-course-students">
      <div className="admin-course-students__bar">
        <strong>
          {filtered
            ? `${formatCount(shown.length)} / ${formatCount(rows.length)} sinh viên`
            : `Tổng ${formatCount(rows.length)} sinh viên`}
        </strong>
        <Select
          allowClear
          placeholder="Tất cả lớp"
          aria-label="Lọc theo lớp"
          value={classId}
          onChange={setClassId}
          options={classOptions}
          style={{ minWidth: 200 }}
        />
        <Input
          allowClear
          placeholder="Tìm MSSV, họ tên, email"
          aria-label="Tìm sinh viên trong môn"
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          style={{ width: 240 }}
        />
      </div>
      <Table
        rowKey={(row) => `${row.studentId}-${row.classId || ''}`}
        size="small"
        loading={loading}
        columns={columns}
        dataSource={shown}
        pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 820 }}
        onRow={(row) => ({ onClick: () => onOpenStudent?.(row.studentId), className: 'admin-overview__row' })}
        locale={{
          emptyText: loading
            ? 'Đang tải...'
            : filtered ? 'Không có sinh viên nào khớp bộ lọc.' : 'Chưa có sinh viên nào học môn này.',
        }}
      />
    </div>
  );
}

function CourseSummary({ course, detail }) {
  const info = detail?.info;
  const ai = detail?.course?.ai;
  const totals = detail?.course?.totals;
  const guide = info?.guideStatus ? GUIDE_STATUS[info.guideStatus] : null;
  const hasSyllabus = info ? info.hasSyllabus : Boolean(course.description);

  return (
    <div className="admin-course-summary">
      <MetricStrip
        ariaLabel="Số liệu môn học"
        items={[
          { key: 'students', label: 'Sinh viên đang học', value: formatCount(totals?.studentCount ?? course.studentCount) },
          { key: 'classes', label: 'Số lớp', value: formatCount(detail?.course?.classCount ?? course.classCount) },
          {
            key: 'questions',
            label: 'Câu hỏi đã hỏi',
            value: formatCount(totals?.questionCount ?? course.questionCount),
            description: `${formatCount(totals?.askedStudentCount ?? course.askedStudentCount)} SV đã hỏi gia sư AI`,
          },
          {
            key: 'ai',
            label: 'AI trả lời hoàn thành',
            value: ai?.completionRate === null || ai?.completionRate === undefined ? '-' : `${ai.completionRate}%`,
            description: ai ? `${formatCount(ai.answeredCount)} / ${formatCount(ai.requestCount)} yêu cầu` : undefined,
          },
        ]}
      />

      <Descriptions
        title="Thông tin môn học"
        size="small"
        bordered
        column={{ xs: 1, md: 2 }}
        items={[
          { key: 'id', label: 'Mã môn', children: course.courseId },
          { key: 'name', label: 'Tên môn', children: course.courseName || '-' },
          { key: 'credits', label: 'Số tín chỉ', children: course.credits ?? '-' },
          { key: 'status', label: 'Trạng thái', children: <StatusLabel status={course.status || 'ACTIVE'} /> },
          {
            key: 'syllabus',
            label: 'Syllabus',
            children: hasSyllabus ? <Tag color="green">Đã có</Tag> : <Tag color="orange">Chưa có</Tag>,
          },
          { key: 'created', label: 'Khởi tạo', children: who(info?.createdByName ?? course.createdByName, info?.createdAt ?? course.createdAt) },
          { key: 'updated', label: 'Cập nhật lần cuối', children: who(info?.updatedByName ?? course.updatedByName, info?.updatedAt ?? course.updatedAt) },
        ]}
      />

      <Descriptions
        title="Phê duyệt"
        size="small"
        bordered
        column={{ xs: 1, md: 2 }}
        items={[
          {
            key: 'guide',
            label: 'Hướng dẫn học từ syllabus',
            children: guide ? <Tag color={guide.color}>{guide.label}</Tag> : <Tag>Chưa tạo</Tag>,
          },
          { key: 'guideCreated', label: 'Tạo lúc', children: formatDateTime(info?.guideCreatedAt) },
          {
            key: 'guideReviewer',
            label: 'Người phê duyệt',
            children: info?.guideReviewedAt || info?.guideReviewedByName
              ? who(info.guideReviewedByName, info.guideReviewedAt)
              : '-',
          },
          {
            key: 'materials',
            label: 'Học liệu đã duyệt',
            children: info ? `${formatCount(info.approvedMaterialCount)} / ${formatCount(info.materialCount)}` : '-',
          },
          {
            key: 'materialReviewer',
            label: 'Duyệt học liệu gần nhất',
            span: 2,
            children: info?.lastApprovedAt ? who(info.lastApprovedByName, info.lastApprovedAt) : '-',
          },
        ]}
      />
    </div>
  );
}

/**
 * One course: summary with who created, changed and approved it, the edit form and the students
 * who study it. The drawer is keyed by course id, so the form starts from the course it opened for.
 */
export default function CourseDrawer({ course, onClose, onOpenStudent }) {
  const queryClient = useQueryClient();
  const [form] = Form.useForm();
  const [saving, setSaving] = useState(false);
  const [dirty, setDirty] = useState(false);
  const [tab, setTab] = useState('summary');
  const courseId = course?.courseId;

  const detailQuery = useQuery({
    queryKey: courseDetailKey(courseId),
    queryFn: ({ signal }) => learningStatisticsApi.course(courseId, {}, { signal }),
    enabled: Boolean(courseId),
  });

  if (!course) return null;
  const detail = detailQuery.data;
  const storedValues = {
    courseId: course.courseId,
    courseName: course.courseName,
    credits: course.credits,
    status: course.status || 'ACTIVE',
    description: course.description,
  };

  const reload = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.adminCourses() }),
    queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] }),
    queryClient.invalidateQueries({ queryKey: ['admin', 'academic', 'enrollments'] }),
  ]);

  const save = async (values) => {
    setSaving(true);
    try {
      const stored = Object.fromEntries(Object.entries(course).filter(([key]) => !COURSE_COUNT_KEYS.includes(key)));
      await adminAcademicApi.updateCourse(course.courseId, { ...stored, ...values, courseId: course.courseId });
      message.success('Đã lưu môn học.');
      setDirty(false);
      await reload();
      setTab('summary');
    } catch (error) {
      message.error(getUserFacingError(error, 'Không thể lưu môn học.'));
    } finally {
      setSaving(false);
    }
  };

  const askDelete = () => confirmDanger({
    title: `Xóa môn ${course.courseId}?`,
    content: 'Môn học cùng lớp học phần, ghi danh và học liệu của môn sẽ bị xóa. Không thể hoàn tác.',
    okText: 'Xóa môn học',
    onOk: async () => {
      try {
        await adminAcademicApi.deleteCourse(course.courseId, { cascade: true });
        message.success('Đã xóa môn học.');
        await reload();
        onClose();
      } catch (error) {
        message.error(getUserFacingError(error, 'Không thể xóa môn học.'));
      }
    },
  });

  const studentCount = detail?.course?.totals?.studentCount ?? course.studentCount;
  const tabs = [
    {
      key: 'summary',
      label: 'Tổng quan',
      children: (
        <>
          {detailQuery.error && (
            <Alert
              type="warning"
              showIcon
              className="admin-overview__alert"
              title={getUserFacingError(detailQuery.error, 'Chưa tải được số liệu và lịch sử phê duyệt của môn.')}
            />
          )}
          <CourseSummary course={course} detail={detail} />
        </>
      ),
    },
    {
      key: 'edit',
      label: 'Chỉnh sửa',
      children: (
        <Form
          form={form}
          layout="vertical"
          initialValues={storedValues}
          onFinish={save}
          onValuesChange={() => setDirty(true)}
        >
          <CourseFields />
          <Space>
            <Button type="primary" htmlType="submit" icon={<Save size={14} />} loading={saving} disabled={!dirty}>
              Lưu thay đổi
            </Button>
            <Button
              disabled={!dirty || saving}
              onClick={() => {
                form.setFieldsValue(storedValues);
                setDirty(false);
              }}
            >
              Hủy
            </Button>
          </Space>
        </Form>
      ),
    },
    {
      key: 'students',
      label: `Sinh viên (${formatCount(studentCount)})`,
      children: (
        <CourseStudents
          courseId={course.courseId}
          rows={detail?.students || []}
          loading={detailQuery.isPending}
          onOpenStudent={onOpenStudent}
          onChanged={reload}
        />
      ),
    },
  ];

  return (
    <Drawer
      open
      size={900}
      onClose={onClose}
      title={(
        <Space wrap size={8}>
          <span>{course.courseId}</span>
          <span>{course.courseName}</span>
          <StatusLabel status={course.status || 'ACTIVE'} />
        </Space>
      )}
      extra={(
        <Dropdown
          trigger={['click']}
          menu={{ items: [{ key: 'delete', label: 'Xóa môn học', danger: true, icon: <Trash2 size={14} /> }], onClick: askDelete }}
        >
          <Button aria-label="Thao tác khác" icon={<MoreHorizontal size={16} />} />
        </Dropdown>
      )}
    >
      <Tabs activeKey={tab} onChange={setTab} items={tabs} />
    </Drawer>
  );
}
