import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import PasswordResetNotice from '../../src/features/admin/management/PasswordResetNotice';
import PasswordResetRequestsPage from '../../src/features/admin/management/PasswordResetRequestsPage';
import { passwordResetRequestsApi } from '../../src/services/adminManagementApi';

vi.mock('../../src/services/adminManagementApi', () => ({
  passwordResetRequestsApi: {
    list: vi.fn(), pendingCount: vi.fn(), reset: vi.fn(), close: vi.fn(),
  },
}));

const person = (id, fullName, extra = {}) => ({
  userId: id, fullName, email: `${id}@fpt.edu.vn`, studentCode: 'SE123456', role: 'STUDENT', locked: false, deleted: false, ...extra,
});
const request = (id, extra) => ({
  id, account: 'SE123456', contact: '0912345678', note: null, status: 'PENDING', createdAt: '2026-12-27T08:00:00', sendCount: 1, contactIsAccountEmail: false, ...extra,
});
const requests = [
  request('r1', { user: person('an', 'Nguyễn Văn An', { locked: true }) }),
  request('r2', { account: 'SE999999', user: null }),
  request('r3', { status: 'DONE', user: person('binh', 'Trần Bình'), handledByName: 'Quản trị viên', handledAt: '2026-12-26T08:00:00' }),
];

const renderWith = (page) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{page}</QueryClientProvider>,
);
const confirmHost = () => document.querySelector('.app-confirm-host');

beforeEach(() => {
  vi.clearAllMocks();
  passwordResetRequestsApi.list.mockResolvedValue(requests);
});
afterEach(() => closeActiveConfirm());

describe('PasswordResetRequestsPage', () => {
  it('shows the pending requests and offers no reset when no account matches', async () => {
    renderWith(<PasswordResetRequestsPage />);
    expect(await screen.findByText('Nguyễn Văn An')).toBeInTheDocument();
    expect(screen.getByText('Khác email tài khoản')).toBeInTheDocument();
    expect(screen.getByText('Không tìm thấy tài khoản')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Đặt lại mật khẩu cho SE999999' })).toBeDisabled();
    expect(screen.queryByText('Trần Bình')).not.toBeInTheDocument();
  });

  it('warns before the reset, then shows the temporary password once', async () => {
    passwordResetRequestsApi.reset.mockResolvedValue({ temporaryPassword: 'Abc234xyzQ' });
    renderWith(<PasswordResetRequestsPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Đặt lại mật khẩu cho Nguyễn Văn An' }));
    await waitFor(() => expect(confirmHost()).toHaveTextContent('khác email tài khoản (an@fpt.edu.vn)'));
    expect(confirmHost()).toHaveTextContent('Tài khoản đang bị khóa');
    expect(passwordResetRequestsApi.reset).not.toHaveBeenCalled();

    fireEvent.click(within(confirmHost()).getByRole('button', { name: 'Đặt lại mật khẩu' }));
    expect(await screen.findByText('Abc234xyzQ')).toBeInTheDocument();
    expect(passwordResetRequestsApi.reset).toHaveBeenCalledWith('r1');
    await waitFor(() => expect(passwordResetRequestsApi.list).toHaveBeenCalledTimes(2));
  });

  it('closes a request with the reason and changes no password', async () => {
    passwordResetRequestsApi.close.mockResolvedValue({});
    renderWith(<PasswordResetRequestsPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Đóng yêu cầu của SE999999' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Lý do đóng yêu cầu'), { target: { value: ' Không xác minh được ' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Đóng yêu cầu' }));
    await waitFor(() => expect(passwordResetRequestsApi.close).toHaveBeenCalledWith('r2', 'Không xác minh được'));
    expect(passwordResetRequestsApi.reset).not.toHaveBeenCalled();
  });

  it('loads the list again when another admin already handled the request', async () => {
    passwordResetRequestsApi.reset.mockRejectedValue(new Error('Yêu cầu này đã được xử lý.'));
    renderWith(<PasswordResetRequestsPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Đặt lại mật khẩu cho Nguyễn Văn An' }));
    await waitFor(() => expect(confirmHost()).not.toBeNull());
    fireEvent.click(await within(confirmHost()).findByRole('button', { name: 'Đặt lại mật khẩu' }));
    await waitFor(() => expect(passwordResetRequestsApi.list).toHaveBeenCalledTimes(2));
  });
});

describe('PasswordResetNotice', () => {
  it('tells the admin how many requests wait and opens the page', async () => {
    passwordResetRequestsApi.pendingCount.mockResolvedValue(2);
    const onNavigate = vi.fn();
    renderWith(<PasswordResetNotice onNavigate={onNavigate} />);
    expect(await screen.findByText('2 yêu cầu quên mật khẩu đang chờ xử lý.')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Xem yêu cầu' }));
    expect(onNavigate).toHaveBeenCalledWith('/admin/password-reset-requests');
  });

  it('shows nothing when nobody waits', async () => {
    passwordResetRequestsApi.pendingCount.mockResolvedValue(0);
    const { container } = renderWith(<PasswordResetNotice />);
    await waitFor(() => expect(passwordResetRequestsApi.pendingCount).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
