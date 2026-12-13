import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StudentProfilePage from '../../src/features/student/profile/StudentProfilePage';
import { getProfileCompletion } from '../../src/features/student/profile/studentProfileRules';
import { profileApi } from '../../src/services/profileApi';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/studentProfileApi', () => ({
  studentProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn(), courseProgress: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));

const account = { userId: 'u1', fullName: 'Nguyễn Văn An', email: 'an@x.vn', phone: '0901234567' };

const enrolled = [
  { id: 'e1', courseId: 'CEA201', classId: 'CEA201-01', status: 'ACTIVE', enrolledAt: '2026-08-14T08:00:00' },
  { id: 'e2', courseId: 'CSD203', classId: 'CSD203-01', status: 'COMPLETED', enrolledAt: '2026-12-04T23:30:00' },
  { id: 'e3', courseId: 'PRF192', classId: 'PRF192-01', status: 'ACTIVE', enrolledAt: '2026-12-04T08:00:00' },
];
const progress = [
  { courseId: 'CEA201', courseName: 'Kiến trúc máy tính', questionCount: 5, answeredCount: 10, correctCount: 7, correctRate: 70 },
  { courseId: 'CSD203', courseName: 'Cấu trúc dữ liệu', questionCount: 2, answeredCount: 3, correctCount: 1, correctRate: 33.3 },
  { courseId: 'PRF192', courseName: 'Lập trình C', questionCount: 0, answeredCount: 0, correctCount: 0, correctRate: null },
];

function renderPage(studentEnrollments = []) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <StudentProfilePage currentUser={{ id: 'u1', ...account }} enrollment={{ studentEnrollments }} />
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
  studentProfileApi.courseProgress.mockResolvedValue(progress);
});

describe('StudentProfilePage', () => {
  it('counts the filled fields and names the missing ones', async () => {
    renderPage();
    // Filled: phone and idNumber.
    expect(await screen.findByText('Đã điền 2/16 ô')).toBeInTheDocument();
    expect(screen.getByText(/còn thiếu 2 ô: Ngày cấp, Nơi cấp/)).toBeInTheDocument();
    expect(screen.getByText('K16', { selector: '.student-profile-chip' })).toBeInTheDocument();
  });

  it('treats blanks as missing and leaves school-managed fields out', () => {
    const completion = getProfileCompletion({ gender: 'Nam', religion: '  ', major: 'SE', campus: 'HCM' });
    expect(completion.filled).toBe(1);
    const missingLabels = completion.missing.flatMap((section) => section.labels);
    expect(missingLabels).toContain('Tôn giáo');
    expect(missingLabels).not.toContain('Chuyên ngành');
    expect(missingLabels).not.toContain('Cơ sở');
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
    type('Số điện thoại', 'abc');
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

  it('offers the student only their personal fields and sends nothing else', async () => {
    await openForm();
    expect(screen.getByText('MSSV:', { exact: false })).toHaveTextContent('Họ tên: Nguyễn Văn An');
    const labels = [...document.querySelectorAll('.student-profile-form label')].map((label) => label.textContent);
    expect(labels).toEqual([
      'Ngày sinh', 'Giới tính', 'Dân tộc', 'Tôn giáo', 'Quốc tịch',
      'Số điện thoại', 'Địa chỉ theo sổ hộ khẩu', 'Tỉnh/TP', 'Phường/Xã',
      'CMND/CCCD', 'Ngày cấp', 'Nơi cấp',
      'Mã BHYT', 'Cơ sở khám chữa bệnh', 'Hiệu lực từ', 'Hết hiệu lực',
    ]);
    type('Phường/Xã', 'Phường Long Khánh');
    save();

    await waitFor(() => expect(studentProfileApi.update).toHaveBeenCalled());
    const details = studentProfileApi.update.mock.calls[0][1];
    expect(details.ward).toBe('Phường Long Khánh');
    // The server rejects the whole request when a student sends an admin field.
    ['major', 'cohort', 'campus', 'parentName', 'passportNumber', 'secondaryEmail', 'parentShareConsent']
      .forEach((key) => expect(details).not.toHaveProperty(key));
    expect(Object.keys(profileApi.update.mock.calls[0][1]).sort()).toEqual(['address', 'city', 'phone']);
  });

  it('opens only the password form from the change password button', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('button', { name: /Đổi mật khẩu/ }));
    expect(await screen.findByLabelText('Mật khẩu hiện tại')).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Hồ sơ/ })).not.toBeInTheDocument();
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

describe('Enrolled courses', () => {
  const codes = () => [...document.querySelectorAll('.student-profile-table tbody strong')].map((cell) => cell.textContent);
  const filter = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

  it('shows the course name and the correct rate of each course', async () => {
    renderPage(enrolled);
    expect(await screen.findByText('70% (đúng 7/10)')).toBeInTheDocument();
    expect(screen.getByText('Kiến trúc máy tính')).toBeInTheDocument();
    expect(screen.getByText('Chưa trả lời')).toBeInTheDocument();
    expect(studentProfileApi.courseProgress).toHaveBeenCalledWith('u1');
  });

  it('filters by text, status, enrolment date and correct rate', async () => {
    renderPage(enrolled);
    await screen.findByText('70% (đúng 7/10)');

    filter('Tìm môn', 'cau truc');
    expect(codes()).toEqual(['CSD203']);
    filter('Tìm môn', '');

    filter('Trạng thái', 'ACTIVE');
    expect(codes()).toEqual(['CEA201', 'PRF192']);
    filter('Tỉ lệ đúng', 'none');
    expect(codes()).toEqual(['PRF192']);
    expect(screen.getByText('Học phần đang ghi danh (1/3)')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Xóa lọc' }));
    expect(codes()).toHaveLength(3);

    // Both ends are included, also late in the evening.
    filter('Ghi danh từ ngày', '2026-12-04');
    filter('Đến ngày', '2026-12-04');
    expect(codes()).toEqual(['CSD203', 'PRF192']);
    filter('Tỉ lệ đúng', 'high');
    expect(screen.getByText('Không có học phần nào khớp với bộ lọc.')).toBeInTheDocument();
  });

  it('keeps the list and says so when the numbers cannot be loaded', async () => {
    studentProfileApi.courseProgress.mockRejectedValue(new Error('network'));
    renderPage(enrolled);
    expect(await screen.findByText(/Không tải được số câu hỏi/)).toBeInTheDocument();
    expect(codes()).toHaveLength(3);
    expect(screen.queryByText('Chưa trả lời')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Tỉ lệ đúng')).toBeDisabled();
  });
});
