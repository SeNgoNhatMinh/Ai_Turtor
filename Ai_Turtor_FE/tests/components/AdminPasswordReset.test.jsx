import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import UserAccountsTab from '../../src/features/admin/users/components/UserAccountsTab';
import { adminUsersApi } from '../../src/services/adminUsersApi';

const student = { id: 'u1', email: 'sv1@fpt.edu.vn', fullName: 'Nguyễn Văn A', role: 'STUDENT', isActive: true };

const usersState = (overrides = {}) => ({
  list: [student],
  total: 1,
  page: 0,
  pageSize: 20,
  loading: false,
  search: '',
  setSearch: vi.fn(),
  setPage: vi.fn(),
  reload: vi.fn(),
  openEdit: vi.fn(),
  closeEdit: vi.fn(),
  update: vi.fn(),
  remove: vi.fn(),
  passwordReset: null,
  resetPassword: vi.fn(),
  closePasswordReset: vi.fn(),
  ...overrides,
});

describe('Admin password reset', () => {
  afterEach(() => vi.restoreAllMocks());

  it('calls PUT /admin/users/{id}/reset-password', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ userId: 'u1', temporaryPassword: 'Abc234xyzQ' }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    const data = await adminUsersApi.resetAdminUserPassword('u1');

    expect(data.temporaryPassword).toBe('Abc234xyzQ');
    const [url, options] = fetchMock.mock.calls[0];
    expect(String(url)).toMatch(/\/admin\/users\/u1\/reset-password$/);
    expect(options.method).toBe('PUT');
  });

  it('shows the temporary password once and closes on confirm', async () => {
    const users = usersState({ passwordReset: { user: student, temporaryPassword: 'Abc234xyzQ' } });
    render(<UserAccountsTab users={users} />);

    expect(await screen.findByText('Abc234xyzQ')).toBeInTheDocument();
    expect(screen.getByText(/Họ đăng nhập rồi tự đổi mật khẩu/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Đã ghi lại' }));
    await waitFor(() => expect(users.closePasswordReset).toHaveBeenCalled());
  });
});
