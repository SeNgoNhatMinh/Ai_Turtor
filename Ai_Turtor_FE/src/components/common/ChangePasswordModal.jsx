import { Button, Form, Input, Modal } from 'antd';
import { useProfile } from '../../hooks/useProfile';

export default function ChangePasswordModal({ isOpen, onClose, userId }) {
  const [form] = Form.useForm();
  const { changePassword } = useProfile(userId);

  const handleSubmit = async (values) => {
    try {
      await changePassword.mutateAsync({
        currentPassword: values.oldPassword,
        newPassword: values.newPassword,
      });
      form.resetFields();
    } catch {
      // useProfile already shows the reason; keep the form so the user can correct it.
    }
  };

  return (
    <Modal title="Đổi mật khẩu" open={isOpen} onCancel={onClose} footer={null} destroyOnHidden width={500}>
      <Form form={form} layout="vertical" onFinish={handleSubmit} style={{ marginTop: 16 }}>
        <Form.Item
          name="oldPassword"
          label="Mật khẩu hiện tại"
          rules={[{ required: true, message: 'Hãy nhập mật khẩu hiện tại.' }]}
        >
          <Input.Password placeholder="••••••••" />
        </Form.Item>
        <Form.Item
          name="newPassword"
          label="Mật khẩu mới"
          rules={[
            { required: true, message: 'Hãy nhập mật khẩu mới.' },
            { min: 6, message: 'Mật khẩu phải có ít nhất 6 ký tự.' },
            { max: 128, message: 'Mật khẩu tối đa 128 ký tự.' },
          ]}
        >
          <Input.Password placeholder="••••••••" maxLength={128} />
        </Form.Item>
        <Form.Item
          name="confirmPassword"
          label="Xác nhận mật khẩu mới"
          dependencies={['newPassword']}
          rules={[
            { required: true, message: 'Hãy xác nhận mật khẩu mới.' },
            ({ getFieldValue }) => ({
              validator(_, value) {
                if (!value || getFieldValue('newPassword') === value) return Promise.resolve();
                return Promise.reject(new Error('Mật khẩu xác nhận không khớp.'));
              },
            }),
          ]}
        >
          <Input.Password placeholder="••••••••" />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit" loading={changePassword.isPending}>
            Đổi mật khẩu
          </Button>
        </Form.Item>
      </Form>
    </Modal>
  );
}
