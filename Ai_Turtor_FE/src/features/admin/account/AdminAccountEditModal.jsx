import { useEffect } from 'react';
import { Button, Form, Input, Modal } from 'antd';
import { getFieldRules, stripSeparators } from '../../student/profile/studentProfileRules';
import '../../student/profile/StudentProfileEditModal.css';

/** Opened only after the profile has loaded, so saving can never blank a stored value. */
export default function AdminAccountEditModal({ onClose, profile, updateProfile, onSaved }) {
  const [form] = Form.useForm();

  useEffect(() => {
    form.setFieldsValue({ fullName: profile.fullName || '', phone: profile.phone || '' });
  }, [form, profile]);

  const handleSubmit = async (values) => {
    const payload = { fullName: values.fullName.trim(), phone: stripSeparators(values.phone) };
    try {
      await updateProfile.mutateAsync(payload);
    } catch {
      return; // useProfile already shows the reason; keep the form open.
    }
    onSaved?.(payload);
    onClose();
  };

  return (
    <Modal title="Cập nhật tài khoản" open onCancel={onClose} footer={null} destroyOnHidden width={520}>
      <Form form={form} layout="vertical" onFinish={handleSubmit} className="student-profile-form">
        <Form.Item
          name="fullName"
          label="Họ và tên"
          rules={[
            { required: true, whitespace: true, message: 'Nhập họ và tên' },
            { max: 80, message: 'Họ và tên tối đa 80 ký tự' },
          ]}
        >
          <Input maxLength={80} />
        </Form.Item>
        <Form.Item name="phone" label="Số điện thoại" rules={getFieldRules({ key: 'phone', input: 'phone' })}>
          <Input allowClear inputMode="tel" maxLength={20} />
        </Form.Item>
        <p className="student-profile-form-note">Email là tên đăng nhập nên không đổi được ở đây.</p>
        <div className="student-profile-form-actions">
          <Button onClick={onClose}>Hủy</Button>
          <Button type="primary" htmlType="submit" loading={updateProfile.isPending}>Lưu thay đổi</Button>
        </div>
      </Form>
    </Modal>
  );
}
