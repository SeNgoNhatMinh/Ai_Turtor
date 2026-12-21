import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Checkbox, DatePicker, Form, Input, Modal, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import dayjs from 'dayjs';
import { Megaphone, Pencil, Plus, Trash2 } from 'lucide-react';
import MetricStrip from '../../../components/common/MetricStrip';
import PageHeader from '../../../components/common/PageHeader';
import { confirmDanger } from '../../../components/common/confirmDialog';
import { adminAcademicApi } from '../../../services/adminAcademicApi';
import { getUserFacingError } from '../../../services/apiClient';
import { announcementsApi } from '../../../services/adminManagementApi';
import { formatDateTime } from '../overview/courseFormat';
import {
  ANNOUNCEMENT_STATUS, AUDIENCE_LABELS, ROLE_OPTIONS, byLine, matches, roleLabel, toLocalDateTime,
} from './managementFormat';
import { ANNOUNCEMENTS_KEY, MY_ANNOUNCEMENTS_KEY } from './managementQueries';
import './AdminManagement.css';

function audienceDetail(row) {
  if (row.audience === 'ROLE') return (row.roles || []).map(roleLabel).join(', ');
  if (row.audience === 'COURSE') return `Môn ${row.courseId}`;
  if (row.audience === 'CLASS') return `Lớp ${row.classId}, môn ${row.courseId}`;
  return '';
}

function AnnouncementForm({ editing, open, saving, onCancel, onSave }) {
  const [form] = Form.useForm();
  const audience = Form.useWatch('audience', form);
  const courseId = Form.useWatch('courseId', form);
  const courses = useQuery({
    queryKey: ['admin', 'courses', 'options'],
    queryFn: ({ signal }) => adminAcademicApi.getCourses({ signal }),
    enabled: open && (audience === 'COURSE' || audience === 'CLASS'),
    staleTime: 60_000,
  });
  const classes = useQuery({
    queryKey: ['admin', 'academic', 'class-sections', courseId || 'none'],
    queryFn: ({ signal }) => adminAcademicApi.getClassSections(courseId, { signal }),
    enabled: open && audience === 'CLASS' && Boolean(courseId),
    staleTime: 30_000,
  });
  const initial = editing
    ? {
      ...editing,
      publishAt: editing.publishAt ? dayjs(editing.publishAt) : null,
      expireAt: editing.expireAt ? dayjs(editing.expireAt) : null,
    }
    : { audience: 'ALL', roles: [], publishAt: null, expireAt: null };

  return (
    <Modal
      open={open}
      title={editing ? 'Sửa thông báo' : 'Tạo thông báo'}
      okText={editing ? 'Lưu' : 'Đăng thông báo'}
      cancelText="Hủy"
      confirmLoading={saving}
      onCancel={onCancel}
      onOk={() => form.submit()}
      width={640}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={initial}
        preserve={false}
        onFinish={(values) => onSave({
          title: values.title.trim(),
          content: values.content.trim(),
          audience: values.audience,
          roles: values.audience === 'ROLE' ? values.roles : null,
          courseId: ['COURSE', 'CLASS'].includes(values.audience) ? values.courseId : null,
          classId: values.audience === 'CLASS' ? values.classId : null,
          publishAt: toLocalDateTime(values.publishAt),
          expireAt: toLocalDateTime(values.expireAt),
        })}
      >
        <Form.Item name="title" label="Tiêu đề" rules={[{ required: true, whitespace: true, message: 'Nhập tiêu đề.' }]}>
          <Input maxLength={150} showCount placeholder="Ví dụ: Bảo trì hệ thống tối thứ Bảy" />
        </Form.Item>
        <Form.Item name="content" label="Nội dung" rules={[{ required: true, whitespace: true, message: 'Nhập nội dung.' }]}>
          <Input.TextArea maxLength={5000} showCount autoSize={{ minRows: 4, maxRows: 10 }} />
        </Form.Item>
        <Form.Item name="audience" label="Người nhận" rules={[{ required: true, message: 'Chọn người nhận.' }]}>
          <Select options={Object.entries(AUDIENCE_LABELS).map(([value, label]) => ({ value, label }))} />
        </Form.Item>
        {audience === 'ROLE' && (
          <Form.Item name="roles" label="Vai trò" rules={[{ required: true, type: 'array', min: 1, message: 'Chọn ít nhất một vai trò.' }]}>
            <Checkbox.Group options={ROLE_OPTIONS} />
          </Form.Item>
        )}
        {(audience === 'COURSE' || audience === 'CLASS') && (
          <Form.Item name="courseId" label="Môn học" rules={[{ required: true, message: 'Chọn môn học.' }]}>
            <Select
              showSearch
              optionFilterProp="label"
              loading={courses.isPending && courses.fetchStatus !== 'idle'}
              onChange={() => form.setFieldValue('classId', undefined)}
              options={(courses.data || []).map((course) => ({
                value: course.courseId,
                label: course.courseName ? `${course.courseId} - ${course.courseName}` : course.courseId,
              }))}
            />
          </Form.Item>
        )}
        {audience === 'CLASS' && (
          <Form.Item name="classId" label="Lớp học phần" rules={[{ required: true, message: 'Chọn lớp.' }]}>
            <Select
              showSearch
              disabled={!courseId}
              placeholder={courseId ? 'Chọn lớp' : 'Chọn môn trước'}
              loading={classes.isPending && classes.fetchStatus !== 'idle'}
              options={(classes.data || []).map((row) => ({ value: row.classId, label: row.classId }))}
            />
          </Form.Item>
        )}
        <Space size="middle" wrap>
          <Form.Item name="publishAt" label="Đăng lúc" extra="Để trống: đăng ngay.">
            <DatePicker showTime={{ format: 'HH:mm' }} format="DD/MM/YYYY HH:mm" />
          </Form.Item>
          <Form.Item
            name="expireAt"
            label="Hết hạn lúc"
            extra="Để trống: hiện đến khi xóa."
            dependencies={['publishAt']}
            rules={[({ getFieldValue }) => ({
              validator: (_, value) => {
                const start = getFieldValue('publishAt') || dayjs();
                return !value || value.isAfter(start)
                  ? Promise.resolve()
                  : Promise.reject(new Error('Phải sau thời điểm đăng.'));
              },
            })]}
          >
            <DatePicker showTime={{ format: 'HH:mm' }} format="DD/MM/YYYY HH:mm" />
          </Form.Item>
        </Space>
      </Form>
    </Modal>
  );
}

/** "Thông báo": notices to everyone, a role, a course or a class, shown at the top of the web app. */
export default function AnnouncementsPage() {
  const queryClient = useQueryClient();
  const list = useQuery({ queryKey: ANNOUNCEMENTS_KEY, queryFn: ({ signal }) => announcementsApi.list({ signal }) });
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('');
  const [form, setForm] = useState({ open: false, editing: null });
  const [saving, setSaving] = useState(false);
  const rows = useMemo(() => (list.data || []).filter((row) => (!status || row.status === status)
    && matches(keyword, row.title, row.content, row.courseId, row.classId)), [list.data, status, keyword]);
  const countBy = (value) => (list.data ? list.data.filter((row) => row.status === value).length : '-');

  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: ANNOUNCEMENTS_KEY }),
    queryClient.invalidateQueries({ queryKey: MY_ANNOUNCEMENTS_KEY }),
  ]);

  const save = async (payload) => {
    setSaving(true);
    try {
      if (form.editing) await announcementsApi.update(form.editing.id, payload);
      else await announcementsApi.create(payload);
      message.success(form.editing ? 'Đã lưu thông báo.' : 'Đã tạo thông báo.');
      setForm({ open: false, editing: null });
      await refresh();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không lưu được thông báo.'));
    } finally {
      setSaving(false);
    }
  };

  const askDelete = (row) => confirmDanger({
    title: 'Xóa thông báo?',
    content: `"${row.title}" sẽ không hiện cho người dùng nữa.`,
    okText: 'Xóa thông báo',
    onOk: async () => {
      try {
        await announcementsApi.remove(row.id);
        message.success('Đã xóa thông báo.');
        await refresh();
      } catch (error) {
        message.error(getUserFacingError(error, 'Không xóa được thông báo.'));
      }
    },
  });

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Hệ thống"
        title="Thông báo"
        description="Thông báo hiện ở đầu trang web cho đúng người nhận, trong khoảng thời gian đã chọn."
        actions={<Button type="primary" icon={<Plus size={14} />} onClick={() => setForm({ open: true, editing: null })}>Tạo thông báo</Button>}
      />
      <MetricStrip
        ariaLabel="Tổng quan thông báo"
        items={[
          { key: 'active', label: 'Đang hiển thị', value: countBy('ACTIVE'), icon: Megaphone },
          { key: 'scheduled', label: 'Chờ đăng', value: countBy('SCHEDULED'), icon: Megaphone },
          { key: 'expired', label: 'Hết hạn', value: countBy('EXPIRED'), icon: Megaphone },
        ]}
      />
      {list.error && <Alert type="error" showIcon title={getUserFacingError(list.error, 'Không tải được thông báo.')} />}
      <div className="admin-mgmt__toolbar">
        <Input.Search allowClear placeholder="Tìm tiêu đề, nội dung, môn, lớp" aria-label="Tìm thông báo" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
        <Select
          value={status}
          onChange={setStatus}
          aria-label="Lọc theo trạng thái"
          style={{ width: 180 }}
          options={[{ value: '', label: 'Mọi trạng thái' }, ...Object.entries(ANNOUNCEMENT_STATUS).map(([value, item]) => ({ value, label: item.label }))]}
        />
      </div>
      <Table
        rowKey="id"
        loading={list.isPending}
        dataSource={rows}
        pagination={rows.length > 20 ? { pageSize: 20 } : false}
        locale={{ emptyText: keyword || status ? 'Không có thông báo phù hợp.' : 'Chưa có thông báo nào.' }}
        expandable={{ expandedRowRender: (row) => <p className="admin-mgmt__content">{row.content}</p> }}
        columns={[
          { title: 'Tiêu đề', dataIndex: 'title', render: (value) => <strong>{value}</strong> },
          {
            title: 'Người nhận', key: 'audience', width: 230,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <span>{AUDIENCE_LABELS[row.audience] || row.audience}</span>
                <small>{[audienceDetail(row), `${row.recipientCount} tài khoản`].filter(Boolean).join(' · ')}</small>
              </div>
            ),
          },
          {
            title: 'Thời gian', key: 'time', width: 210,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <span>Đăng: {formatDateTime(row.publishAt)}</span>
                <small>{row.expireAt ? `Hết hạn: ${formatDateTime(row.expireAt)}` : 'Không hết hạn'}</small>
              </div>
            ),
          },
          {
            title: 'Trạng thái', dataIndex: 'status', width: 130,
            render: (value) => <Tag color={ANNOUNCEMENT_STATUS[value]?.color}>{ANNOUNCEMENT_STATUS[value]?.label || value}</Tag>,
          },
          {
            title: 'Người tạo', key: 'creator', width: 200,
            render: (_, row) => <span className="admin-mgmt__muted">{byLine(row.createdByName, row.createdBy, row.createdAt, formatDateTime)}</span>,
          },
          {
            title: '', key: 'actions', width: 96,
            render: (_, row) => (
              <Space size={0}>
                <Tooltip title="Sửa">
                  <Button type="text" icon={<Pencil size={14} />} aria-label={`Sửa thông báo ${row.title}`} onClick={() => setForm({ open: true, editing: row })} />
                </Tooltip>
                <Tooltip title="Xóa">
                  <Button type="text" danger icon={<Trash2 size={14} />} aria-label={`Xóa thông báo ${row.title}`} onClick={() => askDelete(row)} />
                </Tooltip>
              </Space>
            ),
          },
        ]}
      />
      <AnnouncementForm
        key={`${form.editing?.id || 'new'}-${form.open}`}
        open={form.open}
        editing={form.editing}
        saving={saving}
        onCancel={() => setForm({ open: false, editing: null })}
        onSave={save}
      />
    </div>
  );
}
