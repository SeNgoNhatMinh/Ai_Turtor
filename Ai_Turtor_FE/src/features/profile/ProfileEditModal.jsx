import { useEffect, useMemo } from 'react';
import { Alert, Button, Form, Input, Modal, Select } from 'antd';
import { useProfile } from '../../hooks/useProfile';
import { getUserFacingError } from '../../services/apiClient';
import { getFieldRules, stripSeparators } from '../student/profile/studentProfileRules';
import '../student/profile/StudentProfileEditModal.css';

// Form.Item injects value and onChange; they must reach the real control.
function FieldInput({ field, ...controlProps }) {
  if (field.input === 'date') return <Input type="date" {...controlProps} />;
  if (field.options) {
    return (
      <Select
        allowClear
        showSearch
        options={field.options}
        placeholder={`Chọn ${field.label.toLowerCase()}`}
        {...controlProps}
      />
    );
  }
  if (field.input === 'phone') return <Input allowClear inputMode="tel" maxLength={20} {...controlProps} />;
  if (field.input === 'years') return <Input allowClear inputMode="numeric" maxLength={2} {...controlProps} />;
  if (field.input === 'long') return <Input.TextArea allowClear rows={3} showCount maxLength={300} {...controlProps} />;
  return <Input allowClear maxLength={300} {...controlProps} />;
}

/**
 * Edit form of a profile. The owner edits the 'account' fields and the fields marked with ownerEdit;
 * an admin edits every field.
 * detailsState: { details, error, save } of the profile being edited.
 */
export default function ProfileEditModal({
  isOpen,
  onClose,
  userId,
  isAdmin = false,
  title,
  note,
  profileSections,
  ownerEdit,
  codeLabel,
  code,
  detailsState,
}) {
  const [form] = Form.useForm();
  const { profile, error: profileError } = useProfile(userId);
  const { details, error: detailsError, save } = detailsState;
  const loadError = profileError || detailsError;
  // Saving sends every field, so it must wait for the stored values: an unloaded form would blank them.
  const isReady = Boolean(profile && details);
  const sections = useMemo(() => {
    const allowedEdits = isAdmin ? ['account', ownerEdit, 'admin'] : ['account', ownerEdit];
    return profileSections
      .map((section) => ({ ...section, fields: section.fields.filter((field) => allowedEdits.includes(field.edit)) }))
      .filter((section) => section.fields.length > 0);
  }, [isAdmin, ownerEdit, profileSections]);

  useEffect(() => {
    if (!isOpen) return;
    const initial = Object.fromEntries(
      Object.entries({ ...details, ...profile }).map(([key, value]) => [key, value ?? undefined]),
    );
    form.setFieldsValue(initial);
  }, [details, form, isOpen, profile]);

  const handleSubmit = async (values) => {
    if (!isReady) return;
    const accountPayload = isAdmin ? { fullName: values.fullName } : {};
    const detailsPayload = {};
    sections.forEach((section) => section.fields.forEach((field) => {
      const payload = field.edit === 'account' ? accountPayload : detailsPayload;
      const value = values[field.key] ?? '';
      payload[field.key] = field.input === 'phone' ? stripSeparators(value) : value;
    }));
    await save.mutateAsync({ accountPayload, detailsPayload });
    onClose?.();
  };

  return (
    <Modal title={title} open={isOpen} onCancel={onClose} footer={null} destroyOnHidden width={760}>
      {loadError && (
        <Alert type="error" showIcon title={getUserFacingError(loadError, 'Không tải được hồ sơ nên chưa thể sửa.')} />
      )}
      <Form form={form} layout="vertical" onFinish={handleSubmit} scrollToFirstError className="student-profile-form">
        {isAdmin ? (
          <>
            <h3>Thông tin cơ bản</h3>
            <div className="student-profile-form-grid">
              <Form.Item name="fullName" label="Họ và tên" rules={[{ required: true, whitespace: true, message: 'Nhập họ và tên' }]}>
                <Input maxLength={120} />
              </Form.Item>
              <Form.Item label="Email">
                <Input disabled value={profile?.email} />
              </Form.Item>
            </div>
          </>
        ) : (
          <p className="student-profile-form-identity">
            {codeLabel}: <strong>{code || '-'}</strong> | Họ tên: <strong>{profile?.fullName || '-'}</strong>
          </p>
        )}
        {sections.map((section) => (
          <div key={section.title}>
            <h3>{section.title}</h3>
            <div className="student-profile-form-grid">
              {section.fields.map((field) => (
                <Form.Item
                  key={field.key}
                  name={field.key}
                  label={field.label}
                  rules={getFieldRules(field)}
                  className={field.input === 'long' ? 'student-profile-form-wide' : undefined}
                >
                  <FieldInput field={field} />
                </Form.Item>
              ))}
            </div>
          </div>
        ))}
        {!isAdmin && <p className="student-profile-form-note">{note}</p>}
        <div className="student-profile-form-actions">
          <Button onClick={onClose}>Hủy</Button>
          <Button type="primary" htmlType="submit" disabled={!isReady} loading={save.isPending}>Lưu thay đổi</Button>
        </div>
      </Form>
    </Modal>
  );
}
