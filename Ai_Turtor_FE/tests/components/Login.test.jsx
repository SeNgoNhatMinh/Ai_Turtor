import {
  fireEvent, render, screen, waitFor, within,
} from '@testing-library/react';
import {
  afterEach, beforeEach, describe, expect, it, vi,
} from 'vitest';
import LoginPage from '../../src/features/auth/LoginPage';
import { authApi } from '../../src/services/authApi';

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

  it('lets a user who forgot the password send a request to the admin', async () => {
    const send = vi.spyOn(authApi, 'requestPasswordReset').mockResolvedValue({
      sent: true,
      message: 'Đã gửi yêu cầu. Admin sẽ kiểm tra và liên hệ với bạn qua thông tin liên lạc đã ghi.',
    });
    const login = vi.spyOn(authApi, 'login');
    render(<LoginPage onLoginSuccess={vi.fn()} triggerToast={vi.fn()} />);

    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'an@fpt.edu.vn' } });
    fireEvent.click(screen.getByRole('button', { name: 'Quên mật khẩu?' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Email hoặc MSSV của tài khoản')).toHaveValue('an@fpt.edu.vn');

    fireEvent.change(within(dialog).getByLabelText('Email hoặc số điện thoại để admin liên hệ'), {
      target: { value: 'zalo' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: /Gửi yêu cầu/ }));
    expect(await within(dialog).findByText('Phải là email hoặc số điện thoại.')).toBeInTheDocument();
    expect(send).not.toHaveBeenCalled();

    fireEvent.change(within(dialog).getByLabelText('Email hoặc số điện thoại để admin liên hệ'), {
      target: { value: '0912 345 678' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: /Gửi yêu cầu/ }));
    expect(await within(dialog).findByText(/Đã gửi yêu cầu/)).toBeInTheDocument();
    expect(send).toHaveBeenCalledWith({ account: 'an@fpt.edu.vn', contact: '0912 345 678', note: null });
    expect(login).not.toHaveBeenCalled();
    send.mockRestore();
    login.mockRestore();
  });

  it('shows the server message when too many requests were sent', async () => {
    const send = vi.spyOn(authApi, 'requestPasswordReset')
      .mockRejectedValue(Object.assign(new Error('Bạn đã gửi nhiều yêu cầu. Vui lòng thử lại sau 12 phút.'), { status: 429 }));
    render(<LoginPage onLoginSuccess={vi.fn()} triggerToast={vi.fn()} />);

    fireEvent.click(screen.getByRole('button', { name: 'Quên mật khẩu?' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Email hoặc MSSV của tài khoản'), { target: { value: 'SE123456' } });
    fireEvent.change(within(dialog).getByLabelText('Email hoặc số điện thoại để admin liên hệ'), { target: { value: 'an@gmail.com' } });
    fireEvent.click(within(dialog).getByRole('button', { name: /Gửi yêu cầu/ }));
    expect(await within(dialog).findByText(/thử lại sau 12 phút/)).toBeInTheDocument();
    send.mockRestore();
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

  // Tests above render the page with the client id of the local .env file, which adds the script.
  beforeEach(() => {
    document.head.querySelectorAll(GOOGLE_SCRIPT).forEach((script) => script.remove());
  });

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
