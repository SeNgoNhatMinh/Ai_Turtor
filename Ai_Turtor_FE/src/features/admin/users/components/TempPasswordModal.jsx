import { Modal, Typography } from 'antd';
import ActionButton from '../../../../components/common/ActionButton';

/** Shows the temporary password from an admin reset, once. `reset` = { user, temporaryPassword }. */
export default function TempPasswordModal({ reset, onClose }) {
  const who = reset?.user?.email || reset?.user?.fullName;
  return (
    <Modal
      title="Mật khẩu tạm"
      open={Boolean(reset)}
      onCancel={onClose}
      footer={<ActionButton intent="primary" onClick={onClose}>Đã ghi lại</ActionButton>}
      destroyOnHidden
    >
      <p>Mật khẩu của <strong>{who}</strong> đã được đặt lại.</p>
      <Typography.Paragraph copyable={{ text: reset?.temporaryPassword, tooltips: ['Sao chép', 'Đã sao chép'] }}>
        <code className="admin-temp-password">{reset?.temporaryPassword}</code>
      </Typography.Paragraph>
      <p>Gửi mật khẩu này cho người dùng. Họ đăng nhập rồi tự đổi mật khẩu. Mật khẩu chỉ hiện một lần.</p>
    </Modal>
  );
}
