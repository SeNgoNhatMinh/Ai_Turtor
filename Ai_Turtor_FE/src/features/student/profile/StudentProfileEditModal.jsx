import { useEffect, useMemo } from 'react';
import { Button, Form, Input, Modal, Select, Switch } from 'antd';
import { useProfile } from '../../../hooks/useProfile';
import { GENDER_OPTIONS, STUDENT_PROFILE_SECTIONS } from './studentProfileFields';
import { useStudentProfileDetails } from './useStudentProfileDetails';
import './StudentProfileEditModal.css';

const ACCOUNT_KEYS = ['fullName', 'phone', 'address', 'city'];

// Form.Item injects value/checked and onChange; they must reach the real control.
function FieldInput({ field, ...controlProps }) {
  if (field.input === 'date') return <Input type="date" {...controlProps} />;
  if (field.input === 'gender') {
    return <Select allowClear options={GENDER_OPTIONS} placeholder="Chọn giới tính" {...controlProps} />;
  }
  if (field.input === 'yesNo') return <Switch checkedChildren="Có" unCheckedChildren="Không" {...controlProps} />;
  return <Input allowClear maxLength={300} {...controlProps} />;
}

// Student mode edits personal data; admin mode also edits the academic record.
export default function StudentProfileEditModal({ isOpen, onClose, userId, isAdmin = false }) {
  const [form] = Form.useForm();
  const { profile } = useProfile(userId);
  const { details, save } = useStudentProfileDetails(userId);
  const allowedEdits = useMemo(() => (isAdmin ? ['account', 'student', 'admin'] : ['account', 'student']), [isAdmin]);
  const sections = useMemo(() => STUDENT_PROFILE_SECTIONS
    .map((section) => ({ ...section, fields: section.fields.filter((field) => allowedEdits.includes(field.edit)) }))
    .filter((section) => section.fields.length > 0), [allowedEdits]);

  useEffect(() => {
    if (!isOpen) return;
    const initial = Object.fromEntries(
      Object.entries({ ...details, ...profile }).map(([key, value]) => [key, value ?? undefined]),
    );
    form.setFieldsValue({ ...initial, parentShareConsent: Boolean(details?.parentShareConsent) });
  }, [details, form, isOpen, profile]);

  const handleSubmit = async (values) => {
    const accountPayload = Object.fromEntries(ACCOUNT_KEYS.map((key) => [key, values[key] ?? '']));
    const detailsPayload = {};
    sections.forEach((section) => section.fields.forEach((field) => {
      if (field.edit === 'account') return;
      detailsPayload[field.key] = field.input === 'yesNo' ? Boolean(values[field.key]) : (values[field.key] ?? '');
    }));
    await save.mutateAsync({ accountPayload, detailsPayload });
    onClose?.();
  };

  return (
    <Modal
      title={isAdmin ? 'Hồ sơ sinh viên (quản trị)' : 'Cập nhật hồ sơ sinh viên'}
      open={isOpen}
      onCancel={onClose}
      footer={null}
      destroyOnHidden
      width={760}
    >
      <Form form={form} layout="vertical" onFinish={handleSubmit} className="student-profile-form">
        <h3>Thông tin cơ bản</h3>
        <div className="student-profile-form-grid">
          <Form.Item name="fullName" label="Họ và tên" rules={[{ required: true, whitespace: true, message: 'Nhập họ và tên' }]}>
            <Input maxLength={120} />
          </Form.Item>
          <Form.Item label="Email">
            <Input disabled value={profile?.email} />
          </Form.Item>
        </div>
        {sections.map((section) => (
          <div key={section.title}>
            <h3>{section.title}</h3>
            <div className="student-profile-form-grid">
              {section.fields.map((field) => (
                <Form.Item
                  key={field.key}
                  name={field.key}
                  label={field.label}
                  valuePropName={field.input === 'yesNo' ? 'checked' : 'value'}
                  rules={field.input === 'email' ? [{ type: 'email', message: 'Email không hợp lệ' }] : undefined}
                >
                  <FieldInput field={field} />
                </Form.Item>
              ))}
            </div>
          </div>
        ))}
        {!isAdmin && (
          <p className="student-profile-form-note">Thông tin học thuật và cơ sở do phòng đào tạo (quản trị viên) cập nhật.</p>
        )}
        <div className="student-profile-form-actions">
          <Button onClick={onClose}>Hủy</Button>
          <Button type="primary" htmlType="submit" loading={save.isPending}>Lưu thay đổi</Button>
        </div>
      </Form>
    </Modal>
  );
}
