import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Descriptions, Drawer, Input, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import { Eye, Pencil, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { confirmDanger } from '../../../components/common/confirmDialog';
import PageHeader from '../../../components/common/PageHeader';
import { getAccountRoleLabel } from '../../../constants/roles';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { staffProfileApi } from '../../../services/staffProfileApi';
import StaffProfileEditModal from '../../staff/profile/StaffProfileEditModal';
import { STAFF_PROFILE_SECTIONS } from '../../staff/profile/staffProfileFields';
import { ADMIN_STAFF_PROFILES_KEY, useStaffProfileDetails } from '../../staff/profile/useStaffProfileDetails';
import { formatDate, formatValue } from '../../student/profile/studentProfileFormat';

const PROFILE_FILTERS = [
  { value: 'all', label: 'Tất cả hồ sơ' },
  { value: 'has', label: 'Đã có hồ sơ' },
  { value: 'missing', label: 'Chưa có hồ sơ' },
];
const ROLE_FILTERS = [
  { value: 'all', label: 'Teacher và Senior' },
  { value: 'TEACHER', label: 'Giảng viên' },
  { value: 'SENIOR_MENTOR', label: 'Senior Mentor' },
];
const byText = (key) => (left, right) => String(left[key] || '').localeCompare(String(right[key] || ''), 'vi');
const orDash = (value) => value || '-';

function matches(row, keyword, filter, role) {
  if (role !== 'all' && row.role !== role) return false;
  if (filter === 'has' && !row.hasProfile) return false;
  if (filter === 'missing' && row.hasProfile) return false;
  const text = keyword.trim().toLowerCase();
  return !text || [row.staffCode, row.fullName, row.email, row.department, row.campus]
    .some((value) => String(value || '').toLowerCase().includes(text));
}

function ProfileDrawer({ member, onClose, onEdit }) {
  const { profile, error: profileError } = useProfile(member.userId);
  const { details, error: detailsError, isLoading } = useStaffProfileDetails(member.userId);
  const error = profileError || detailsError;
  const info = { ...member, ...profile, ...details };

  return (
    <Drawer
      open
      size={860}
      onClose={onClose}
      title={`${member.staffCode || ''} ${member.fullName || member.email || ''}`.trim()}
      extra={<Button icon={<Pencil size={14} />} onClick={onEdit}>{member.hasProfile ? 'Sửa' : 'Tạo hồ sơ'}</Button>}
    >
      {error && <Alert type="error" showIcon title={getUserFacingError(error, 'Không tải được hồ sơ.')} />}
      {isLoading && !error && <p>Đang tải hồ sơ...</p>}
      {profile && details && STAFF_PROFILE_SECTIONS.map((section) => (
        <Descriptions
          key={section.title}
          title={section.title}
          bordered
          size="small"
          column={2}
          style={{ marginBottom: 20 }}
          items={section.fields.map((field) => ({
            key: field.key,
            label: field.label,
            children: formatValue(info[field.key], field.input) || '-',
          }))}
        />
      ))}
    </Drawer>
  );
}

export default function AdminStaffProfilesPage() {
  const queryClient = useQueryClient();
  const [keyword, setKeyword] = useState('');
  const [filter, setFilter] = useState('all');
  const [role, setRole] = useState('all');
  const [viewing, setViewing] = useState(null);
  const [editingId, setEditingId] = useState('');

  const listQuery = useQuery({
    queryKey: ADMIN_STAFF_PROFILES_KEY,
    queryFn: ({ signal }) => staffProfileApi.adminList({ signal }),
    staleTime: 30_000,
  });
  const removeProfile = useMutation({
    mutationFn: (userId) => staffProfileApi.remove(userId),
    onSuccess: (_, userId) => {
      queryClient.removeQueries({ queryKey: queryKeys.staffProfileDetails(userId) });
      message.success('Đã xóa hồ sơ.');
    },
    onError: (error) => message.error(getUserFacingError(error, 'Không thể xóa hồ sơ.')),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ADMIN_STAFF_PROFILES_KEY }),
  });

  const staff = listQuery.data || [];
  const rows = staff.filter((row) => matches(row, keyword, filter, role));
  const storedCount = staff.filter((row) => row.hasProfile).length;

  const askRemove = (row) => confirmDanger({
    title: 'Xóa hồ sơ?',
    content: `Toàn bộ hồ sơ của ${row.fullName || row.email} (${row.staffCode || 'chưa có mã'}) sẽ bị xóa và không thể khôi phục. Tài khoản, lớp phụ trách và lịch sử kiểm duyệt vẫn giữ nguyên.`,
    okText: 'Xóa hồ sơ',
    onOk: () => removeProfile.mutate(row.userId),
  });

  const columns = [
    { title: 'Mã', dataIndex: 'staffCode', width: 110, sorter: byText('staffCode'), render: orDash },
    {
      title: 'Họ tên', dataIndex: 'fullName', sorter: byText('fullName'),
      render: (value, row) => (
        <div>
          <strong>{value || '-'}</strong> {!row.active && <Tag color="red">Đã khóa</Tag>}
          <div>{row.email}</div>
        </div>
      ),
    },
    { title: 'Vai trò', dataIndex: 'role', width: 130, sorter: byText('role'), render: (value) => getAccountRoleLabel(value) },
    { title: 'Bộ môn', dataIndex: 'department', width: 160, sorter: byText('department'), render: orDash },
    { title: 'Chức danh', dataIndex: 'jobTitle', width: 140, render: orDash },
    { title: 'Học vị', dataIndex: 'degree', width: 100, render: orDash },
    { title: 'Trạng thái', dataIndex: 'employmentStatus', width: 130, render: orDash },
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
        title="Hồ sơ Teacher / Senior"
        description={`${storedCount} / ${staff.length} tài khoản đã có hồ sơ.`}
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
          placeholder="Tìm mã, họ tên, email, bộ môn, cơ sở"
          style={{ width: 320 }}
        />
        <Select
          aria-label="Lọc theo vai trò"
          value={role}
          onChange={setRole}
          options={ROLE_FILTERS}
          style={{ width: 180 }}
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
          member={viewing}
          onClose={() => setViewing(null)}
          onEdit={() => {
            setEditingId(viewing.userId);
            setViewing(null);
          }}
        />
      )}
      {editingId && (
        <StaffProfileEditModal isOpen isAdmin key={editingId} userId={editingId} onClose={() => setEditingId('')} />
      )}
    </div>
  );
}
