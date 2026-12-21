import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import {
  afterEach, describe, expect, it, vi,
} from 'vitest';
import LoginPage from '../../src/features/auth/LoginPage';

describe('Login', () => {
  it('validates credentials before making a request', () => {
    const triggerToast = vi.fn();
    render(<LoginPage onLoginSuccess={vi.fn()} triggerToast={triggerToast} />);

    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: 'student@example.com' },
    });
    fireEvent.change(screen.getByLabelText('Mật khẩu'), {
      target: { value: '1' },
    });
    fireEvent.click(screen.getByRole('button', { name: /^Đăng nhập$/ }));

    expect(triggerToast).toHaveBeenCalledWith('Mật khẩu phải có ít nhất 6 ký tự.', 'error');
  });

  it('tells a user who forgot the password to contact the admin', () => {
    render(<LoginPage onLoginSuccess={vi.fn()} triggerToast={vi.fn()} />);

    expect(screen.queryByText('Vui lòng liên hệ admin.')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Quên mật khẩu?' }));
    expect(screen.getByText('Vui lòng liên hệ admin.')).toBeInTheDocument();
  });

  it('shows only the login form', () => {
    render(<LoginPage onLoginSuccess={vi.fn()} triggerToast={vi.fn()} />);

    expect(screen.getByRole('heading', { name: 'Chào mừng bạn quay lại' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toBeInTheDocument();
    expect(screen.getByLabelText('Mật khẩu')).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Tạo tài khoản' })).not.toBeInTheDocument();
    expect(screen.queryByText('Chưa có tài khoản? Đăng ký')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Họ và tên')).not.toBeInTheDocument();
  });
});

// The Google button is drawn by Google's own script (since 17/12), so the tests check what the
// page renders around it: a note when no client id is set, the button area and the script when it is.
describe('Google sign-in on the login page', () => {
  const GOOGLE_SCRIPT = 'script[src="https://accounts.google.com/gsi/client"]';
  const renderWithClientId = async (clientId) => {
    vi.stubEnv('VITE_GOOGLE_CLIENT_ID', clientId);
    vi.resetModules();
    const { default: Page } = await import('../../src/features/auth/LoginPage');
    render(<Page onLoginSuccess={vi.fn()} triggerToast={vi.fn()} />);
  };

  afterEach(() => {
    vi.unstubAllEnvs();
    vi.resetModules();
    document.head.querySelectorAll(GOOGLE_SCRIPT).forEach((script) => script.remove());
  });

  it('says Google sign-in is not set up when there is no client id', async () => {
    await renderWithClientId('');
    expect(screen.getByText('Đăng nhập Google chưa được cấu hình.')).toBeInTheDocument();
    expect(document.querySelector(GOOGLE_SCRIPT)).toBeNull();
  });

  it('shows the Google sign-in area and loads Google\'s script when a client id is set', async () => {
    await renderWithClientId('test-client.apps.googleusercontent.com');
    expect(screen.getByLabelText('Đăng nhập bằng Google')).toBeInTheDocument();
    expect(screen.queryByText('Đăng nhập Google chưa được cấu hình.')).not.toBeInTheDocument();
    await waitFor(() => expect(document.querySelector(GOOGLE_SCRIPT)).not.toBeNull());
  });
});
