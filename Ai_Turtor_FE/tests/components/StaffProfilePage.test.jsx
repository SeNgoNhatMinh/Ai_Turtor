import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import StaffProfilePage from '../../src/features/staff/profile/StaffProfilePage';
import { profileApi } from '../../src/services/profileApi';
import { staffProfileApi } from '../../src/services/staffProfileApi';

vi.mock('../../src/services/staffProfileApi', () => ({
  staffProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn(), workSummary: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));

const teacher = { userId: 't1', fullName: 'Trần Bình', email: 'binh@x.vn', phone: '0901234567', role: 'TEACHER' };

function renderPage(currentUser = { id: 't1', ...teacher }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <StaffProfilePage currentUser={currentUser} homeTab="teacher-classes" />
    </QueryClientProvider>,
  );
}

async function openForm() {
  renderPage();
  await screen.findByText(/^Đã điền/);
  fireEvent.click(screen.getByRole('button', { name: 'Cập nhật hồ sơ' }));
  await screen.findByRole('button', { name: 'Lưu thay đổi' });
  await waitFor(() => expect(screen.getByLabelText('Chuyên ngành', { selector: 'input' })).toHaveValue('Java'));
}
const type = (label, value) => fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), { target: { value } });
const save = () => fireEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }));

beforeEach(() => {
  vi.clearAllMocks();
  profileApi.get.mockResolvedValue(teacher);
  profileApi.update.mockImplementation(async (_, payload) => payload);
  staffProfileApi.get.mockResolvedValue({
    userId: 't1', staffCode: 'GV000001', specialization: 'Java', experienceYears: 0, department: 'Kỹ thuật phần mềm',
  });
  staffProfileApi.update.mockImplementation(async (_, payload) => payload);
  staffProfileApi.workSummary.mockResolvedValue({
    teacher: {
      classes: [{ courseId: 'PRF192', courseName: 'Lập trình C', classId: 'SE01', status: 'ACTIVE', studentCount: 31 }],
      questionsAnswered: 4,
      questionsOpen: 0,
    },
    senior: null,
  });
});

describe('StaffProfilePage', () => {
  it('shows the teacher profile, classes and answered questions', async () => {
    renderPage();
    expect(await screen.findByText('Lập trình C')).toBeInTheDocument();
    expect(screen.getByText('31')).toBeInTheDocument();
    expect(screen.getByText('Câu hỏi đang chờ').parentElement).toHaveTextContent('0');
    expect(screen.getByText('GV000001', { selector: '.student-profile-chip' })).toBeInTheDocument();
    // 0 years counts as filled: specialization, years and phone.
    expect(await screen.findByText('Đã điền 3/14 ô')).toBeInTheDocument();
  });

  it('shows the review work of a senior instead of classes', async () => {
    profileApi.get.mockResolvedValue({ ...teacher, role: 'SENIOR_MENTOR' });
    staffProfileApi.workSummary.mockResolvedValue({
      teacher: null,
      senior: { answerReviewsDecided: 5, knowledgeApproved: 2, knowledgeRejected: 1, expertTasksCreated: 7 },
    });
    renderPage({ id: 't1', ...teacher, role: 'SENIOR_MENTOR' });
    expect(await screen.findByText('Công việc kiểm duyệt')).toBeInTheDocument();
    expect(screen.getByText('Câu trả lời AI đã duyệt').parentElement).toHaveTextContent('5');
    expect(screen.queryByText(/Lớp được phân công/)).not.toBeInTheDocument();
    expect(screen.getByText('Hồ sơ Senior Mentor')).toBeInTheDocument();
  });

  it('offers only the own fields and never sends a field managed by the school', async () => {
    await openForm();
    const labels = [...document.querySelectorAll('.student-profile-form label')].map((label) => label.textContent);
    expect(labels).toEqual([
      'Ngày sinh', 'Giới tính', 'Quốc tịch', 'Chuyên ngành', 'Nơi đào tạo', 'Năm tốt nghiệp',
      'Số năm kinh nghiệm', 'Hướng nghiên cứu', 'Môn giảng dạy', 'Email khác', 'Số điện thoại', 'Phòng làm việc',
      'Giờ tiếp sinh viên', 'Nội dung giới thiệu',
    ]);
    type('Nơi đào tạo', 'AIT');
    type('Năm tốt nghiệp', '2005');
    type('Phòng làm việc', 'P.201');
    type('Số điện thoại', '0909 888.777');
    save();

    await waitFor(() => expect(profileApi.update).toHaveBeenCalled());
    const details = staffProfileApi.update.mock.calls[0][1];
    expect(details).toMatchObject({ officeRoom: 'P.201', trainingInstitution: 'AIT', graduationYear: '2005' });
    ['campus', 'department', 'jobTitle', 'position', 'contractType', 'joinDate', 'employmentStatus', 'degree']
      .forEach((key) => expect(details).not.toHaveProperty(key));
    expect(profileApi.update).toHaveBeenCalledWith('t1', { phone: '0909888777', bio: '' });
  });

  it('refuses a graduation year in the future', async () => {
    await openForm();
    type('Năm tốt nghiệp', '2999');
    save();
    expect(await screen.findByText(/Nhập năm từ 1950/)).toBeInTheDocument();
    expect(staffProfileApi.update).not.toHaveBeenCalled();
  });

  it('refuses a wrong number of years', async () => {
    await openForm();
    type('Số năm kinh nghiệm', '61');
    save();
    expect(await screen.findByText('Nhập số nguyên từ 0 đến 60')).toBeInTheDocument();
    expect(staffProfileApi.update).not.toHaveBeenCalled();
  });

  it('keeps the profile and says so when the work numbers cannot be loaded', async () => {
    staffProfileApi.workSummary.mockRejectedValue(new Error('network'));
    renderPage();
    expect(await screen.findByText(/Không tải được số liệu công việc/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Trần Bình' })).toBeInTheDocument();
  });
});
