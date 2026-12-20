import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Descriptions, Drawer, Dropdown, Form, Progress, Space, Table, Tabs, Tag, message,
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
import CourseFields from './CourseFields';
import { GUIDE_STATUS, formatDateTime } from './courseFormat';
import { COURSE_COUNT_KEYS } from './useAdminCourses';

const UNKNOWN = 'Không ghi nhận';

const studentColumns = [
  { title: 'MSSV', dataIndex: 'studentCode', width: 110, sorter: byText((row) => row.studentCode), render: (value) => value || '-' },
  { title: 'Họ tên', dataIndex: 'studentName', sorter: byText((row) => row.studentName), render: (value, row) => value || row.email || row.studentId },
  { title: 'Lớp', dataIndex: 'classId', width: 90, render: (value) => value || '-' },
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

function who(name, time) {
  if (!name && !time) return UNKNOWN;
  return (
    <span className="admin-audit">
      <strong>{name || UNKNOWN}</strong>
      {time && <small>{formatDateTime(time)}</small>}
    </span>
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
            description: `${formatCount(totals?.askedStudentCount ?? course.askedStudentCount)} SV đã hỏi AI Tutor`,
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
        <Table
          rowKey={(row) => `${row.studentId}-${row.classId || ''}`}
          size="small"
          loading={detailQuery.isPending}
          columns={studentColumns}
          dataSource={detail?.students || []}
          pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
          scroll={{ x: 760 }}
          onRow={(row) => ({ onClick: () => onOpenStudent?.(row.studentId), className: 'admin-overview__row' })}
          locale={{ emptyText: detailQuery.isPending ? 'Đang tải...' : 'Chưa có sinh viên nào học môn này.' }}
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
