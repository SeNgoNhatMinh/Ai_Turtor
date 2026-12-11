import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Card, Drawer, Form, Input, Modal, Select, Space, Statistic, Table, Tag, Tooltip,
} from 'antd';
import { Pencil, Plus, RefreshCw, Trash2, BarChart3 } from 'lucide-react';
import PageHeader from '../../components/common/PageHeader';
import { confirmDanger } from '../../components/common/confirmDialog';
import { getUserFacingError } from '../../services/apiClient';
import { adminAcademicApi } from '../../services/adminAcademicApi';
import { subjectGroupApi } from '../../services/subjectGroupApi';

/** Same order and colours everywhere on this page. */
const LEVELS = [
  { key: 'HIGH_SUPPORT', label: 'Hỗ trợ cao', color: 'volcano' },
  { key: 'STANDARD', label: 'Tiêu chuẩn', color: 'blue' },
  { key: 'CHALLENGE', label: 'Thử thách', color: 'green' },
  { key: 'UNKNOWN', label: 'Chưa xác định', color: 'default' },
];

const QUERY_ROOT = 'subject-groups';
const formatCount = (value) => new Intl.NumberFormat('vi-VN').format(Number(value) || 0);
const formatDateTime = (value) => (value ? new Date(value).toLocaleString('vi-VN') : '-');

function LevelTags({ levels = {} }) {
  return (
    <Space size={[4, 4]} wrap>
      {LEVELS.map(({ key, label, color }) => (
        <Tag key={key} color={color}>{label}: {formatCount(levels[key])}</Tag>
      ))}
    </Space>
  );
}

function GroupFormModal({ open, initial, courses, saving, onCancel, onSubmit }) {
  const [form] = Form.useForm();
  const courseOptions = useMemo(() => courses.map((course) => ({
    value: course.courseId,
    label: course.courseName ? `${course.courseId} - ${course.courseName}` : course.courseId,
  })), [courses]);

  return (
    <Modal
      open={open}
      title={initial?.id ? 'Sửa nhóm môn' : 'Thêm nhóm môn'}
      okText={initial?.id ? 'Lưu' : 'Tạo'}
      cancelText="Hủy"
      confirmLoading={saving}
      onCancel={onCancel}
      onOk={() => form.submit()}
      destroyOnHidden
      afterOpenChange={(visible) => {
        if (visible) {
          form.setFieldsValue({
            code: initial?.code || '',
            name: initial?.name || '',
            description: initial?.description || '',
            courseIds: initial?.courseIds || [],
          });
        }
      }}
    >
      <Form form={form} layout="vertical" onFinish={onSubmit}>
        <Form.Item
          name="code"
          label="Mã nhóm môn"
          rules={[
            { required: true, message: 'Nhập mã nhóm môn' },
            { pattern: /^[A-Za-z0-9_\- ]{2,40}$/, message: '2-40 ký tự: chữ, số, _ hoặc -' },
          ]}
        >
          <Input placeholder="VD: LAP_TRINH" maxLength={40} />
        </Form.Item>
        <Form.Item name="name" label="Tên nhóm môn" rules={[{ required: true, message: 'Nhập tên nhóm môn' }]}>
          <Input placeholder="VD: Nhóm môn lập trình" maxLength={120} />
        </Form.Item>
        <Form.Item name="description" label="Mô tả">
          <Input.TextArea rows={3} maxLength={1000} />
        </Form.Item>
        <Form.Item
          name="courseIds"
          label="Các môn trong nhóm"
          rules={[{ required: true, type: 'array', min: 1, message: 'Chọn ít nhất 1 môn' }]}
        >
          <Select mode="multiple" options={courseOptions} placeholder="Chọn môn học" optionFilterProp="label" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

function GroupDetailDrawer({ groupId, range, onClose }) {
  const detailQuery = useQuery({
    queryKey: [QUERY_ROOT, 'statistics', groupId, range.from, range.to],
    queryFn: ({ signal }) => subjectGroupApi.statistics(groupId, range, { signal }),
    enabled: Boolean(groupId),
  });
  const stats = detailQuery.data;
  const columns = [
    {
      title: 'Môn học',
      key: 'course',
      render: (_, row) => (
        <div>
          <strong>{row.courseId}</strong>
          {row.courseName && row.courseName !== row.courseId && <div>{row.courseName}</div>}
        </div>
      ),
    },
    { title: 'Lượt học', dataIndex: 'totalSessions', align: 'right', render: formatCount },
    { title: 'Hoàn thành', dataIndex: 'completedSessions', align: 'right', render: formatCount },
    { title: 'Người học', dataIndex: 'learnerCount', align: 'right', render: formatCount },
    { title: 'Đã ghi danh', dataIndex: 'enrolledCount', align: 'right', render: formatCount },
    { title: 'Số học sinh theo mức', key: 'levels', render: (_, row) => <LevelTags levels={row.studentsByLevel} /> },
    { title: 'Lần học gần nhất', dataIndex: 'lastSessionAt', render: formatDateTime },
  ];

  return (
    <Drawer
      open={Boolean(groupId)}
      onClose={onClose}
      size={980}
      title={stats ? `${stats.code} - ${stats.name}` : 'Thống kê nhóm môn'}
    >
      {detailQuery.isError && (
        <Alert type="error" showIcon title={getUserFacingError(detailQuery.error, 'Không tải được thống kê.')} />
      )}
      {stats && (
        <Space orientation="vertical" size="large" style={{ width: '100%' }}>
          <Space size="large" wrap>
            <Statistic title="Lượt học" value={stats.totalSessions} formatter={formatCount} />
            <Statistic title="Hoàn thành" value={stats.completedSessions} formatter={formatCount} />
            <Statistic title="Người học" value={stats.learnerCount} formatter={formatCount} />
            <Statistic title="Đã ghi danh" value={stats.enrolledCount} formatter={formatCount} />
          </Space>
          <div>
            <div style={{ marginBottom: 8 }}>Số học sinh theo mức (mức của buổi học gần nhất):</div>
            <LevelTags levels={stats.studentsByLevel} />
          </div>
          <Table
            rowKey="courseId"
            size="small"
            loading={detailQuery.isFetching}
            columns={columns}
            dataSource={stats.courses || []}
            pagination={false}
            scroll={{ x: 900 }}
          />
        </Space>
      )}
    </Drawer>
  );
}

/**
 * Subject groups ("nhóm môn"): full CRUD plus learning statistics.
 * Used by Teacher, Senior Mentor and Admin workspaces.
 */
export default function SubjectGroupsPage({ triggerToast }) {
  const queryClient = useQueryClient();
  const [range, setRange] = useState({ from: '', to: '' });
  const [editing, setEditing] = useState(null);
  const [saving, setSaving] = useState(false);
  const [detailId, setDetailId] = useState('');

  const groupsQuery = useQuery({
    queryKey: [QUERY_ROOT, 'list'],
    queryFn: ({ signal }) => subjectGroupApi.list({ signal }),
  });
  const statsQuery = useQuery({
    queryKey: [QUERY_ROOT, 'statistics', 'all', range.from, range.to],
    queryFn: ({ signal }) => subjectGroupApi.statisticsForAll(range, { signal }),
  });
  const coursesQuery = useQuery({
    queryKey: [QUERY_ROOT, 'courses'],
    queryFn: ({ signal }) => adminAcademicApi.getCourses({ signal }),
    staleTime: 60_000,
  });

  const rows = useMemo(() => {
    const statsById = new Map((statsQuery.data || []).map((item) => [item.groupId, item]));
    return (groupsQuery.data || []).map((group) => ({ ...group, stats: statsById.get(group.id) || null }));
  }, [groupsQuery.data, statsQuery.data]);
  const totalSessions = rows.reduce((sum, row) => sum + (Number(row.stats?.totalSessions) || 0), 0);

  const refresh = () => queryClient.invalidateQueries({ queryKey: [QUERY_ROOT] });

  const save = async (values) => {
    setSaving(true);
    try {
      if (editing?.id) {
        await subjectGroupApi.update(editing.id, values);
        triggerToast?.('Đã cập nhật nhóm môn.', 'success');
      } else {
        await subjectGroupApi.create(values);
        triggerToast?.('Đã tạo nhóm môn.', 'success');
      }
      setEditing(null);
      refresh();
    } catch (error) {
      triggerToast?.(getUserFacingError(error, 'Không lưu được nhóm môn.'), 'error');
    } finally {
      setSaving(false);
    }
  };

  const remove = (group) => confirmDanger({
    title: `Xóa nhóm môn ${group.code}?`,
    content: 'Chỉ xóa nhóm môn. Môn học, buổi học và dữ liệu sinh viên vẫn giữ nguyên.',
    onOk: async () => {
      try {
        await subjectGroupApi.remove(group.id);
        triggerToast?.('Đã xóa nhóm môn.', 'success');
        if (detailId === group.id) setDetailId('');
        refresh();
      } catch (error) {
        triggerToast?.(getUserFacingError(error, 'Không xóa được nhóm môn.'), 'error');
      }
    },
  });

  const columns = [
    {
      title: 'Nhóm môn',
      key: 'group',
      render: (_, row) => (
        <div>
          <strong>{row.code}</strong>
          <div>{row.name}</div>
        </div>
      ),
    },
    {
      title: 'Môn học',
      key: 'courses',
      render: (_, row) => (
        <Space size={[4, 4]} wrap>
          {(row.courseIds || []).map((courseId) => <Tag key={courseId}>{courseId}</Tag>)}
        </Space>
      ),
    },
    {
      title: 'Lượt học',
      key: 'sessions',
      align: 'right',
      render: (_, row) => formatCount(row.stats?.totalSessions),
    },
    {
      title: 'Người học / ghi danh',
      key: 'learners',
      align: 'right',
      render: (_, row) => `${formatCount(row.stats?.learnerCount)} / ${formatCount(row.stats?.enrolledCount)}`,
    },
    {
      title: 'Số học sinh theo mức',
      key: 'levels',
      render: (_, row) => <LevelTags levels={row.stats?.studentsByLevel} />,
    },
    {
      title: '',
      key: 'actions',
      width: 150,
      render: (_, row) => (
        <Space>
          <Tooltip title="Xem thống kê">
            <Button size="small" icon={<BarChart3 size={14} />} onClick={() => setDetailId(row.id)} />
          </Tooltip>
          <Tooltip title="Sửa">
            <Button size="small" icon={<Pencil size={14} />} onClick={() => setEditing(row)} />
          </Tooltip>
          <Tooltip title="Xóa">
            <Button size="small" danger icon={<Trash2 size={14} />} onClick={() => remove(row)} />
          </Tooltip>
        </Space>
      ),
    },
  ];

  const loadError = groupsQuery.error || statsQuery.error;

  return (
    <div className="subject-groups-page">
      <PageHeader
        title="Thống kê nhóm môn"
        description="Quản lý nhóm môn, xem lượt học, số người học và số học sinh ở từng mức hỗ trợ."
        actions={(
          <Space wrap>
            <Input
              type="date"
              aria-label="Từ ngày"
              value={range.from}
              onChange={(event) => setRange((current) => ({ ...current, from: event.target.value }))}
            />
            <Input
              type="date"
              aria-label="Đến ngày"
              value={range.to}
              onChange={(event) => setRange((current) => ({ ...current, to: event.target.value }))}
            />
            <Button icon={<RefreshCw size={14} />} onClick={refresh}>Làm mới</Button>
            <Button type="primary" icon={<Plus size={14} />} onClick={() => setEditing({})}>Thêm nhóm môn</Button>
          </Space>
        )}
      />

      {loadError && (
        <Alert
          type="error"
          showIcon
          style={{ marginBottom: 16 }}
          title={getUserFacingError(loadError, 'Không tải được nhóm môn.')}
        />
      )}

      <Card style={{ marginBottom: 16 }}>
        <Space size="large" wrap>
          <Statistic title="Số nhóm môn" value={rows.length} formatter={formatCount} />
          <Statistic title="Tổng lượt học" value={totalSessions} formatter={formatCount} />
        </Space>
      </Card>

      <Table
        rowKey="id"
        loading={groupsQuery.isLoading || statsQuery.isFetching}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 10, hideOnSinglePage: true }}
        scroll={{ x: 900 }}
        locale={{ emptyText: 'Chưa có nhóm môn. Bấm "Thêm nhóm môn" để tạo.' }}
      />

      <GroupFormModal
        open={Boolean(editing)}
        initial={editing}
        courses={coursesQuery.data || []}
        saving={saving}
        onCancel={() => setEditing(null)}
        onSubmit={save}
      />

      <GroupDetailDrawer groupId={detailId} range={range} onClose={() => setDetailId('')} />
    </div>
  );
}
