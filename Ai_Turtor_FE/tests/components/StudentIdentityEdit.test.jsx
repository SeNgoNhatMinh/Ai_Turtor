import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StudentProfileEditModal from '../../src/features/student/profile/StudentProfileEditModal';
import { profileApi } from '../../src/services/profileApi';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));
vi.mock('../../src/services/studentProfileApi', () => ({
  studentProfileApi: { get: vi.fn(), update: vi.fn() },
}));

function renderModal(props) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <StudentProfileEditModal isOpen userId="sv1" onClose={vi.fn()} {...props} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  profileApi.get.mockResolvedValue({ userId: 'sv1', fullName: 'Nguyễn Minh', email: 'minh@x.vn' });
  profileApi.update.mockResolvedValue({ userId: 'sv1', fullName: 'Nguyễn Minh' });
  studentProfileApi.get.mockResolvedValue({ userId: 'sv1', studentCode: 'SE160001', email: 'minh@x.vn' });
  studentProfileApi.update.mockResolvedValue({ userId: 'sv1', studentCode: 'SE160099', email: 'minh2@x.vn' });
});

describe('Admin edits a student\'s MSSV and email', () => {
  it('sends the new MSSV and email with the student profile, before the account fields', async () => {
    renderModal({ isAdmin: true });
    const code = await screen.findByLabelText('MSSV');
    await waitFor(() => expect(code).toHaveValue('SE160001'));
    fireEvent.change(code, { target: { value: 'se160099' } });
    fireEvent.change(screen.getByLabelText('Email đăng nhập'), { target: { value: 'minh2@x.vn' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu thay đổi/ }));

    await waitFor(() => expect(studentProfileApi.update).toHaveBeenCalledWith(
      'sv1', expect.objectContaining({ studentCode: 'SE160099', email: 'minh2@x.vn' }),
    ));
    await waitFor(() => expect(profileApi.update).toHaveBeenCalled());
    expect(studentProfileApi.update.mock.invocationCallOrder[0]).toBeLessThan(profileApi.update.mock.invocationCallOrder[0]);
  });

  it('refuses a badly formed MSSV or email before saving', async () => {
    renderModal({ isAdmin: true });
    const code = await screen.findByLabelText('MSSV');
    await waitFor(() => expect(code).toHaveValue('SE160001'));
    fireEvent.change(code, { target: { value: '160099' } });
    fireEvent.change(screen.getByLabelText('Email đăng nhập'), { target: { value: 'not-an-email' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu thay đổi/ }));

    expect(await screen.findByText(/MSSV có dạng SE và 6 chữ số/)).toBeInTheDocument();
    expect(await screen.findByText('Email không hợp lệ')).toBeInTheDocument();
    expect(studentProfileApi.update).not.toHaveBeenCalled();
  });

  it('does not let a student change their own MSSV or email', async () => {
    renderModal({ isAdmin: false });
    await screen.findByText(/MSSV:/);
    expect(screen.queryByLabelText('MSSV')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Email đăng nhập')).not.toBeInTheDocument();
  });
});
