import { useState } from 'react';
import { ArrowRight, Lock, Mail } from 'lucide-react';
import { takeAuthNotice } from '../services/sessionNotice';
import TutorMascot from '../../../components/common/TutorMascot';
import FptWordmark from './FptWordmark';
import GoogleSignInButton from './GoogleSignInButton';
import ForgotPasswordDialog from './ForgotPasswordDialog';

function LoginAuthCard({
  email,
  fieldErrors = {},
  handleSubmit,
  handleGoogleCredential,
  isLoading,
  password,
  setEmail,
  setPassword,
}) {
  const [notice] = useState(takeAuthNotice);
  const [showForgot, setShowForgot] = useState(false);
  return (
    <section className="login-auth-card" aria-label="Biểu mẫu đăng nhập">
      <div className="login-card-header">
        <div className="login-auth-brand-row">
          <TutorMascot
            size="md"
            className="login-auth-mascot"
            alt="Biểu tượng FPT University AI Tutor"
          />
          <div className="login-brand-mark">
            <FptWordmark className="is-compact" />
            <span className="brand-university">University</span>
            <small>AI Tutor</small>
          </div>
        </div>
        <h2>Chào mừng bạn quay lại</h2>
        <p>Đăng nhập để tiếp tục phiên học của bạn.</p>
      </div>

      {notice && !fieldErrors.form && (
        <p className="login-form-notice" role="status">{notice}</p>
      )}

      {fieldErrors.form && (
        <p className="login-form-error" role="alert">{fieldErrors.form}</p>
      )}

      <form onSubmit={handleSubmit} className="login-form" noValidate>
        <label className="login-field">
          <span>Email</span>
          <div className={`login-input-wrap${fieldErrors.email ? ' login-input-wrap--error' : ''}`}>
            <Mail size={18} aria-hidden="true" />
            <input
              type="email"
              placeholder="Email"
              required
              value={email}
              maxLength={254}
              aria-invalid={Boolean(fieldErrors.email)}
              aria-describedby={fieldErrors.email ? 'login-email-error' : undefined}
              onChange={(event) => setEmail(event.target.value)}
            />
          </div>
          {fieldErrors.email && (
            <span id="login-email-error" className="login-field-error" role="alert">
              {fieldErrors.email}
            </span>
          )}
        </label>

        <label className="login-field">
          <span>Mật khẩu</span>
          <div className={`login-input-wrap${fieldErrors.password ? ' login-input-wrap--error' : ''}`}>
            <Lock size={18} aria-hidden="true" />
            <input
              type="password"
              placeholder="Mật khẩu"
              required
              value={password}
              maxLength={128}
              aria-invalid={Boolean(fieldErrors.password)}
              aria-describedby={fieldErrors.password ? 'login-password-error' : undefined}
              onChange={(event) => setPassword(event.target.value)}
            />
          </div>
          {fieldErrors.password && (
            <span id="login-password-error" className="login-field-error" role="alert">
              {fieldErrors.password}
            </span>
          )}
        </label>

        <div className="login-forgot">
          <button
            type="button"
            className="login-forgot-link"
            aria-haspopup="dialog"
            onClick={() => setShowForgot(true)}
          >
            Quên mật khẩu?
          </button>
        </div>
        {showForgot && (
          <ForgotPasswordDialog
            open
            initialAccount={email}
            onClose={() => setShowForgot(false)}
          />
        )}

        <button type="submit" className="login-submit btn btn-primary" disabled={isLoading}>
          {isLoading ? 'Đang xử lý...' : <>Đăng nhập <ArrowRight size={18} /></>}
        </button>
      </form>

      <div className="login-auth-divider" role="separator" aria-label="hoặc">
        <span>hoặc</span>
      </div>

      <GoogleSignInButton onCredential={handleGoogleCredential} isLoading={isLoading} />
    </section>
  );
}

export default LoginAuthCard;
