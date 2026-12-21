import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import AdminCourses from '../../src/features/admin/overview/AdminCourses';
import AdminOverview from '../../src/features/admin/overview/AdminOverview';
import { adminAcademicApi } from '../../src/services/adminAcademicApi';
import { deletedAccountsApi } from '../../src/services/adminManagementApi';
import { adminUsersApi } from '../../src/services/adminUsersApi';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';
import { profileApi } from '../../src/services/profileApi';
import { staffProfileApi } from '../../src/services/staffProfileApi';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/studentProfileApi', () => ({
  studentProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn(), courseProgress: vi.fn() },
}));
vi.mock('../../src/services/staffProfileApi', () => ({
  staffProfileApi: { adminList: vi.fn(), get: vi.fn(), update: vi.fn(), remove: vi.fn() },
}));
vi.mock('../../src/services/profileApi', () => ({
  profileApi: { get: vi.fn(), update: vi.fn(), changePassword: vi.fn() },
}));
vi.mock('../../src/services/adminAcademicApi', () => ({
  adminAcademicApi: { getCourses: vi.fn(), createCourse: vi.fn(), updateCourse: vi.fn(), deleteCourse: vi.fn() },
}));
vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: {
    overview: vi.fn(), courses: vi.fn(), students: vi.fn(), teachers: vi.fn(), seniors: vi.fn(), student: vi.fn(), course: vi.fn(),
  },
}));
vi.mock('../../src/services/adminUsersApi', () => ({
  adminUsersApi: { getAdminUsers: vi.fn(), updateAdminUser: vi.fn(), resetAdminUserPassword: vi.fn(), deleteAdminUser: vi.fn() },
}));
vi.mock('../../src/services/adminManagementApi', () => ({
  deletedAccountsApi: { list: vi.fn() },
}));

const students = [
  {
    userId: 'sv1', studentCode: 'SE1001', fullName: 'Nguyễn An', email: 'an@x.vn', active: true, hasProfile: true, major: 'SE',
    currentTerm: 'Fall 2026', accountCreatedAt: '2026-09-01T08:30:00', lastLoginAt: '2026-12-18T21:05:00',
  },
  { userId: 'sv2', studentCode: 'SE1002', fullName: 'Lê Bình', email: 'binh@x.vn', active: false, hasProfile: false },
];
const staff = [
  { userId: 't1', staffCode: 'GV1', fullName: 'Trần Cường', email: 'cuong@x.vn', role: 'TEACHER', active: true, hasProfile: true },
  { userId: 's1', staffCode: 'SR1', fullName: 'Võ Dung', email: 'dung@x.vn', role: 'SENIOR_MENTOR', active: true, hasProfile: false },
];
const courses = [
  {
    courseId: 'PRJ301', courseName: 'Java Web', credits: 3, description: 'Syllabus', status: 'ACTIVE',
    createdAt: '2026-09-01T08:30:00', createdByName: 'Admin Một',
  },
  { courseId: 'MAE101', courseName: 'Toán', credits: 3, description: '', status: 'ACTIVE' },
];

function renderWith(page) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter>{page}</MemoryRouter></QueryClientProvider>);
}
const renderPage = () => renderWith(<AdminOverview />);
const renderCourses = () => renderWith(<AdminCourses />);

beforeEach(() => {
  vi.clearAllMocks();
  studentProfileApi.adminList.mockResolvedValue(students);
  studentProfileApi.get.mockResolvedValue({ userId: 'sv1', studentCode: 'SE1001' });
  staffProfileApi.adminList.mockResolvedValue(staff);
  profileApi.get.mockResolvedValue({ userId: 'sv1', fullName: 'Nguyễn An', email: 'an@x.vn' });
  adminAcademicApi.getCourses.mockResolvedValue(courses);
  adminAcademicApi.updateCourse.mockResolvedValue({});
  learningStatisticsApi.courses.mockResolvedValue([
    {
      courseId: 'PRJ301', classCount: 2, totals: { studentCount: 45, askedStudentCount: 30, questionCount: 120 },
      ai: { requestCount: 100, answeredCount: 80, completionRate: 80 },
    },
  ]);
  learningStatisticsApi.overview.mockResolvedValue({
    totals: { studentCount: 45, askedStudentCount: 30, questionCount: 120, sessionCount: 60 },
    ai: { requestCount: 100, answeredCount: 80, completionRate: 80 },
    unlinkedStudentCount: 3,
    unlinkedByReason: { LOCKED_STUDENT: 2, ADMIN: 1 },
  });
  learningStatisticsApi.students.mockResolvedValue([
    { studentId: 'sv1', courseCount: 2, questionCount: 9 },
    { studentId: 'sv2', courseCount: 0, questionCount: 0 },
  ]);
  learningStatisticsApi.seniors.mockResolvedValue([{ seniorId: 's1', answerReviewsDecided: 0, knowledgeApproved: 0 }]);
  learningStatisticsApi.teachers.mockResolvedValue([{ teacherId: 't1', classCount: 3, classes: ['SE1801'] }]);
  learningStatisticsApi.student.mockResolvedValue({ courses: [{ courseId: 'PRJ301', courseName: 'Java Web' }] });
  learningStatisticsApi.course.mockResolvedValue({
    course: { courseId: 'PRJ301', classCount: 2, totals: { studentCount: 45, questionCount: 120 }, ai: { requestCount: 100, answeredCount: 80, completionRate: 80 } },
    info: {
      createdAt: '2026-09-01T08:30:00', createdByName: 'Admin Một', updatedAt: '2026-12-01T10:00:00', updatedByName: 'Admin Hai',
      hasSyllabus: true, guideStatus: 'APPROVED', guideReviewedByName: 'Admin Hai', guideReviewedAt: '2026-12-02T09:00:00',
      materialCount: 3, approvedMaterialCount: 2,
    },
    students: [{ studentId: 'sv1', studentCode: 'SE1001', studentName: 'Nguyễn An', questionCount: 4 }],
  });
  adminUsersApi.getAdminUsers.mockResolvedValue([
    { id: 'a1', fullName: 'System Admin', email: 'admin@x.vn', role: 'ADMIN', isActive: true },
  ]);
  adminUsersApi.updateAdminUser.mockResolvedValue({});
  adminUsersApi.resetAdminUserPassword.mockResolvedValue({ temporaryPassword: 'Abc234xyzQ' });
  adminUsersApi.deleteAdminUser.mockResolvedValue({});
  deletedAccountsApi.list.mockResolvedValue([
    {
      userId: 'old1', code: 'SE1999', role: 'STUDENT', createdAt: '2026-01-02T08:00:00', deletedAt: '2026-12-10T09:30:00',
      deletedBy: 'a1', deletedByName: 'System Admin', reason: 'Thôi học',
    },
    { userId: 'old2', code: null, role: 'TEACHER', deletedAt: '2026-12-11T09:30:00', deletedBy: 'SYSTEM_ADMIN', reason: null },
  ]);
});

afterEach(() => closeActiveConfirm());

describe('AdminOverview', () => {
  it('shows an admin account without profile actions', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: /Quản trị viên/ }));
    fireEvent.click(await screen.findByText('System Admin'));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByText('admin@x.vn')).toBeInTheDocument();
    expect(within(drawer).queryByRole('button', { name: /Sửa hồ sơ|Tạo hồ sơ/ })).not.toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: /Đặt lại mật khẩu/ })).toBeInTheDocument();
  });


  it('does not offer to lock, delete or reset the signed-in admin\'s own account', async () => {
    renderWith(<AdminOverview selfId="a1" />);
    fireEvent.click(await screen.findByRole('tab', { name: /Quản trị viên/ }));
    fireEvent.click(await screen.findByText('System Admin'));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByText('Tài khoản của bạn')).toBeInTheDocument();
    expect(within(drawer).queryByRole('button', { name: /Khóa|Đặt lại mật khẩu|Thao tác khác/ })).not.toBeInTheDocument();
  });

  it('shows the account counts on the tabs, without a course tab', async () => {
    renderPage();
    expect(await screen.findByText('Nguyễn An')).toBeInTheDocument();
    const tabs = screen.getAllByRole('tab');
    expect(tabs.map((tab) => tab.textContent)).toEqual(['Sinh viên2', 'Giảng viên1', 'Senior Mentor1', 'Quản trị viên1', 'Đã xóa']);
  });

  it('lists deleted accounts with who deleted them and why, and filters them', async () => {
    renderPage();
    fireEvent.click(await screen.findByRole('tab', { name: 'Đã xóa' }));
    const row = (await screen.findByText('SE1999')).closest('tr');
    expect(within(row).getByText('System Admin')).toBeInTheDocument();
    expect(within(row).getByText('Thôi học')).toBeInTheDocument();
    const other = screen.getByText('Hệ thống').closest('tr');
    expect(within(other).getByText('Giảng viên')).toBeInTheDocument();
    expect(within(other).getByText('Không ghi lý do')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Tìm tài khoản đã xóa'), { target: { value: 'thoi hoc' } });
    expect(screen.queryByText('Hệ thống')).not.toBeInTheDocument();
    expect(screen.getByText('SE1999')).toBeInTheDocument();
  });

  it('deletes an account with the reason the admin typed', async () => {
    renderPage();
    fireEvent.click(await screen.findByText('Lê Bình'));
    const drawer = await screen.findByRole('dialog');
    fireEvent.click(within(drawer).getByRole('button', { name: 'Thao tác khác' }));
    fireEvent.click(await screen.findByText('Xóa tài khoản'));
    fireEvent.change(await screen.findByLabelText('Lý do xóa'), { target: { value: '  Nghỉ học  ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Xóa tài khoản' }));
    await waitFor(() => expect(adminUsersApi.deleteAdminUser).toHaveBeenCalledWith('sv2', 'Nghỉ học'));
  });

  it('shows when a student account was created and last signed in', async () => {
    renderPage();
    const row = (await screen.findByText('Nguyễn An')).closest('tr');
    expect(within(row).getByText(/01\/09\/2026/)).toBeInTheDocument();
    expect(within(row).getByText(/18\/12\/2026/)).toBeInTheDocument();
  });

  it('lists the courses a student studies and opens a course from there', async () => {
    renderPage();
    fireEvent.click(await screen.findByText('Nguyễn An'));
    fireEvent.click(await screen.findByRole('tab', { name: /Môn học \(1\)/ }));
    expect(screen.queryByText('Tỉ lệ đúng')).not.toBeInTheDocument();
    fireEvent.click(await screen.findByText('PRJ301', { selector: 'strong' }));
    await waitFor(() => expect(within(screen.getAllByRole('dialog').at(-1)).getByText('Thông tin môn học')).toBeInTheDocument());
  });

  it('filters people by search and status', async () => {
    renderPage();
    await screen.findByText('Nguyễn An');
    fireEvent.click(screen.getByText('Đã khóa', { selector: '.ant-segmented-item-label' }));
    expect(screen.queryByText('Nguyễn An')).not.toBeInTheDocument();
    expect(screen.getByText('Lê Bình')).toBeInTheDocument();
  });

  it('counts and lists the students who are not in any class yet', async () => {
    renderPage();
    await screen.findByText('Lê Bình');
    const card = (label) => screen.getByText(label, { selector: '.metric-strip__label' }).closest('article');
    expect(within(card('Chưa vào lớp nào')).getByText('1')).toBeInTheDocument();
    expect(within(card('Đang học')).getByText('1')).toBeInTheDocument();
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo môn' }));
    fireEvent.click(await screen.findByTitle('Chưa vào lớp nào'));
    expect(await screen.findByText(/chưa được ghi danh vào lớp nào/)).toBeInTheDocument();
    expect(screen.queryByText('Nguyễn An')).not.toBeInTheDocument();
    expect(screen.getByText('Lê Bình')).toBeInTheDocument();
  });

  it('lists the students who are in a class', async () => {
    renderPage();
    await screen.findByText('Lê Bình');
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo môn' }));
    fireEvent.click(await screen.findByTitle('Đang học (đã vào lớp)'));
    expect(await screen.findByText(/đã được ghi danh vào ít nhất một lớp/)).toBeInTheDocument();
    expect(screen.getByText('Nguyễn An')).toBeInTheDocument();
    expect(screen.queryByText('Lê Bình')).not.toBeInTheDocument();
  });

  it('shows which teachers teach a class and which seniors did expert work', async () => {
    renderPage();
    await screen.findByText('Nguyễn An');
    fireEvent.click(screen.getByRole('tab', { name: /Giảng viên/ }));
    await screen.findByText('Trần Cường');
    const card = (label) => screen.getByText(label, { selector: '.metric-strip__label' }).closest('article');
    expect(within(card('Đang dạy lớp')).getByText('1')).toBeInTheDocument();
    expect(within(card('Chưa dạy lớp nào')).getByText('0')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('tab', { name: /Senior Mentor/ }));
    await screen.findByText('Võ Dung');
    expect(within(card('Đang hỗ trợ chuyên môn')).getByText('0')).toBeInTheDocument();
    expect(within(card('Chưa có việc chuyên môn')).getByText('1')).toBeInTheDocument();
    expect(screen.queryByText('Đang học', { selector: '.metric-strip__label' })).not.toBeInTheDocument();
  });

  it('adds profile columns on request', async () => {
    renderPage();
    await screen.findByText('Nguyễn An');
    expect(screen.queryByText('Fall 2026')).not.toBeInTheDocument();
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Thêm cột' }));
    fireEvent.click(await screen.findByTitle('Kỳ hiện tại'));
    expect(await screen.findByText('Fall 2026')).toBeInTheDocument();
  });

  it('shows the numbers of the open tab only and clears the filters on a tab change', async () => {
    renderPage();
    await screen.findByText('Nguyễn An');
    const card = (label) => screen.getByText(label, { selector: '.metric-strip__label' }).closest('article');
    expect(within(card('Đang hoạt động')).getByText('1')).toBeInTheDocument();
    expect(within(card('Đã khóa')).getByText('1')).toBeInTheDocument();
    expect(within(card('Chưa có hồ sơ')).getByText('1')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Đã khóa', { selector: '.ant-segmented-item-label' }));
    fireEvent.click(screen.getByRole('tab', { name: /Quản trị viên/ }));
    expect(await screen.findByText('System Admin')).toBeInTheDocument();
    expect(screen.queryByText('Chưa có hồ sơ', { selector: '.metric-strip__label' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Lọc theo hồ sơ')).not.toBeInTheDocument();
  });

  it('shows each student\'s questions and, for a chosen course, only its students with that course\'s count', async () => {
    renderPage();
    const row = (await screen.findByText('Nguyễn An')).closest('tr');
    expect(within(row).getByText('9')).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo môn' }));
    fireEvent.click(await screen.findByText('PRJ301 - Java Web', { selector: '.ant-select-item-option-content' }));

    await waitFor(() => expect(screen.queryByText('Lê Bình')).not.toBeInTheDocument());
    expect(screen.getByRole('columnheader', { name: /Câu hỏi PRJ301/ })).toBeInTheDocument();
    const filtered = (await screen.findByText('Nguyễn An')).closest('tr');
    expect(within(filtered).getByText('4')).toBeInTheDocument();
    expect(learningStatisticsApi.course).toHaveBeenCalledWith('PRJ301', {}, expect.anything());

    fireEvent.click(filtered);
    const drawer = await screen.findByRole('dialog');
    expect(await within(drawer).findByRole('tab', { name: /^Môn học/, selected: true })).toBeInTheDocument();
  });

  it('opens a student on the same page and locks the account after confirmation', async () => {
    renderPage();
    fireEvent.click(await screen.findByText('Nguyễn An'));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByText('an@x.vn')).toBeInTheDocument();
    fireEvent.click(within(drawer).getByRole('button', { name: /Khóa/ }));
    await waitFor(() => expect(document.querySelector('.app-confirm-host')).not.toBeNull());
    fireEvent.click(within(document.querySelector('.app-confirm-host')).getByRole('button', { name: 'Khóa' }));
    await waitFor(() => expect(adminUsersApi.updateAdminUser).toHaveBeenCalledWith('sv1', { isActive: false }));
  });

  it('edits a course in its drawer and opens a student from the course', async () => {
    renderCourses();
    fireEvent.click(await screen.findByText('Java Web'));
    fireEvent.click(await screen.findByRole('tab', { name: 'Chỉnh sửa' }));
    const name = await screen.findByLabelText('Tên môn học', { selector: 'input' });
    fireEvent.change(name, { target: { value: 'Java Web Application' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu thay đổi/ }));
    await waitFor(() => expect(adminAcademicApi.updateCourse).toHaveBeenCalledWith(
      'PRJ301', expect.objectContaining({ courseId: 'PRJ301', courseName: 'Java Web Application', description: 'Syllabus' }),
    ));
    expect(adminAcademicApi.updateCourse.mock.calls[0][1]).not.toHaveProperty('studentCount');
    expect(adminAcademicApi.updateCourse.mock.calls[0][1]).not.toHaveProperty('aiCompletionRate');

    fireEvent.click(screen.getByRole('tab', { name: /Sinh viên \(45\)/ }));
    fireEvent.click(await screen.findByText('SE1001', { selector: 'td' }));
    // Opened from a course: the student drawer starts on their courses.
    expect(await screen.findByRole('tab', { name: /^Môn học/, selected: true })).toBeInTheDocument();
  });
});

describe('AdminCourses', () => {
  it('shows course totals, students, questions and the AI answer rate', async () => {
    renderCourses();
    const row = (await screen.findByText('Java Web')).closest('tr');
    expect(within(row).getByText('45')).toBeInTheDocument();
    expect(within(row).getByText('120')).toBeInTheDocument();
    expect(within(row).getByText('80 / 100 yêu cầu')).toBeInTheDocument();
    expect(within(row).getByText('Admin Một')).toBeInTheDocument();
    expect(screen.getByText('AI trả lời hoàn thành', { selector: '.metric-strip__label' })).toBeInTheDocument();
    expect(screen.queryByText('Tỉ lệ đúng')).not.toBeInTheDocument();
    expect(screen.queryByText(/không được tính là sinh viên/)).not.toBeInTheDocument();
  });

  it('shows who created, changed and approved a course', async () => {
    renderCourses();
    fireEvent.click(await screen.findByText('Java Web'));
    const drawer = await screen.findByRole('dialog');
    await waitFor(() => expect(within(drawer).getAllByText('Admin Hai')).toHaveLength(2));
    expect(within(drawer).getAllByText('Admin Một').length).toBeGreaterThan(0);
    expect(within(drawer).getByText('Đã phê duyệt')).toBeInTheDocument();
    expect(within(drawer).getByText('2 / 3')).toBeInTheDocument();
  });

  it('filters courses without a syllabus', async () => {
    renderCourses();
    await screen.findByText('Java Web');
    fireEvent.click(screen.getByText('Chưa có syllabus', { selector: '.ant-segmented-item-label' }));
    expect(screen.queryByText('Java Web')).not.toBeInTheDocument();
    expect(screen.getByText('Toán')).toBeInTheDocument();
  });

  it('refuses a course code that already exists', async () => {
    renderCourses();
    await screen.findByText('Java Web');
    fireEvent.click(screen.getByRole('button', { name: /Thêm môn học/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Mã môn học'), { target: { value: 'prj301' } });
    fireEvent.change(within(dialog).getByLabelText('Tên môn học'), { target: { value: 'Trùng' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Thêm' }));
    expect(await within(dialog).findByText('Mã môn học đã tồn tại.')).toBeInTheDocument();
    expect(adminAcademicApi.createCourse).not.toHaveBeenCalled();
  });
});
