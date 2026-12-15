import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import AdminStaffProfilesPage from '../../src/features/admin/staff-profiles/AdminStaffProfilesPage';
import { profileApi } from '../../src/services/profileApi';
import { staffProfileApi } from '../../src/services/staffProfileApi';

vi.mock('../../src/services/staffProfileApi', () => ({
  staffProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));

const staff = [
  { userId: 't1', staffCode: 'GV1', fullName: 'Trần Bình', email: 'binh@x.vn', role: 'TEACHER', active: true, hasProfile: true },
  { userId: 's1', staffCode: 'SR1', fullName: 'Võ Em', email: 'em@x.vn', role: 'SENIOR_MENTOR', active: true, hasProfile: false },
];

beforeEach(() => {
  vi.clearAllMocks();
  staffProfileApi.adminList.mockResolvedValue(staff);
  staffProfileApi.get.mockResolvedValue({ userId: 't1', staffCode: 'GV1', department: 'SE', officeRoom: 'P.201' });
  staffProfileApi.update.mockImplementation(async (_, payload) => payload);
  staffProfileApi.remove.mockResolvedValue({ deleted: true });
  profileApi.get.mockResolvedValue({ userId: 't1', fullName: 'Trần Bình', email: 'binh@x.vn', phone: '0900000000' });
  profileApi.update.mockImplementation(async (_, payload) => payload);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><AdminStaffProfilesPage /></QueryClientProvider>);
});

afterEach(() => closeActiveConfirm());

describe('AdminStaffProfilesPage', () => {
  it('lists both roles and filters by role', async () => {
    expect(await screen.findByText('Trần Bình')).toBeInTheDocument();
    expect(screen.getByText('1 / 2 tài khoản đã có hồ sơ.')).toBeInTheDocument();
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo vai trò' }));
    fireEvent.click(await screen.findByText('Senior Mentor', { selector: '.ant-select-item-option-content' }));
    expect(screen.queryByText('Trần Bình')).not.toBeInTheDocument();
    expect(screen.getByText('Võ Em')).toBeInTheDocument();
  });

  it('lets an admin change work fields and keeps the other stored values', async () => {
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa hồ sơ binh@x.vn' }));
    const department = await screen.findByLabelText('Bộ môn', { selector: 'input' });
    await waitFor(() => expect(department).toHaveValue('SE'));
    fireEvent.change(department, { target: { value: 'AI' } });
    fireEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));
    await waitFor(() => expect(staffProfileApi.update).toHaveBeenCalledWith(
      't1', expect.objectContaining({ department: 'AI', officeRoom: 'P.201' }),
    ));
  });

  it('deletes a stored profile only after confirmation', async () => {
    expect(await screen.findByRole('button', { name: 'Xóa hồ sơ em@x.vn' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'Xóa hồ sơ binh@x.vn' }));
    expect(staffProfileApi.remove).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole('button', { name: 'Xóa hồ sơ' }));
    await waitFor(() => expect(staffProfileApi.remove).toHaveBeenCalledWith('t1'));
  });
});
