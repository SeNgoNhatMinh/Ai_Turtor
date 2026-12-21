import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import AnnouncementsPage from '../../src/features/admin/management/AnnouncementsPage';
import AuditLogPage from '../../src/features/admin/management/AuditLogPage';
import SemestersPage from '../../src/features/admin/management/SemestersPage';
import StudentAccountImportPage from '../../src/features/admin/management/StudentAccountImportPage';
import TeachingLoadPage from '../../src/features/admin/management/TeachingLoadPage';
import AnnouncementBar from '../../src/features/announcements/AnnouncementBar';
import TeacherClassesTab from '../../src/features/admin/overview/TeacherClassesTab';
import {
  announcementsApi, assignClassTeacher, auditLogsApi, classStudents, semestersApi, studentAccountImportApi, teachingLoadApi,
} from '../../src/services/adminManagementApi';

vi.mock('../../src/services/adminManagementApi', () => ({
  semestersApi: {
    list: vi.fn(), create: vi.fn(), update: vi.fn(), remove: vi.fn(), classes: vi.fn(), assignClasses: vi.fn(),
  },
  announcementsApi: {
    list: vi.fn(), create: vi.fn(), update: vi.fn(), remove: vi.fn(), mine: vi.fn(),
  },
  auditLogsApi: { search: vi.fn(), actors: vi.fn() },
  deletedAccountsApi: { list: vi.fn() },
  teachingLoadApi: { get: vi.fn() },
  studentAccountImportApi: { template: vi.fn(), preview: vi.fn(), create: vi.fn() },
  saveBlob: vi.fn(),
  assignClassTeacher: vi.fn(),
  classStudents: vi.fn(),
}));
vi.mock('../../src/services/adminAcademicApi', () => ({
  adminAcademicApi: { getCourses: vi.fn().mockResolvedValue([]), getClassSections: vi.fn().mockResolvedValue([]) },
}));

const semesters = [
  {
    id: '1', code: 'FA26', name: 'Fall 2026', startDate: '2026-09-01', endDate: '2026-12-20', status: 'ONGOING', classCount: 1,
  },
  {
    id: '2', code: 'SP27', name: 'Spring 2027', startDate: '2027-01-05', endDate: '2027-04-30', status: 'UPCOMING', classCount: 0,
  },
];
const teachingLoad = {
  teachers: [
    {
      teacherId: 't1', name: 'Trần Cường', email: 'cuong@x.vn', code: 'GV1', role: 'TEACHER', classCount: 1, studentCount: 30,
      classes: [{
        courseId: 'PRJ301', classId: 'SE1801', semesterId: 'FA26', studentCount: 30, teacherId: 't1',
      }],
    },
    {
      teacherId: 't2', name: 'Phạm Hòa', email: 'hoa@x.vn', code: 'GV2', role: 'TEACHER', classCount: 0, studentCount: 0, classes: [],
    },
  ],
  classesWithoutTeacher: [
    {
      courseId: 'MAE101', classId: 'SE1802', semesterId: null, studentCount: 12, problem: 'TEACHER_LOCKED', teacherName: 'Cũ',
    },
  ],
  summary: {
    teacherCount: 2, teachersWithoutClass: 1, classCount: 2, classesWithoutTeacher: 1, studentSeats: 42, classesPerTeacher: 1,
  },
};

function renderWith(page) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}><MemoryRouter>{page}</MemoryRouter></QueryClientProvider>);
}
const confirmHost = () => document.querySelector('.app-confirm-host');

beforeEach(() => {
  vi.clearAllMocks();
  window.localStorage.clear();
  semestersApi.list.mockResolvedValue(semesters);
  semestersApi.update.mockResolvedValue({});
  semestersApi.remove.mockResolvedValue({});
  semestersApi.assignClasses.mockResolvedValue([]);
  teachingLoadApi.get.mockResolvedValue(teachingLoad);
  assignClassTeacher.mockResolvedValue({});
});

afterEach(() => closeActiveConfirm());

describe('SemestersPage', () => {
  it('lists the terms with their status and blocks deleting a term that has classes', async () => {
    renderWith(<SemestersPage />);
    const row = (await screen.findByText('Fall 2026')).closest('tr');
    expect(within(row).getByText('Fall 2026')).toBeInTheDocument();
    expect(within(row).getByText('01/09/2026 - 20/12/2026')).toBeInTheDocument();
    expect(within(row).getByText('Đang diễn ra')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Xóa học kỳ FA26' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Xóa học kỳ SP27' })).toBeEnabled();
  });

  it('deletes an empty term after confirmation', async () => {
    renderWith(<SemestersPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Xóa học kỳ SP27' }));
    await waitFor(() => expect(confirmHost()).not.toBeNull());
    fireEvent.click(within(confirmHost()).getByRole('button', { name: 'Xóa học kỳ' }));
    await waitFor(() => expect(semestersApi.remove).toHaveBeenCalledWith('SP27'));
  });

  it('edits a term without changing its code', async () => {
    renderWith(<SemestersPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Sửa học kỳ SP27' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Mã học kỳ')).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText('Tên học kỳ'), { target: { value: '  Spring 2027 (mới)  ' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }));
    await waitFor(() => expect(semestersApi.update).toHaveBeenCalledWith('SP27', {
      code: 'SP27', name: 'Spring 2027 (mới)', startDate: '2027-01-05', endDate: '2027-04-30',
    }));
  });

  it('lets an old lower-case term without dates get its dates', async () => {
    semestersApi.list.mockResolvedValue([{
      id: '9', code: 'Fall26', name: 'Fall26', startDate: null, endDate: null, status: 'NO_DATES', classCount: 0,
    }]);
    renderWith(<SemestersPage />);
    const row = (await screen.findByText('Fall26', { selector: 'strong' })).closest('tr');
    expect(within(row).getByText('Chưa có ngày')).toBeInTheDocument();
    expect(within(row).getByText('Chưa có ngày, bấm Sửa để thêm')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Sửa học kỳ Fall26' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Lưu' }));
    expect(await within(dialog).findByText('Chọn ngày bắt đầu và ngày kết thúc.')).toBeInTheDocument();
    expect(within(dialog).queryByText('Từ 2 đến 30 ký tự: chữ in hoa, số, dấu - hoặc _.')).not.toBeInTheDocument();
    expect(semestersApi.update).not.toHaveBeenCalled();
  });

  it('asks for a code, a name and dates before adding a term', async () => {
    renderWith(<SemestersPage />);
    fireEvent.click(await screen.findByRole('button', { name: /Thêm học kỳ/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Mã học kỳ'), { target: { value: 'f' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Thêm học kỳ' }));
    expect(await within(dialog).findByText('Từ 2 đến 30 ký tự: chữ in hoa, số, dấu - hoặc _.')).toBeInTheDocument();
    expect(within(dialog).getByText('Nhập tên học kỳ.')).toBeInTheDocument();
    expect(within(dialog).getByText('Chọn ngày bắt đầu và ngày kết thúc.')).toBeInTheDocument();
    expect(semestersApi.create).not.toHaveBeenCalled();
  });

  it('opens the classes of a term and takes a class out of it', async () => {
    renderWith(<SemestersPage />);
    fireEvent.click(await screen.findByText('Fall 2026'));
    const drawer = await screen.findByRole('dialog');
    expect(await within(drawer).findByText('Trần Cường')).toBeInTheDocument();
    fireEvent.click(within(drawer).getByRole('button', { name: 'Bỏ lớp SE1801 môn PRJ301 khỏi học kỳ' }));
    await waitFor(() => expect(semestersApi.assignClasses).toHaveBeenCalledWith('FA26', [], [{ courseId: 'PRJ301', classId: 'SE1801' }]));
  });
});

describe('TeachingLoadPage', () => {
  it('shows the load per teacher and gives a class without a usable teacher a new one', async () => {
    renderWith(<TeachingLoadPage />);
    const card = (await screen.findByText('Lớp cần giảng viên (1)')).closest('.ant-card');
    expect(within(card).getByText('Giảng viên đã bị khóa')).toBeInTheDocument();
    expect(screen.getByText('Chưa có lớp')).toBeInTheDocument();
    fireEvent.mouseDown(within(card).getByRole('combobox', { name: 'Chọn giảng viên cho lớp SE1802 môn MAE101' }));
    fireEvent.click(await screen.findByText('Phạm Hòa (0 lớp)'));
    fireEvent.click(within(card).getByRole('button', { name: 'Gán' }));
    await waitFor(() => expect(assignClassTeacher).toHaveBeenCalledWith('MAE101', 'SE1802', expect.objectContaining({ teacherId: 't2' })));
  });

  it('filters by term and lists only idle teachers on request', async () => {
    renderWith(<TeachingLoadPage />);
    await screen.findByText('Trần Cường');
    fireEvent.click(screen.getByRole('switch', { name: 'Chỉ giảng viên chưa có lớp' }));
    expect(screen.queryByText('Trần Cường')).not.toBeInTheDocument();
    expect(screen.getByText('Phạm Hòa')).toBeInTheDocument();
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo học kỳ' }));
    fireEvent.click(await screen.findByText('FA26 - Fall 2026'));
    await waitFor(() => expect(teachingLoadApi.get).toHaveBeenLastCalledWith(
      { semester: 'FA26', includeClosed: false }, expect.anything(),
    ));
  });
});

describe('TeacherClassesTab', () => {
  const cuong = { userId: 't1', fullName: 'Trần Cường', email: 'cuong@x.vn', active: true };
  const hoa = { userId: 't2', fullName: 'Phạm Hòa', email: 'hoa@x.vn', active: true };

  it('lists the classes of a teacher and moves one to another teacher', async () => {
    renderWith(<TeacherClassesTab person={cuong} />);
    expect(await screen.findByText('SE1801')).toBeInTheDocument();
    expect(screen.getByText('1 lớp, 30 sinh viên')).toBeInTheDocument();
    expect(screen.queryByText('Mã giảng viên cũ')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Chuyển lớp PRJ301 · SE1801 cho giảng viên khác' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).queryByText(/Trần Cường \(/)).not.toBeInTheDocument();
    fireEvent.mouseDown(within(dialog).getByRole('combobox', { name: 'Chọn giảng viên nhận lớp' }));
    fireEvent.click(await screen.findByText('Phạm Hòa (0 lớp)'));
    expect(within(dialog).getByText('30 sinh viên của lớp sẽ chuyển sang Phạm Hòa phụ trách.')).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: /Chuyển lớp/ }));
    await waitFor(() => expect(assignClassTeacher).toHaveBeenCalledWith('PRJ301', 'SE1801', expect.objectContaining({ teacherId: 't2' })));
  });

  it('gives a teacher a class that has another teacher only after warning about it', async () => {
    renderWith(<TeacherClassesTab person={hoa} />);
    expect(await screen.findByText('Chưa phụ trách lớp học phần nào.')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Giao thêm lớp/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getByRole('combobox', { name: 'Chọn lớp học phần' }));
    expect(await screen.findByText('MAE101 · SE1802, Giảng viên đã bị khóa')).toBeInTheDocument();
    fireEvent.click(screen.getByText('PRJ301 · SE1801, FA26, đang do Trần Cường dạy'));
    expect(within(dialog).getByText(/đang do Trần Cường dạy\. Sau khi giao/)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: /Giao lớp/ }));
    await waitFor(() => expect(assignClassTeacher).toHaveBeenCalledWith(
      'PRJ301', 'SE1801', { teacherId: 't2', name: 'Phạm Hòa', email: 'hoa@x.vn' },
    ));
  });

  it('opens the classes of the course and the students of the clicked class', async () => {
    teachingLoadApi.get.mockResolvedValue({
      ...teachingLoad,
      teachers: [teachingLoad.teachers[0], {
        ...teachingLoad.teachers[1],
        classes: [{
          courseId: 'PRJ301', classId: 'SE1803', semesterId: 'FA26', studentCount: 2, teacherId: 't2',
        }],
      }],
    });
    classStudents.mockImplementation((courseId, classId) => Promise.resolve(classId === 'SE1801'
      ? [
        { id: 'e1', studentId: 's1', studentCode: 'SE100001', studentName: 'Lê An', studentEmail: 'an@x.vn', status: 'ACTIVE' },
        { id: 'e2', studentId: 's2', studentCode: 'SE100002', studentName: 'Võ Bình', studentEmail: 'binh@x.vn', status: 'ACTIVE' },
      ]
      : [{ id: 'e3', studentId: 's3', studentCode: 'SE100003', studentName: 'Đỗ Chi', status: 'ACTIVE' }]));
    renderWith(<TeacherClassesTab person={cuong} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Xem sinh viên lớp SE1801 môn PRJ301' }));
    const drawer = (await screen.findByText('Lớp của môn PRJ301 (2 lớp, 32 sinh viên)')).closest('.ant-drawer');
    expect(within(drawer).getByText('Phạm Hòa')).toBeInTheDocument();
    expect(await within(drawer).findByText('Lê An')).toBeInTheDocument();
    expect(within(drawer).getByText('Sinh viên lớp SE1801 (2)')).toBeInTheDocument();
    fireEvent.change(within(drawer).getByRole('searchbox', { name: 'Tìm sinh viên lớp SE1801' }), { target: { value: 'binh' } });
    expect(within(drawer).queryByText('Lê An')).not.toBeInTheDocument();
    expect(within(drawer).getByText('Sinh viên lớp SE1801 (1 / 2)')).toBeInTheDocument();
    fireEvent.click(within(drawer).getByRole('row', { name: /Xem sinh viên lớp SE1803/ }));
    expect(await within(drawer).findByText('Đỗ Chi')).toBeInTheDocument();
    expect(classStudents).toHaveBeenLastCalledWith('PRJ301', 'SE1803', expect.anything());
  });

  it('flags a class matched only by email and writes the real teacher id on request', async () => {
    teachingLoadApi.get.mockResolvedValue({
      ...teachingLoad,
      teachers: [{ ...teachingLoad.teachers[0], classes: [{ ...teachingLoad.teachers[0].classes[0], teacherId: 'TEACHER_A' }] }],
    });
    renderWith(<TeacherClassesTab person={cuong} />);
    expect(await screen.findByText('Mã giảng viên cũ')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Sửa mã giảng viên của lớp PRJ301 · SE1801' }));
    await waitFor(() => expect(assignClassTeacher).toHaveBeenCalledWith(
      'PRJ301', 'SE1801', { teacherId: 't1', name: 'Trần Cường', email: 'cuong@x.vn' },
    ));
  });

  it('shows the classes of a locked teacher so they can be moved, and gives a locked teacher no new class', async () => {
    teachingLoadApi.get.mockResolvedValue({
      ...teachingLoad,
      classesWithoutTeacher: [{ ...teachingLoad.classesWithoutTeacher[0], teacherId: 't9' }],
    });
    renderWith(<TeacherClassesTab person={{ userId: 't9', fullName: 'Cũ', active: false }} />);
    expect(await screen.findByText('SE1802')).toBeInTheDocument();
    expect(screen.getByText('Giảng viên đã bị khóa')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Giao thêm lớp/ })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Chuyển lớp MAE101 · SE1802 cho giảng viên khác' })).toBeEnabled();
  });
});

describe('StudentAccountImportPage', () => {
  const preview = {
    totalRows: 2,
    validCount: 1,
    errorCount: 1,
    rows: [
      { rowNumber: 2, fullName: 'Nguyễn An', email: 'an@x.vn', studentCode: '', status: 'VALID', errors: [] },
      { rowNumber: 3, fullName: 'Lê Bình', email: 'an@x.vn', studentCode: 'SE1', status: 'ERROR', errors: ['Email trùng với dòng 2.'] },
    ],
  };
  const pick = (name) => {
    const input = document.querySelector('input[type="file"]');
    fireEvent.change(input, { target: { files: [new File(['x'], name, { type: 'application/octet-stream' })] } });
  };

  it('refuses a file that is not .xlsx', async () => {
    renderWith(<StudentAccountImportPage />);
    pick('ds.csv');
    expect(await screen.findByText('Chỉ nhận tệp .xlsx.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Kiểm tra tệp/ })).toBeDisabled();
  });

  it('checks the file, shows the row errors and creates only the valid rows after confirmation', async () => {
    studentAccountImportApi.preview.mockResolvedValue(preview);
    studentAccountImportApi.create.mockResolvedValue({
      createdCount: 1,
      skippedCount: 1,
      created: [{ userId: 'u1', rowNumber: 2, studentCode: 'SE200001', fullName: 'Nguyễn An', email: 'an@x.vn', temporaryPassword: 'Kx7pQm2wZr' }],
      skipped: [preview.rows[1]],
    });
    renderWith(<StudentAccountImportPage />);
    pick('ds.xlsx');
    fireEvent.click(await screen.findByRole('button', { name: /Kiểm tra tệp/ }));
    expect(await screen.findByText('Email trùng với dòng 2.')).toBeInTheDocument();
    expect(studentAccountImportApi.preview.mock.calls[0][0].name).toBe('ds.xlsx');

    fireEvent.click(screen.getByRole('switch', { name: 'Chỉ xem dòng lỗi' }));
    expect(screen.queryByText('Nguyễn An')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Tạo 1 tài khoản/ }));
    await waitFor(() => expect(confirmHost()).not.toBeNull());
    fireEvent.click(within(confirmHost()).getByRole('button', { name: 'Tạo tài khoản' }));
    expect(await screen.findByText('Đã tạo 1 tài khoản, bỏ qua 1 dòng lỗi.')).toBeInTheDocument();
    expect(screen.queryByText('Kx7pQm2wZr')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('switch', { name: 'Hiện mật khẩu tạm' }));
    expect(screen.getByText('Kx7pQm2wZr')).toBeInTheDocument();
  });
});

describe('AnnouncementsPage', () => {
  it('lists announcements with who receives them and creates one for everyone', async () => {
    announcementsApi.list.mockResolvedValue([
      {
        id: 'n1', title: 'Bảo trì', content: 'Tối thứ Bảy', audience: 'ROLE', roles: ['STUDENT', 'TEACHER'], status: 'ACTIVE',
        recipientCount: 12, publishAt: '2026-12-20T08:00:00', expireAt: null,
      },
    ]);
    announcementsApi.create.mockResolvedValue({});
    renderWith(<AnnouncementsPage />);
    const row = (await screen.findByText('Bảo trì')).closest('tr');
    expect(within(row).getByText('Sinh viên, Giảng viên · 12 tài khoản')).toBeInTheDocument();
    expect(within(row).getByText('Không hết hạn')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Tạo thông báo/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Tiêu đề'), { target: { value: ' Nghỉ Tết ' } });
    fireEvent.change(within(dialog).getByLabelText('Nội dung'), { target: { value: 'Nghỉ từ 10/02.' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Đăng thông báo' }));
    await waitFor(() => expect(announcementsApi.create).toHaveBeenCalledWith({
      title: 'Nghỉ Tết', content: 'Nghỉ từ 10/02.', audience: 'ALL', roles: null, courseId: null, classId: null, publishAt: null, expireAt: null,
    }));
  });
});

describe('AnnouncementBar', () => {
  const items = [
    { id: 'a2', title: 'Mới nhất', content: 'Nội dung mới', publishAt: '2026-12-20T08:00:00' },
    { id: 'a1', title: 'Cũ hơn', content: 'Nội dung cũ', publishAt: '2026-12-18T08:00:00' },
  ];

  it('shows the newest announcement and remembers the ones the user closed', async () => {
    announcementsApi.mine.mockResolvedValue(items);
    const { unmount } = renderWith(<AnnouncementBar userId="u1" />);
    expect(await screen.findByText('Mới nhất')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Ẩn thông báo này' }));
    expect(await screen.findByText('Cũ hơn')).toBeInTheDocument();
    expect(JSON.parse(window.localStorage.getItem('ai-tutor:announcements:dismissed:u1'))).toEqual(['a2']);
    unmount();

    renderWith(<AnnouncementBar userId="u1" />);
    expect(await screen.findByText('Cũ hơn')).toBeInTheDocument();
    expect(screen.queryByText('Mới nhất')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Xem tất cả (2)' }));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByText('Mới nhất')).toBeInTheDocument();
    expect(within(drawer).getByText('Nội dung cũ')).toBeInTheDocument();
  });

  it('shows nothing when there is no announcement', async () => {
    announcementsApi.mine.mockResolvedValue([]);
    const { container } = renderWith(<AnnouncementBar userId="u1" />);
    await waitFor(() => expect(announcementsApi.mine).toHaveBeenCalled());
    expect(container.querySelector('.announcement-bar')).toBeNull();
  });
});

describe('AuditLogPage', () => {
  it('lists the admin actions and searches them on the server', async () => {
    auditLogsApi.actors.mockResolvedValue([{ actorId: 'a1', actorName: 'System Admin', count: 3 }]);
    auditLogsApi.search.mockResolvedValue({
      total: 1,
      page: 0,
      size: 50,
      items: [{
        id: 'l1', at: '2026-12-21T09:15:00', actorId: 'a1', actorName: 'System Admin', actorEmail: 'admin@x.vn',
        action: 'DELETE', targetType: 'ACCOUNT', label: 'Xóa tài khoản', targetId: 'sv2', targetName: 'Lê Bình',
        method: 'DELETE', path: '/api/admin/users/sv2', statusCode: 200, success: true,
      }],
    });
    renderWith(<AuditLogPage />);
    const row = (await screen.findByText('Xóa tài khoản')).closest('tr');
    expect(within(row).getByText('System Admin')).toBeInTheDocument();
    expect(within(row).getByText('Lê Bình · sv2')).toBeInTheDocument();
    expect(within(row).getByText('Thành công')).toBeInTheDocument();
    expect(auditLogsApi.search).toHaveBeenCalledWith(expect.objectContaining({ page: 0, size: 50, q: '' }), expect.anything());

    const search = screen.getByLabelText('Tìm trong nhật ký');
    fireEvent.change(search, { target: { value: ' Lê Bình ' } });
    fireEvent.keyDown(search, { key: 'Enter', code: 'Enter', keyCode: 13 });
    await waitFor(() => expect(auditLogsApi.search).toHaveBeenLastCalledWith(
      expect.objectContaining({ q: 'Lê Bình', page: 0 }), expect.anything(),
    ));
  });
});
