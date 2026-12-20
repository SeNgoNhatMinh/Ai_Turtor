import { Edit, KeyRound, RefreshCw, Trash2 } from 'lucide-react';
import { Card, Form, Grid, Input, Modal, Select, Switch, Table, Tag } from 'antd';
import ActionButton from '../../../../components/common/ActionButton';
import { CollectionToolbar } from '../../../../components/common/CollectionControls';
import EntityActionMenu from '../../../../components/common/EntityActionMenu';
import StatusLabel from '../../../../components/common/StatusLabel';
import { confirmAction, confirmDanger } from '../../../../components/common/confirmDialog';
import { ACCOUNT_ROLES } from '../../../../constants/roles';
import TempPasswordModal from './TempPasswordModal';
import './UserAccountsTab.css';

const roleOptions = [
  { value: ACCOUNT_ROLES.STUDENT, label: 'Sinh viên' },
  { value: ACCOUNT_ROLES.TEACHER, label: 'Giảng viên' },
  { value: ACCOUNT_ROLES.SENIOR_MENTOR, label: 'Senior Mentor' },
  { value: ACCOUNT_ROLES.ADMIN, label: 'Quản trị viên' },
];

export default function UserAccountsTab({ users }) {
  const [form] = Form.useForm();
  // Below md the code and email columns fold under the name, so status and the
  // action menu stay on screen without a sideways scroll.
  const isWide = Grid.useBreakpoint().md !== false;

  const openEditor = (record) => {
    users.openEdit(record);
    form.setFieldsValue({ role: record.role, isActive: record.isActive !== false });
  };

  const columns = [
    { title: 'Mã', dataIndex: 'studentCode', key: 'studentCode', width: 140, responsive: ['md'], render: (value, record) => (
      record.role === 'ADMIN' ? '—' : (value || '—')
    ) },
    { title: 'Email', dataIndex: 'email', key: 'email', ellipsis: true, responsive: ['md'] },
    {
      title: 'Họ tên',
      dataIndex: 'fullName',
      key: 'fullName',
      render: (value, record) => (isWide ? (value || '—') : (
        <span className="admin-user-cell">
          <strong>{value || record.email || '—'}</strong>
          <small title={record.email || ''}>
            {[record.role !== 'ADMIN' && record.studentCode, value && record.email].filter(Boolean).join(' · ')}
          </small>
        </span>
      )),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'isActive',
      key: 'isActive',
      width: isWide ? 140 : 136,
      render: (value) => (
        value === false
          ? <Tag color="red">Đã khóa</Tag>
          : <StatusLabel status="ACTIVE" />
      ),
    },
    {
      title: '',
      key: 'action',
      width: 56,
      render: (_, record) => (
        <EntityActionMenu
          items={[
            { key: 'edit', icon: <Edit size={14} />, label: 'Chỉnh sửa' },
            { key: 'reset-password', icon: <KeyRound size={14} />, label: 'Đặt lại mật khẩu' },
            { type: 'divider' },
            { key: 'delete', icon: <Trash2 size={14} />, label: 'Xóa tài khoản', danger: true },
          ]}
          ariaLabel={`Thao tác với ${record.fullName || record.email}`}
          onAction={(key) => {
            if (key === 'edit') openEditor(record);
            if (key === 'reset-password') {
              confirmAction({
                title: 'Đặt lại mật khẩu?',
                content: `Tài khoản ${record.email || record.fullName} sẽ có một mật khẩu tạm và bị đăng xuất khỏi mọi thiết bị.`,
                okText: 'Đặt lại',
                onOk: () => users.resetPassword(record),
              });
            }
            if (key === 'delete') {
              confirmDanger({
                title: 'Xóa tài khoản này?',
                content: 'Tài khoản sẽ bị xóa khỏi hệ thống và không thể hoàn tác.',
                onOk: () => users.remove(record.id),
              });
            }
          }}
        />
      ),
    },
  ];

  return (
    <>
      <Card hoverable>
        <CollectionToolbar
          query={users.search}
          onQueryChange={users.setSearch}
          filteredCount={users.list.length}
          totalCount={users.total}
          placeholder="Tìm theo mã, email hoặc họ tên"
          onSubmit={users.reload}
        >
          <ActionButton onClick={users.reload} icon={<RefreshCw size={14} />}>Làm mới</ActionButton>
        </CollectionToolbar>
        <Table
          sticky
          scroll={isWide ? { x: 720, y: 520 } : { y: 520 }}
          tableLayout={isWide ? undefined : 'fixed'}
          className="admin-users-table"
          dataSource={users.list}
          columns={columns}
          rowKey="id"
          loading={users.loading}
          pagination={{
            current: users.page + 1,
            pageSize: users.pageSize,
            total: users.total,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50', '100'],
            showTotal: (total, range) => `${range[0]}–${range[1]} / ${total.toLocaleString('vi-VN')}`,
            onChange: (nextPage, nextSize) => users.setPage(nextPage - 1, nextSize),
          }}
          locale={{ emptyText: users.loading ? 'Đang tải tài khoản...' : 'Không có tài khoản trong vai trò này' }}
          size="middle"
        />
      </Card>

      <Modal
        title="Chỉnh sửa tài khoản"
        open={Boolean(users.editUser)}
        onCancel={users.closeEdit}
        footer={null}
        destroyOnHidden
      >
        <Form form={form} layout="vertical" onFinish={users.update}>
          <Form.Item label="Email"><Input disabled value={users.editUser?.email} /></Form.Item>
          <Form.Item name="role" label="Vai trò" rules={[{ required: true, message: 'Chọn vai trò.' }]}>
            <Select options={roleOptions} />
          </Form.Item>
          <Form.Item name="isActive" label="Trạng thái" valuePropName="checked">
            <Switch checkedChildren="Hoạt động" unCheckedChildren="Đã khóa" />
          </Form.Item>
          <ActionButton intent="primary" htmlType="submit" block>Lưu thay đổi</ActionButton>
        </Form>
      </Modal>

      <TempPasswordModal reset={users.passwordReset} onClose={users.closePasswordReset} />
    </>
  );
}
