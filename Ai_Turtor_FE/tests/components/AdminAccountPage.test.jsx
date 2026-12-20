import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AdminAccountPage from '../../src/features/admin/account/AdminAccountPage';
import { adminAcademicApi } from '../../src/services/adminAcademicApi';
import { diagnosticsApi } from '../../src/services/diagnosticsApi';
import { profileApi } from '../../src/services/profileApi';

vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));
vi.mock('../../src/services/diagnosticsApi', () => ({ diagnosticsApi: { getAdminStats: vi.fn() } }));
vi.mock('../../src/services/adminAcademicApi', () => ({ adminAcademicApi: { getCourses: vi.fn() } }));

const admin = { userId: 'a1', fullName: 'System Admin', email: 'admin@x.vn', phone: '0901234567', role: 'ADMIN' };
const updateCurrentUser = vi.fn();
const Path = () => <output data-testid="path">{useLocation().pathname}</output>;

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <AdminAccountPage currentUser={{ id: 'a1', ...admin }} updateCurrentUser={updateCurrentUser} />
        <Path />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function openForm() {
  renderPage();
  const button = screen.getByRole('button', { name: 'Cập nhật tài khoản' });
  await waitFor(() => expect(button).toBeEnabled());
  fireEvent.click(button);
  await waitFor(() => expect(screen.getByLabelText('Họ và tên')).toHaveValue('System Admin'));
}
const type = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));

beforeEach(() => {
  vi.clearAllMocks();
  profileApi.get.mockResolvedValue(admin);
  profileApi.update.mockImplementation(async (_, payload) => payload);
  diagnosticsApi.getAdminStats.mockResolvedValue({ users: 42, mentors: 7, escalations: 3 });
  adminAcademicApi.getCourses.mockResolvedValue([{}, {}]);
});

describe('AdminAccountPage', () => {
  it('shows the account and the system totals, and opens a list from a total', async () => {
    renderPage();
    expect(await screen.findByText('42')).toBeInTheDocument();
    expect(screen.getByText('Email đăng nhập').parentElement).toHaveTextContent('admin@x.vn');
    fireEvent.click(screen.getByRole('button', { name: 'Môn học: mở danh sách' }));
    expect(screen.getByTestId('path')).toHaveTextContent('/admin/academic/courses');
  });

  it('saves name and phone and updates the signed-in user', async () => {
    await openForm();
    type('Họ và tên', ' Trần Bình ');
    type('Số điện thoại', '0912 345 678');
    save();
    const payload = { fullName: 'Trần Bình', phone: '0912345678' };
    await waitFor(() => expect(profileApi.update).toHaveBeenCalledWith('a1', payload));
    await waitFor(() => expect(updateCurrentUser).toHaveBeenCalledWith(payload));
    expect(await screen.findByRole('heading', { name: 'Trần Bình' })).toBeInTheDocument();
  });

  it('blocks an invalid phone number', async () => {
    await openForm();
    type('Số điện thoại', '123');
    save();
    expect(await screen.findByText(/Số điện thoại gồm 10 hoặc 11 chữ số/)).toBeInTheDocument();
    expect(profileApi.update).not.toHaveBeenCalled();
  });

  it('does not open the form or show zeros when loading fails', async () => {
    profileApi.get.mockRejectedValue(new Error('down'));
    diagnosticsApi.getAdminStats.mockRejectedValue(new Error('down'));
    renderPage();
    expect(await screen.findByText(/Không tải được số liệu hệ thống/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cập nhật tài khoản' })).toBeDisabled();
    expect(screen.queryByText('0')).not.toBeInTheDocument();
  });
});
