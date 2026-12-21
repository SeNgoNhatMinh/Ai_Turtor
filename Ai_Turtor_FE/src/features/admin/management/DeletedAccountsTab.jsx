import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  Alert, Input, Select, Table, Tag,
} from 'antd';
import { getUserFacingError } from '../../../services/apiClient';
import { deletedAccountsApi } from '../../../services/adminManagementApi';
import { formatDateTime } from '../overview/courseFormat';
import { ROLE_OPTIONS, matches, roleLabel } from './managementFormat';
import { DELETED_ACCOUNTS_KEY } from './managementQueries';
import './AdminManagement.css';

/**
 * Tab "Đã xóa" of the accounts page. Deleting an account removes its name, email and password
 * for good, so this is history only: who deleted which account, when and why.
 */
export default function DeletedAccountsTab() {
  const [role, setRole] = useState('');
  const [keyword, setKeyword] = useState('');
  const query = useQuery({
    queryKey: [...DELETED_ACCOUNTS_KEY, role],
    queryFn: ({ signal }) => deletedAccountsApi.list({ role }, { signal }),
  });
  const rows = useMemo(() => (query.data || []).filter((row) => matches(keyword, row.code, row.userId, row.reason, row.deletedByName)),
    [query.data, keyword]);

  return (
    <div className="admin-mgmt">
      <Alert
        type="info"
        showIcon
        title="Tài khoản đã xóa không khôi phục được"
        description="Khi xóa, họ tên, email và mật khẩu bị xóa hẳn; lịch sử học và dạy vẫn được giữ. Muốn tạm ngừng một tài khoản, hãy dùng Khóa thay vì Xóa."
      />
      {query.error && <Alert type="error" showIcon title={getUserFacingError(query.error, 'Không tải được tài khoản đã xóa.')} />}
      <div className="admin-mgmt__toolbar">
        <Input.Search allowClear placeholder="Tìm mã, lý do, người xóa" aria-label="Tìm tài khoản đã xóa" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
        <Select
          value={role}
          onChange={setRole}
          aria-label="Lọc theo vai trò"
          style={{ width: 180 }}
          options={[{ value: '', label: 'Mọi vai trò' }, ...ROLE_OPTIONS]}
        />
      </div>
      <Table
        rowKey="userId"
        size="small"
        loading={query.isPending}
        dataSource={rows}
        pagination={rows.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
        locale={{ emptyText: 'Chưa có tài khoản nào bị xóa.' }}
        columns={[
          { title: 'Mã', dataIndex: 'code', width: 120, render: (value) => value || '-' },
          { title: 'Vai trò', dataIndex: 'role', width: 140, render: (value) => <Tag>{roleLabel(value)}</Tag> },
          { title: 'Ngày tạo', dataIndex: 'createdAt', width: 150, render: formatDateTime },
          { title: 'Ngày xóa', dataIndex: 'deletedAt', width: 150, render: formatDateTime },
          {
            title: 'Người xóa', key: 'by', width: 200,
            render: (_, row) => row.deletedByName || (row.deletedBy === 'SYSTEM_ADMIN' ? 'Hệ thống' : row.deletedBy || '-'),
          },
          { title: 'Lý do', dataIndex: 'reason', render: (value) => value || <span className="admin-mgmt__muted">Không ghi lý do</span> },
        ]}
      />
    </div>
  );
}
