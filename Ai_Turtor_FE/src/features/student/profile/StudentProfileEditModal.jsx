import { useEffect, useMemo } from 'react';
import { Alert, Button, Form, Input, Modal, Select, Switch } from 'antd';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { STUDENT_PROFILE_SECTIONS } from './studentProfileFields';
import { getFieldRules, isSeparatedNumber, stripSeparators } from './studentProfileRules';
import { useStudentProfileDetails } from './useStudentProfileDetails';
import './StudentProfileEditModal.css';

// Form.Item injects value/checked and onChange; they must reach the real control.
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
  if (field.input === 'yesNo') return <Switch checkedChildren="Có" unCheckedChildren="Không" {...controlProps} />;
  if (field.input === 'phone') return <Input allowClear inputMode="tel" maxLength={20} {...controlProps} />;
  if (field.input === 'idNumber') return <Input allowClear inputMode="numeric" maxLength={20} {...controlProps} />;
  return <Input allowClear maxLength={300} {...controlProps} />;
}

// The student edits only their personal fields; an admin edits every field.
export default function StudentProfileEditModal({ isOpen, onClose, userId, isAdmin = false }) {
  const [form] = Form.useForm();
  const { profile, error: profileError } = useProfile(userId);
  const { details, error: detailsError, save } = useStudentProfileDetails(userId);
  const loadError = profileError || detailsError;
  // Saving sends every field, so it must wait for the stored values: an unloaded form would blank them.
  const isReady = Boolean(profile && details);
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
    if (!isReady) return;
    const accountPayload = isAdmin ? { fullName: values.fullName } : {};
    const detailsPayload = {};
    sections.forEach((section) => section.fields.forEach((field) => {
      const payload = field.edit === 'account' ? accountPayload : detailsPayload;
      const value = values[field.key] ?? '';
      if (field.input === 'yesNo') payload[field.key] = Boolean(value);
      else payload[field.key] = isSeparatedNumber(field) ? stripSeparators(value) : value;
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
            MSSV: <strong>{details?.studentCode || '-'}</strong> | Họ tên: <strong>{profile?.fullName || '-'}</strong>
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
                  valuePropName={field.input === 'yesNo' ? 'checked' : 'value'}
                  dependencies={field.notBefore ? [field.notBefore] : undefined}
                  rules={getFieldRules(field)}
                >
                  <FieldInput field={field} />
                </Form.Item>
              ))}
            </div>
          </div>
        ))}
        {!isAdmin && (
          <p className="student-profile-form-note">Họ tên, thông tin học thuật, hộ chiếu, phụ huynh và các thông tin khác do quản trị viên cập nhật.</p>
        )}
        <div className="student-profile-form-actions">
          <Button onClick={onClose}>Hủy</Button>
          <Button type="primary" htmlType="submit" disabled={!isReady} loading={save.isPending}>Lưu thay đổi</Button>
        </div>
      </Form>
    </Modal>
  );
}
