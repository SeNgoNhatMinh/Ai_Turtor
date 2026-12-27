import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Input, Modal, Select, Space, Table, Tag, Tooltip, message,
} from 'antd';
import { CheckCircle2, KeyRound, XCircle } from 'lucide-react';
import MetricStrip from '../../../components/common/MetricStrip';
import PageHeader from '../../../components/common/PageHeader';
import { confirmAction } from '../../../components/common/confirmDialog';
import { getUserFacingError } from '../../../services/apiClient';
import { passwordResetRequestsApi } from '../../../services/adminManagementApi';
import TempPasswordModal from '../users/components/TempPasswordModal';
import { formatDateTime } from '../overview/courseFormat';
import { PASSWORD_RESET_STATUS, byLine, matches, roleLabel } from './managementFormat';
import { PASSWORD_RESET_REQUESTS_KEY } from './managementQueries';
import './AdminManagement.css';

function AccountCell({ row }) {
  const user = row.user;
  if (!user) {
    return (
      <div className="admin-mgmt__name">
        <span>{row.account}</span>
        <small><Tag color="red">Không tìm thấy tài khoản</Tag></small>
      </div>
    );
  }
  return (
    <div className="admin-mgmt__name">
      <span>{user.fullName || user.email || row.account}</span>
      <small>{[user.studentCode, user.email, roleLabel(user.role)].filter(Boolean).join(' · ')}</small>
      {(user.locked || user.deleted) && (
        <small>
          {user.locked && <Tag color="orange">Đang bị khóa</Tag>}
          {user.deleted && <Tag color="red">Đã xóa</Tag>}
        </small>
      )}
    </div>
  );
}

function ContactCell({ row }) {
  return (
    <div className="admin-mgmt__name">
      <span>{row.contact}</span>
      {row.user && !row.contactIsAccountEmail && (
        <small>
          <Tooltip title="Người gửi có thể không phải chủ tài khoản. Chỉ gửi mật khẩu tạm tới email của tài khoản, hoặc sau khi đã xác minh người này.">
            <Tag color="orange">Khác email tài khoản</Tag>
          </Tooltip>
        </small>
      )}
    </div>
  );
}

function CloseDialog({ row, saving, onCancel, onSave }) {
  const [note, setNote] = useState('');
  return (
    <Modal
      open={Boolean(row)}
      title="Đóng yêu cầu"
      okText="Đóng yêu cầu"
      cancelText="Hủy"
      confirmLoading={saving}
      onCancel={onCancel}
      onOk={() => onSave(note.trim())}
      destroyOnHidden
    >
      <p>Mật khẩu của tài khoản không đổi. Ghi lý do để admin khác biết vì sao.</p>
      <Input.TextArea
        aria-label="Lý do đóng yêu cầu"
        value={note}
        maxLength={500}
        showCount
        autoSize={{ minRows: 2, maxRows: 5 }}
        placeholder="Ví dụ: không xác minh được người gửi; đã hỗ trợ trực tiếp"
        onChange={(event) => setNote(event.target.value)}
      />
    </Modal>
  );
}

/** "Quên mật khẩu": requests sent from the login page; the admin resets the password or closes the request. */
export default function PasswordResetRequestsPage() {
  const queryClient = useQueryClient();
  const list = useQuery({
    queryKey: PASSWORD_RESET_REQUESTS_KEY,
    queryFn: ({ signal }) => passwordResetRequestsApi.list({ signal }),
    refetchInterval: 60_000,
  });
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('PENDING');
  const [closing, setClosing] = useState(null);
  const [saving, setSaving] = useState(false);
  const [passwordReset, setPasswordReset] = useState(null);

  const rows = useMemo(() => (list.data || []).filter((row) => (!status || row.status === status)
    && matches(keyword, row.account, row.contact, row.note, row.user?.fullName, row.user?.email, row.user?.studentCode)),
  [list.data, status, keyword]);
  const countBy = (value) => (list.data ? list.data.filter((row) => row.status === value).length : '-');

  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: PASSWORD_RESET_REQUESTS_KEY }),
    queryClient.invalidateQueries({ queryKey: ['admin', 'users'] }),
  ]);

  const askReset = (row) => confirmAction({
    title: 'Đặt lại mật khẩu?',
    content: `Mật khẩu của ${row.user.fullName || row.user.email} sẽ được thay bằng mật khẩu tạm, và tài khoản bị đăng xuất khỏi mọi thiết bị. `
      + (row.contactIsAccountEmail
        ? 'Gửi mật khẩu tạm tới email của tài khoản.'
        : `Thông tin liên lạc (${row.contact}) khác email tài khoản (${row.user.email}): chỉ gửi mật khẩu tạm tới email tài khoản, hoặc sau khi đã xác minh người gửi.`)
      + (row.user.locked ? ' Tài khoản đang bị khóa: phải mở khóa thì người này mới đăng nhập được.' : ''),
    okText: 'Đặt lại mật khẩu',
    onOk: async () => {
      try {
        const result = await passwordResetRequestsApi.reset(row.id);
        setPasswordReset({
          user: { email: row.user.email, fullName: row.user.fullName },
          temporaryPassword: result?.temporaryPassword,
        });
        await refresh();
      } catch (error) {
        message.error(getUserFacingError(error, 'Không đặt lại được mật khẩu.'));
        // Another admin may have handled it already: show the real state.
        await refresh();
      }
    },
  });

  const close = async (note) => {
    setSaving(true);
    try {
      await passwordResetRequestsApi.close(closing.id, note || null);
      message.success('Đã đóng yêu cầu.');
      setClosing(null);
      await refresh();
    } catch (error) {
      message.error(getUserFacingError(error, 'Không đóng được yêu cầu.'));
      await refresh();
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Hệ thống"
        title="Quên mật khẩu"
        description="Yêu cầu gửi từ trang đăng nhập. Kiểm tra đúng người rồi đặt lại mật khẩu, hoặc đóng yêu cầu."
      />
      <MetricStrip
        ariaLabel="Tổng quan yêu cầu quên mật khẩu"
        items={[
          { key: 'pending', label: 'Chờ xử lý', value: countBy('PENDING'), icon: KeyRound },
          { key: 'done', label: 'Đã đặt lại', value: countBy('DONE'), icon: CheckCircle2 },
          { key: 'closed', label: 'Đã đóng', value: countBy('CLOSED'), icon: XCircle },
        ]}
      />
      <Alert
        type="info"
        showIcon
        title="Ai cũng gửi được yêu cầu này mà không cần đăng nhập. Chỉ gửi mật khẩu tạm tới email của tài khoản, hoặc sau khi đã xác minh người gửi."
      />
      {list.error && <Alert type="error" showIcon title={getUserFacingError(list.error, 'Không tải được yêu cầu.')} />}
      <div className="admin-mgmt__toolbar">
        <Input.Search allowClear placeholder="Tìm email, MSSV, tên, liên lạc" aria-label="Tìm yêu cầu" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
        <Select
          value={status}
          onChange={setStatus}
          aria-label="Lọc theo trạng thái"
          style={{ width: 180 }}
          options={[{ value: '', label: 'Mọi trạng thái' }, ...Object.entries(PASSWORD_RESET_STATUS).map(([value, item]) => ({ value, label: item.label }))]}
        />
      </div>
      <Table
        rowKey="id"
        loading={list.isPending}
        dataSource={rows}
        pagination={rows.length > 20 ? { pageSize: 20 } : false}
        locale={{ emptyText: keyword || status ? 'Không có yêu cầu phù hợp.' : 'Chưa có yêu cầu nào.' }}
        columns={[
          {
            title: 'Gửi lúc', key: 'sent', width: 170,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <span>{formatDateTime(row.createdAt)}</span>
                {row.sendCount > 1 && <small>Gửi {row.sendCount} lần, lần cuối {formatDateTime(row.lastSentAt)}</small>}
              </div>
            ),
          },
          { title: 'Tài khoản', key: 'account', render: (_, row) => <AccountCell row={row} /> },
          { title: 'Liên lạc', key: 'contact', width: 220, render: (_, row) => <ContactCell row={row} /> },
          {
            title: 'Ghi chú', key: 'note', width: 220,
            render: (_, row) => <span className="admin-mgmt__muted">{row.note || '-'}</span>,
          },
          {
            title: 'Trạng thái', key: 'status', width: 200,
            render: (_, row) => (
              <div className="admin-mgmt__name">
                <span><Tag color={PASSWORD_RESET_STATUS[row.status]?.color}>{PASSWORD_RESET_STATUS[row.status]?.label || row.status}</Tag></span>
                {row.status !== 'PENDING' && <small>{byLine(row.handledByName, row.handledBy, row.handledAt, formatDateTime)}</small>}
                {row.adminNote && <small>{row.adminNote}</small>}
              </div>
            ),
          },
          {
            title: '', key: 'actions', width: 210,
            render: (_, row) => (row.status !== 'PENDING' ? null : (
              <Space size={4} wrap>
                <Tooltip title={!row.user ? 'Không có tài khoản khớp với yêu cầu này' : row.user.deleted ? 'Tài khoản đã bị xóa' : ''}>
                  <Button
                    size="small"
                    type="primary"
                    disabled={!row.user || row.user.deleted}
                    aria-label={`Đặt lại mật khẩu cho ${row.user?.fullName || row.account}`}
                    onClick={() => askReset(row)}
                  >
                    Đặt lại mật khẩu
                  </Button>
                </Tooltip>
                <Button size="small" aria-label={`Đóng yêu cầu của ${row.user?.fullName || row.account}`} onClick={() => setClosing(row)}>Đóng</Button>
              </Space>
            )),
          },
        ]}
      />
      <CloseDialog
        key={closing?.id || 'none'}
        row={closing}
        saving={saving}
        onCancel={() => setClosing(null)}
        onSave={close}
      />
      <TempPasswordModal reset={passwordReset} onClose={() => setPasswordReset(null)} />
    </div>
  );
}
