import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Descriptions, Drawer, Input, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import { Eye, Pencil, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { confirmDanger } from '../../../components/common/confirmDialog';
import PageHeader from '../../../components/common/PageHeader';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { studentProfileApi } from '../../../services/studentProfileApi';
import SensitiveValue from '../../student/profile/SensitiveValue';
import StudentProfileEditModal from '../../student/profile/StudentProfileEditModal';
import { STUDENT_PROFILE_SECTIONS } from '../../student/profile/studentProfileFields';
import { formatDate, formatValue, splitVietnameseName } from '../../student/profile/studentProfileFormat';
import { ADMIN_STUDENT_PROFILES_KEY, useStudentProfileDetails } from '../../student/profile/useStudentProfileDetails';

const PROFILE_FILTERS = [
  { value: 'all', label: 'Tất cả sinh viên' },
  { value: 'has', label: 'Đã có hồ sơ' },
  { value: 'missing', label: 'Chưa có hồ sơ' },
];
const byText = (key) => (left, right) => String(left[key] || '').localeCompare(String(right[key] || ''), 'vi');
const orDash = (value) => value || '-';

function matches(row, keyword, filter) {
  if (filter === 'has' && !row.hasProfile) return false;
  if (filter === 'missing' && row.hasProfile) return false;
  const text = keyword.trim().toLowerCase();
  return !text || [row.studentCode, row.fullName, row.email, row.major, row.cohort]
    .some((value) => String(value || '').toLowerCase().includes(text));
}

function ProfileDrawer({ student, onClose, onEdit }) {
  const { profile, error: profileError } = useProfile(student.userId);
  const { details, error: detailsError, isLoading } = useStudentProfileDetails(student.userId);
  const error = profileError || detailsError;
  const info = { ...student, ...profile, ...details, studentCode: details?.studentCode || student.studentCode };
  Object.assign(info, splitVietnameseName(info.fullName));

  return (
    <Drawer
      open
      size={860}
      onClose={onClose}
      title={`${student.studentCode || ''} ${student.fullName || student.email || ''}`.trim()}
      extra={<Button icon={<Pencil size={14} />} onClick={onEdit}>{student.hasProfile ? 'Sửa' : 'Tạo hồ sơ'}</Button>}
    >
      {error && <Alert type="error" showIcon title={getUserFacingError(error, 'Không tải được hồ sơ sinh viên.')} />}
      {isLoading && !error && <p>Đang tải hồ sơ...</p>}
      {profile && details && STUDENT_PROFILE_SECTIONS.map((section) => (
        <Descriptions
          key={section.title}
          title={section.title}
          bordered
          size="small"
          column={2}
          style={{ marginBottom: 20 }}
          // Classes come from enrollments, which this drawer does not load.
          items={section.fields.filter((field) => field.key !== 'classNames').map((field) => ({
            key: field.key,
            label: field.label,
            children: field.sensitive
              ? <SensitiveValue value={info[field.key]} label={field.label} />
              : formatValue(info[field.key], field.input) || '-',
          }))}
        />
      ))}
    </Drawer>
  );
}

export default function AdminStudentProfilesPage() {
  const queryClient = useQueryClient();
  const [keyword, setKeyword] = useState('');
  const [filter, setFilter] = useState('all');
  const [viewing, setViewing] = useState(null);
  const [editingId, setEditingId] = useState('');

  const listQuery = useQuery({
    queryKey: ADMIN_STUDENT_PROFILES_KEY,
    queryFn: ({ signal }) => studentProfileApi.adminList({ signal }),
    staleTime: 30_000,
  });
  const removeProfile = useMutation({
    mutationFn: (userId) => studentProfileApi.remove(userId),
    onSuccess: (_, userId) => {
      queryClient.removeQueries({ queryKey: queryKeys.studentProfileDetails(userId) });
      message.success('Đã xóa hồ sơ sinh viên.');
    },
    onError: (error) => message.error(getUserFacingError(error, 'Không thể xóa hồ sơ sinh viên.')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ADMIN_STUDENT_PROFILES_KEY }),
  });

  const students = listQuery.data || [];
  const rows = students.filter((row) => matches(row, keyword, filter));
  const storedCount = students.filter((row) => row.hasProfile).length;

  const askRemove = (row) => confirmDanger({
    title: 'Xóa hồ sơ sinh viên?',
    content: `Toàn bộ hồ sơ của ${row.fullName || row.email} (${row.studentCode || 'chưa có MSSV'}) sẽ bị xóa và không thể khôi phục. Tài khoản, ghi danh và lịch sử học vẫn giữ nguyên.`,
    okText: 'Xóa hồ sơ',
    onOk: () => removeProfile.mutate(row.userId),
  });

  const columns = [
    { title: 'MSSV', dataIndex: 'studentCode', width: 120, sorter: byText('studentCode'), render: orDash },
    {
      title: 'Sinh viên', dataIndex: 'fullName', sorter: byText('fullName'),
      render: (value, row) => (
        <div>
          <strong>{value || '-'}</strong> {!row.active && <Tag color="red">Đã khóa</Tag>}
          <div>{row.email}</div>
        </div>
      ),
    },
    { title: 'Ngành', dataIndex: 'major', width: 170, sorter: byText('major'), render: orDash },
    { title: 'Khóa', dataIndex: 'cohort', width: 90, sorter: byText('cohort'), render: orDash },
    { title: 'Kỳ hiện tại', dataIndex: 'currentTerm', width: 120, render: orDash },
    { title: 'Trạng thái học', dataIndex: 'academicStatus', width: 140, render: orDash },
    {
      title: 'Hồ sơ', dataIndex: 'hasProfile', width: 110,
      render: (value) => <Tag color={value ? 'green' : 'default'}>{value ? 'Đã có' : 'Chưa có'}</Tag>,
    },
    {
      title: 'Cập nhật', dataIndex: 'updatedAt', width: 150, sorter: byText('updatedAt'),
      render: (value) => formatDate(value, true) || '-',
    },
    {
      title: 'Thao tác', key: 'actions', width: 140, fixed: 'right',
      render: (_, row) => (
        <Space size={4}>
          <Tooltip title="Xem hồ sơ">
            <Button size="small" aria-label={`Xem hồ sơ ${row.email}`} icon={<Eye size={14} />} onClick={() => setViewing(row)} />
          </Tooltip>
          <Tooltip title={row.hasProfile ? 'Sửa hồ sơ' : 'Tạo hồ sơ'}>
            <Button
              size="small"
              aria-label={`${row.hasProfile ? 'Sửa' : 'Tạo'} hồ sơ ${row.email}`}
              icon={row.hasProfile ? <Pencil size={14} /> : <Plus size={14} />}
              onClick={() => setEditingId(row.userId)}
            />
          </Tooltip>
          <Tooltip title={row.hasProfile ? 'Xóa hồ sơ' : 'Chưa có hồ sơ để xóa'}>
            <Button
              size="small"
              danger
              aria-label={`Xóa hồ sơ ${row.email}`}
              icon={<Trash2 size={14} />}
              disabled={!row.hasProfile || removeProfile.isPending}
              onClick={() => askRemove(row)}
            />
          </Tooltip>
        </Space>
      ),
    },
  ];

  return (
    <div className="portal-section admin-route-page">
      <PageHeader
        eyebrow="Hệ thống"
        title="Hồ sơ sinh viên"
        description={`${storedCount} / ${students.length} sinh viên đã có hồ sơ.`}
        actions={(
          <Button icon={<RefreshCw size={14} />} loading={listQuery.isFetching} onClick={() => listQuery.refetch()}>
            Làm mới
          </Button>
        )}
      />
      {listQuery.error && (
        <Alert
          type="error"
          showIcon
          style={{ marginBottom: 16 }}
          title={getUserFacingError(listQuery.error, 'Không tải được danh sách hồ sơ.')}
        />
      )}
      <Space wrap style={{ marginBottom: 12 }}>
        <Input.Search
          allowClear
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          placeholder="Tìm MSSV, họ tên, email, ngành, khóa"
          style={{ width: 320 }}
        />
        <Select
          aria-label="Lọc theo hồ sơ"
          value={filter}
          onChange={setFilter}
          options={PROFILE_FILTERS}
          style={{ width: 180 }}
        />
      </Space>
      <Table
        rowKey="userId"
        size="small"
        loading={listQuery.isPending}
        columns={columns}
        dataSource={rows}
        pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
        scroll={{ x: 1200 }}
      />
      {viewing && (
        <ProfileDrawer
          student={viewing}
          onClose={() => setViewing(null)}
          onEdit={() => {
            setEditingId(viewing.userId);
            setViewing(null);
          }}
        />
      )}
      {editingId && (
        <StudentProfileEditModal isOpen isAdmin key={editingId} userId={editingId} onClose={() => setEditingId('')} />
      )}
    </div>
  );
}
