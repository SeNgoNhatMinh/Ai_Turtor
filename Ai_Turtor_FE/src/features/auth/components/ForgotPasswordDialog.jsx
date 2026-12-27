import { useState } from 'react';
import { Alert, Button, Input, Modal } from 'antd';
import { authApi } from '../../../services/authApi';
import { getUserFacingError } from '../../../services/apiClient';
import { validatePasswordResetRequest } from '../services/passwordResetForm';

const { TextArea } = Input;

function Field({ id, label, error, children }) {
  return (
    <div className="forgot-password__field">
      <label htmlFor={id}>{label}</label>
      {children}
      {error && <span id={`${id}-error`} className="login-field-error" role="alert">{error}</span>}
    </div>
  );
}

/**
 * "Quên mật khẩu?": the person cannot sign in, so they send a request that the admin
 * sees on the admin page. No <form> element: this dialog is rendered inside the login
 * form's React tree, and a submit event would bubble to it and try to sign in.
 */
export default function ForgotPasswordDialog({ open, initialAccount = '', onClose }) {
  const [values, setValues] = useState({ account: initialAccount, contact: '', note: '' });
  const [errors, setErrors] = useState({});
  const [sending, setSending] = useState(false);
  const [sentMessage, setSentMessage] = useState('');
  const [sendError, setSendError] = useState('');

  const change = (key) => (event) => {
    setValues((current) => ({ ...current, [key]: event.target.value }));
    setErrors((current) => ({ ...current, [key]: undefined }));
  };

  const send = async () => {
    if (sending) return;
    const found = validatePasswordResetRequest(values);
    setErrors(found);
    setSendError('');
    if (Object.keys(found).length > 0) return;
    setSending(true);
    try {
      const response = await authApi.requestPasswordReset({
        account: values.account.trim(),
        contact: values.contact.trim(),
        note: values.note.trim() || null,
      });
      setSentMessage(response?.message || 'Đã gửi yêu cầu. Admin sẽ liên hệ với bạn.');
    } catch (error) {
      setSendError(getUserFacingError(error, 'Không gửi được yêu cầu. Vui lòng thử lại.'));
    } finally {
      setSending(false);
    }
  };

  return (
    <Modal
      open={open}
      title="Quên mật khẩu"
      onCancel={onClose}
      destroyOnHidden
      // .login-page is a fixed overlay at z-index 9999 (LoginPage.css); antd's default 1000 sits under it.
      zIndex={10000}
      footer={sentMessage
        ? <Button type="primary" onClick={onClose}>Đóng</Button>
        : [
          <Button key="cancel" onClick={onClose}>Hủy</Button>,
          <Button key="send" type="primary" loading={sending} onClick={send}>Gửi yêu cầu</Button>,
        ]}
    >
      {sentMessage ? (
        <div className="forgot-password">
          <Alert type="success" showIcon title={sentMessage} />
          <p className="forgot-password__hint">
            Để bảo vệ tài khoản, admin có thể hỏi lại để xác minh bạn trước khi gửi mật khẩu tạm.
            Sau khi đăng nhập bằng mật khẩu tạm, hãy đổi mật khẩu mới.
          </p>
        </div>
      ) : (
        <div className="forgot-password">
          <p className="forgot-password__hint">
            Gửi yêu cầu cho admin. Admin sẽ kiểm tra rồi gửi mật khẩu tạm cho bạn.
          </p>
          {sendError && <Alert type="error" showIcon title={sendError} />}
          <Field id="forgot-account" label="Email hoặc MSSV của tài khoản" error={errors.account}>
            <Input
              id="forgot-account"
              value={values.account}
              maxLength={254}
              placeholder="Ví dụ: anvse123456@fpt.edu.vn hoặc SE123456"
              status={errors.account ? 'error' : undefined}
              aria-invalid={Boolean(errors.account)}
              onChange={change('account')}
              onPressEnter={send}
            />
          </Field>
          <Field id="forgot-contact" label="Email hoặc số điện thoại để admin liên hệ" error={errors.contact}>
            <Input
              id="forgot-contact"
              value={values.contact}
              maxLength={254}
              placeholder="Email hoặc số điện thoại"
              status={errors.contact ? 'error' : undefined}
              aria-invalid={Boolean(errors.contact)}
              onChange={change('contact')}
              onPressEnter={send}
            />
          </Field>
          <Field id="forgot-note" label="Ghi chú (không bắt buộc)" error={errors.note}>
            <TextArea
              id="forgot-note"
              value={values.note}
              maxLength={500}
              showCount
              autoSize={{ minRows: 2, maxRows: 5 }}
              placeholder="Ví dụ: lớp, môn học, thời gian có thể liên hệ"
              onChange={change('note')}
            />
          </Field>
        </div>
      )}
    </Modal>
  );
}
