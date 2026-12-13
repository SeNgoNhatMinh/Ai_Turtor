import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StudentProfilePage from '../../src/features/student/profile/StudentProfilePage';
import { getProfileCompletion } from '../../src/features/student/profile/studentProfileRules';
import { profileApi } from '../../src/services/profileApi';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/studentProfileApi', () => ({
  studentProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));

const account = { userId: 'u1', fullName: 'Nguyễn Văn An', email: 'an@x.vn', phone: '0901234567' };

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <StudentProfilePage currentUser={{ id: 'u1', ...account }} enrollment={{ studentEnrollments: [] }} />
    </QueryClientProvider>,
  );
}

async function openForm() {
  renderPage();
  await screen.findByText(/^Đã điền/);
  fireEvent.click(screen.getByRole('button', { name: /Cập nhật hồ sơ/ }));
  await screen.findByRole('button', { name: 'Lưu thay đổi' });
  await waitFor(() => expect(screen.getByLabelText('CMND/CCCD', { selector: 'input' })).toHaveValue('012345678901'));
}
const type = (label, value) => fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), { target: { value } });
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));

beforeEach(() => {
  vi.clearAllMocks();
  profileApi.get.mockResolvedValue(account);
  profileApi.update.mockImplementation(async (_, payload) => payload);
  studentProfileApi.get.mockResolvedValue({ userId: 'u1', cohort: 'K16', idNumber: '012345678901' });
  studentProfileApi.update.mockImplementation(async (_, payload) => payload);
});

describe('StudentProfilePage', () => {
  it('counts the filled fields and names the missing ones', async () => {
    renderPage();
    // Filled: phone and idNumber.
    expect(await screen.findByText('Đã điền 2/26 ô')).toBeInTheDocument();
    expect(screen.getByText(/còn thiếu 4 ô: Ngày cấp, Nơi cấp, Hộ chiếu, Hết hạn HC/)).toBeInTheDocument();
    expect(screen.getByText('K16', { selector: '.student-profile-chip' })).toBeInTheDocument();
  });

  it('treats blanks as missing and leaves school-managed fields out', () => {
    const completion = getProfileCompletion({ gender: 'Nam', religion: '  ', major: 'SE' });
    expect(completion.filled).toBe(1);
    expect(completion.missing.map((section) => section.title)).not.toContain('Học thuật');
  });

  it('masks the ID number until the student asks to see it', async () => {
    renderPage();
    expect(await screen.findByText('•••••••••901')).toBeInTheDocument();
    expect(screen.queryByText('012345678901')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Hiện CMND/CCCD' }));
    expect(screen.getByText('012345678901')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Ẩn CMND/CCCD' }));
    expect(screen.queryByText('012345678901')).not.toBeInTheDocument();
  });

  it('warns when the profile cannot be loaded instead of showing it as empty', async () => {
    studentProfileApi.get.mockRejectedValue(new Error('network'));
    renderPage();
    expect(await screen.findByRole('alert')).toHaveTextContent('hãy tải lại trang');
    expect(screen.queryByText(/^Đã điền/)).not.toBeInTheDocument();
  });

  it('refuses bad phone, ID number and insurance dates', async () => {
    await openForm();
    type('Điện thoại PH', 'abc');
    type('CMND/CCCD', '12345');
    type('Hiệu lực từ', '2026-06-01');
    type('Hết hiệu lực', '2026-05-31');
    save();

    expect(await screen.findByText(/Số điện thoại gồm 10 hoặc 11 chữ số/)).toBeInTheDocument();
    expect(await screen.findByText('CMND có 9 chữ số, CCCD có 12 chữ số')).toBeInTheDocument();
    expect(await screen.findByText('Ngày hết hiệu lực không được trước ngày hiệu lực')).toBeInTheDocument();
    expect(studentProfileApi.update).not.toHaveBeenCalled();
    expect(profileApi.update).not.toHaveBeenCalled();
  });

  it('saves phone and ID numbers without separators', async () => {
    await openForm();
    type('Số điện thoại', '0909 888.777');
    type('CMND/CCCD', '001 202 003 004');
    save();

    await waitFor(() => expect(studentProfileApi.update).toHaveBeenCalledWith('u1', expect.objectContaining({ idNumber: '001202003004' })));
    expect(profileApi.update).toHaveBeenCalledWith('u1', expect.objectContaining({ phone: '0909888777' }));
  });
});
