import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, DatePicker, Drawer, Form, Input, Modal, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import dayjs from 'dayjs';
import { CalendarRange, LayoutGrid, Pencil, Plus, Trash2 } from 'lucide-react';
import MetricStrip from '../../../components/common/MetricStrip';
import PageHeader from '../../../components/common/PageHeader';
import { confirmDanger } from '../../../components/common/confirmDialog';
import { getUserFacingError } from '../../../services/apiClient';
import { semestersApi } from '../../../services/adminManagementApi';
import { formatDateTime } from '../overview/courseFormat';
import {
  SEMESTER_STATUS, byLine, formatDate, matches, toLocalDate,
} from './managementFormat';
import { SEMESTERS_KEY, TEACHING_LOAD_KEY, useAllClasses } from './managementQueries';
import './AdminManagement.css';

const CODE_PATTERN = /^[A-Z0-9][A-Z0-9_-]{1,29}$/;

function SemesterForm({ editing, open, saving, onCancel, onSave }) {
  const [form] = Form.useForm();
  const initial = editing
    ? {
      code: editing.code,
      name: editing.name,
      // An old term may have no dates yet: leave the picker empty so the form asks for them.
      dates: editing.startDate && editing.endDate ? [dayjs(editing.startDate), dayjs(editing.endDate)] : null,
    }
    : { code: '', name: '', dates: null };
  return (
    <Modal
      open={open}
      title={editing ? `Sửa học kỳ ${editing.code}` : 'Thêm học kỳ'}
      okText={editing ? 'Lưu' : 'Thêm học kỳ'}
      cancelText="Hủy"
      confirmLoading={saving}
      onCancel={onCancel}
      onOk={() => form.submit()}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={initial}
        preserve={false}
        onFinish={(values) => onSave({
          // The code of an existing term never changes, even an old one in lower case (Fall26).
          code: editing ? editing.code : String(values.code || '').trim().toUpperCase(),
          name: values.name.trim(),
          startDate: toLocalDate(values.dates?.[0]),
          endDate: toLocalDate(values.dates?.[1]),
        })}
      >
        <Form.Item
          name="code"
          label="Mã học kỳ"
          extra={editing ? 'Không đổi được mã vì các lớp đang dùng mã này.' : 'Ví dụ FA26, SP27. Chữ in hoa, số, dấu - hoặc _.'}
          normalize={(value) => String(value || '').toUpperCase()}
          rules={editing ? [] : [
            { required: true, message: 'Nhập mã học kỳ.' },
            { pattern: CODE_PATTERN, message: 'Từ 2 đến 30 ký tự: chữ in hoa, số, dấu - hoặc _.' },
          ]}
        >
          <Input disabled={Boolean(editing)} maxLength={30} placeholder="FA26" />
        </Form.Item>
        <Form.Item
          name="name"
          label="Tên học kỳ"
          rules={[{ required: true, whitespace: true, message: 'Nhập tên học kỳ.' }, { max: 100, message: 'Tối đa 100 ký tự.' }]}
        >
          <Input maxLength={100} placeholder="Fall 2026" />
        </Form.Item>
        <Form.Item
          name="dates"
          label="Thời gian"
          extra="Hai học kỳ không được trùng ngày. Một học kỳ dài tối đa 366 ngày."
          rules={[
            { required: true, message: 'Chọn ngày bắt đầu và ngày kết thúc.' },
            {
              validator: (_, value) => (value?.[0] && value?.[1] && !value[1].isAfter(value[0], 'day')
                ? Promise.reject(new Error('Ngày kết thúc phải sau ngày bắt đầu.'))
                : Promise.resolve()),
            },
          ]}
        >
          <DatePicker.RangePicker format="DD/MM/YYYY" style={{ width: '100%' }} placeholder={['Bắt đầu', 'Kết thúc']} />
        </Form.Item>
      </Form>
    </Modal>
  );
}

function SemesterClassesDrawer({ semester, onClose }) {
  const queryClient = useQueryClient();
  const allClasses = useAllClasses();
  const [adding, setAdding] = useState([]);
  const [busy, setBusy] = useState(false);
  const code = semester?.code;
  const inTerm = (allClasses.data || []).filter((row) => row.semesterId === code);
  const options = (allClasses.data || [])
    .filter((row) => row.semesterId !== code)
    .map((row) => ({
      value: `${row.courseId}/${row.classId}`,
      label: `${row.courseId} · ${row.classId}${row.semesterId ? ` (đang ở ${row.semesterId})` : ''}`,
    }));

  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: SEMESTERS_KEY }),
    queryClient.invalidateQueries({ queryKey: TEACHING_LOAD_KEY }),
    queryClient.invalidateQueries({ queryKey: ['admin', 'academic', 'class-sections'] }),
  ]);
  const toRef = (value) => {
    const [courseId, ...rest] = value.split('/');
    return { courseId, classId: rest.join('/') };
  };
  const change = async (add, remove, success) => {
    setBusy(true);
    try {
      await semestersApi.assignClasses(code, add, remove);
      message.success(success);
      setAdding([]);
      await refresh();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không cập nhật được lớp của học kỳ.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Drawer open={Boolean(semester)} onClose={onClose} size={640} title={semester ? `Lớp trong học kỳ ${code}` : ''} destroyOnHidden>
      {semester && (
        <div className="admin-mgmt">
          <p className="admin-mgmt__note">
            {semester.name}, {formatDate(semester.startDate)} - {formatDate(semester.endDate)}.
            Một lớp chỉ thuộc một học kỳ: gán vào đây sẽ chuyển lớp ra khỏi học kỳ cũ.
          </p>
          <Space.Compact style={{ width: '100%' }}>
            <Select
              mode="multiple"
              allowClear
              showSearch
              optionFilterProp="label"
              placeholder="Chọn lớp để gán vào học kỳ"
              aria-label="Chọn lớp để gán vào học kỳ"
              style={{ width: '100%' }}
              value={adding}
              onChange={setAdding}
              options={options}
              loading={allClasses.isPending}
              maxTagCount="responsive"
            />
            <Button
              type="primary"
              disabled={!adding.length}
              loading={busy}
              onClick={() => change(adding.map(toRef), [], `Đã gán ${adding.length} lớp vào ${code}.`)}
            >
              Gán vào học kỳ
            </Button>
          </Space.Compact>
          {allClasses.error && <Alert type="error" showIcon title={getUserFacingError(allClasses.error, 'Không tải được danh sách lớp.')} />}
          <Table
            size="small"
            rowKey={(row) => `${row.courseId}/${row.classId}`}
            loading={allClasses.isPending}
            dataSource={inTerm}
            pagination={inTerm.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
            locale={{ emptyText: 'Chưa có lớp nào trong học kỳ này.' }}
            columns={[
              { title: 'Môn', dataIndex: 'courseId', width: 100 },
              { title: 'Lớp', dataIndex: 'classId', width: 110 },
              { title: 'Giảng viên', dataIndex: 'teacherName', render: (value) => value || '-' },
              { title: 'Số SV', dataIndex: 'studentCount', width: 80, align: 'right' },
              {
                title: '',
                key: 'remove',
                width: 60,
                render: (_, row) => (
                  <Tooltip title="Bỏ khỏi học kỳ">
                    <Button
                      type="text"
                      danger
                      icon={<Trash2 size={14} />}
                      aria-label={`Bỏ lớp ${row.classId} môn ${row.courseId} khỏi học kỳ`}
                      disabled={busy}
                      onClick={() => change([], [{ courseId: row.courseId, classId: row.classId }],
                        `Đã bỏ lớp ${row.classId} khỏi ${code}.`)}
                    />
                  </Tooltip>
                ),
              },
            ]}
          />
        </div>
      )}
    </Drawer>
  );
}

/** "Học kỳ": create, edit and delete terms, and put classes in a term. */
export default function SemestersPage() {
  const queryClient = useQueryClient();
  const semesters = useQuery({ queryKey: SEMESTERS_KEY, queryFn: ({ signal }) => semestersApi.list({ signal }) });
  const allClasses = useAllClasses();
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('');
  const [form, setForm] = useState({ open: false, editing: null });
  const [saving, setSaving] = useState(false);
  const [drawerCode, setDrawerCode] = useState('');

  const rows = useMemo(() => (semesters.data || [])
    .filter((row) => (!status || row.status === status) && matches(keyword, row.code, row.name)), [semesters.data, status, keyword]);
  const ongoing = (semesters.data || []).find((row) => row.status === 'ONGOING');
  const withoutTerm = (allClasses.data || []).filter((row) => !row.semesterId).length;
  const drawerSemester = (semesters.data || []).find((row) => row.code === drawerCode) || null;

  const save = async (payload) => {
    setSaving(true);
    try {
      if (form.editing) await semestersApi.update(form.editing.code, payload);
      else await semestersApi.create(payload);
      message.success(form.editing ? `Đã lưu học kỳ ${form.editing.code}.` : `Đã thêm học kỳ ${payload.code}.`);
      setForm({ open: false, editing: null });
      await queryClient.invalidateQueries({ queryKey: SEMESTERS_KEY });
    } catch (error) {
      message.error(getUserFacingError(error, 'Không lưu được học kỳ.'));
    } finally {
      setSaving(false);
    }
  };

  const askDelete = (row) => confirmDanger({
    title: `Xóa học kỳ ${row.code}?`,
    content: 'Học kỳ chưa có lớp nào. Thao tác này không hoàn tác được.',
    okText: 'Xóa học kỳ',
    onOk: async () => {
      try {
        await semestersApi.remove(row.code);
        message.success(`Đã xóa học kỳ ${row.code}.`);
        await queryClient.invalidateQueries({ queryKey: SEMESTERS_KEY });
      } catch (error) {
        message.error(getUserFacingError(error, 'Không xóa được học kỳ.'));
      }
    },
  });

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Học vụ"
        title="Học kỳ"
        description="Các học kỳ của trường và lớp học phần trong từng kỳ. Bấm vào một dòng để gán lớp."
        actions={<Button type="primary" icon={<Plus size={14} />} onClick={() => setForm({ open: true, editing: null })}>Thêm học kỳ</Button>}
      />
      <MetricStrip
        ariaLabel="Tổng quan học kỳ"
        items={[
          { key: 'total', label: 'Số học kỳ', value: semesters.data ? semesters.data.length : '-', icon: CalendarRange },
          { key: 'ongoing', label: 'Đang diễn ra', value: ongoing ? ongoing.code : 'Không có', icon: CalendarRange },
          {
            key: 'without', label: 'Lớp chưa gán học kỳ', value: allClasses.data ? withoutTerm : '-', icon: LayoutGrid,
          },
        ]}
      />
      {semesters.error && <Alert type="error" showIcon title={getUserFacingError(semesters.error, 'Không tải được danh sách học kỳ.')} />}
      <div className="admin-mgmt__toolbar">
        <Input.Search allowClear placeholder="Tìm mã hoặc tên học kỳ" aria-label="Tìm học kỳ" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
        <Select
          value={status}
          onChange={setStatus}
          aria-label="Lọc theo trạng thái"
          style={{ width: 180 }}
          options={[{ value: '', label: 'Mọi trạng thái' }, ...Object.entries(SEMESTER_STATUS).map(([value, item]) => ({ value, label: item.label }))]}
        />
      </div>
      <Table
        rowKey="code"
        loading={semesters.isPending}
        dataSource={rows}
        pagination={rows.length > 20 ? { pageSize: 20 } : false}
        locale={{ emptyText: keyword || status ? 'Không có học kỳ phù hợp.' : 'Chưa có học kỳ nào. Bấm "Thêm học kỳ".' }}
        onRow={(row) => ({ onClick: () => setDrawerCode(row.code), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Mã', dataIndex: 'code', width: 150, render: (value) => <strong className="admin-mgmt__nowrap">{value}</strong> },
          { title: 'Tên', dataIndex: 'name' },
          {
            title: 'Thời gian', key: 'dates', width: 220,
            render: (_, row) => (row.startDate && row.endDate
              ? <span className="admin-mgmt__nowrap">{formatDate(row.startDate)} - {formatDate(row.endDate)}</span>
              : <span className="admin-mgmt__muted">Chưa có ngày, bấm Sửa để thêm</span>),
          },
          {
            title: 'Trạng thái', dataIndex: 'status', width: 140,
            render: (value) => <Tag color={SEMESTER_STATUS[value]?.color}>{SEMESTER_STATUS[value]?.label || value}</Tag>,
          },
          { title: 'Số lớp', dataIndex: 'classCount', width: 90, align: 'right' },
          {
            title: 'Cập nhật', key: 'updated', width: 230,
            render: (_, row) => <span className="admin-mgmt__muted">{byLine(row.updatedByName, row.updatedBy, row.updatedAt, formatDateTime)}</span>,
          },
          {
            title: '', key: 'actions', width: 96,
            render: (_, row) => (
              <Space size={0} onClick={(event) => event.stopPropagation()}>
                <Tooltip title="Sửa">
                  <Button type="text" icon={<Pencil size={14} />} aria-label={`Sửa học kỳ ${row.code}`} onClick={() => setForm({ open: true, editing: row })} />
                </Tooltip>
                <Tooltip title={row.classCount > 0 ? 'Bỏ hết lớp khỏi học kỳ trước khi xóa' : 'Xóa'}>
                  <Button
                    type="text"
                    danger
                    icon={<Trash2 size={14} />}
                    aria-label={`Xóa học kỳ ${row.code}`}
                    disabled={row.classCount > 0}
                    onClick={() => askDelete(row)}
                  />
                </Tooltip>
              </Space>
            ),
          },
        ]}
      />
      <SemesterForm
        key={`${form.editing?.code || 'new'}-${form.open}`}
        open={form.open}
        editing={form.editing}
        saving={saving}
        onCancel={() => setForm({ open: false, editing: null })}
        onSave={save}
      />
      <SemesterClassesDrawer semester={drawerSemester} onClose={() => setDrawerCode('')} />
    </div>
  );
}
