import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import AdminStudentProfilesPage from '../../src/features/admin/student-profiles/AdminStudentProfilesPage';
import { profileApi } from '../../src/services/profileApi';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/studentProfileApi', () => ({
  studentProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));

const students = [
  { userId: 'u1', studentCode: 'SE1', fullName: 'Nguyễn Văn An', email: 'an@x.vn', active: true, hasProfile: true, major: 'SE' },
  { userId: 'u2', studentCode: 'SE2', fullName: 'Trần Bình', email: 'binh@x.vn', active: true, hasProfile: false },
];

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <AdminStudentProfilesPage />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  studentProfileApi.adminList.mockResolvedValue(students);
  studentProfileApi.get.mockResolvedValue({ userId: 'u1', major: 'SE', religion: 'Không' });
  studentProfileApi.update.mockImplementation(async (_, payload) => payload);
  studentProfileApi.remove.mockResolvedValue({ deleted: true });
  profileApi.get.mockResolvedValue({ userId: 'u1', fullName: 'Nguyễn Văn An', email: 'an@x.vn', phone: '0900000000' });
  profileApi.update.mockImplementation(async (_, payload) => payload);
});

afterEach(() => closeActiveConfirm());

describe('AdminStudentProfilesPage', () => {
  it('lists students and filters by keyword', async () => {
    renderPage();
    expect(await screen.findByText('Nguyễn Văn An')).toBeInTheDocument();
    expect(screen.getByText('1 / 2 sinh viên đã có hồ sơ.')).toBeInTheDocument();

    fireEvent.change(screen.getByPlaceholderText(/Tìm MSSV/), { target: { value: 'binh@' } });

    expect(screen.queryByText('Nguyễn Văn An')).not.toBeInTheDocument();
    expect(screen.getByText('Trần Bình')).toBeInTheDocument();
  });

  it('lets an admin change academic fields and keeps the other stored values', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa hồ sơ an@x.vn' }));
    const major = await screen.findByLabelText('Ngành', { selector: 'input' });
    await waitFor(() => expect(major).toHaveValue('SE'));

    fireEvent.change(major, { target: { value: 'AI' } });
    fireEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));

    await waitFor(() => expect(studentProfileApi.update).toHaveBeenCalledWith(
      'u1',
      expect.objectContaining({ major: 'AI', religion: 'Không' }),
    ));
  });

  it('cannot save while the stored profile is not loaded, so nothing is blanked', async () => {
    studentProfileApi.get.mockRejectedValue(new Error('network'));
    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa hồ sơ an@x.vn' }));

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Lưu thay đổi' })).toBeDisabled();
    expect(studentProfileApi.update).not.toHaveBeenCalled();
  });

  it('deletes a stored profile only after confirmation', async () => {
    renderPage();
    expect(await screen.findByRole('button', { name: 'Xóa hồ sơ binh@x.vn' })).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: 'Xóa hồ sơ an@x.vn' }));
    expect(studentProfileApi.remove).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole('button', { name: 'Xóa hồ sơ' }));

    await waitFor(() => expect(studentProfileApi.remove).toHaveBeenCalledWith('u1'));
    await waitFor(() => expect(studentProfileApi.adminList).toHaveBeenCalledTimes(2));
  });
});
