import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { closeActiveConfirm } from '../../src/components/common/confirmDialog';
import CourseDrawer from '../../src/features/admin/overview/CourseDrawer';
import { adminAcademicApi } from '../../src/services/adminAcademicApi';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';

vi.mock('../../src/services/adminAcademicApi', () => ({
  adminAcademicApi: { updateCourse: vi.fn(), deleteCourse: vi.fn(), removeStudentFromClass: vi.fn() },
}));
vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: { course: vi.fn() },
}));

const course = { courseId: 'PRJ301', courseName: 'Java Web', status: 'ACTIVE', studentCount: 3, classCount: 2 };
const students = [
  { studentId: 'u1', studentCode: 'SE1001', studentName: 'Nguyễn An', classId: 'SE1832', questionCount: 2 },
  { studentId: 'u2', studentCode: 'SE1002', studentName: 'Lê Bình', classId: 'SE1832', questionCount: 0 },
  { studentId: 'u3', studentCode: 'SE1003', studentName: 'Trần Chi', classId: 'SE1833', questionCount: 0 },
  { studentId: 'u4', studentCode: 'SE1004', studentName: 'Võ Dung', classId: null, questionCount: 1 },
];

function renderDrawer(onOpenStudent = vi.fn()) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <CourseDrawer course={course} onClose={vi.fn()} onOpenStudent={onOpenStudent} />
    </QueryClientProvider>,
  );
  fireEvent.click(screen.getByRole('tab', { name: /Sinh viên/ }));
}

describe('CourseDrawer students tab', () => {
  beforeEach(() => {
    learningStatisticsApi.course.mockResolvedValue({
      course: { classCount: 2, totals: { studentCount: 4 } },
      students,
    });
    adminAcademicApi.removeStudentFromClass.mockResolvedValue({ status: 'DELETED' });
  });

  afterEach(() => {
    closeActiveConfirm();
    vi.clearAllMocks();
  });

  it('shows the total, filters by class and searches', async () => {
    renderDrawer();
    expect(await screen.findByText('Tổng 4 sinh viên')).toBeInTheDocument();
    expect(screen.getByText('Không có lớp')).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo lớp' }));
    fireEvent.click(await screen.findByText('SE1832 (2 SV)'));
    expect(await screen.findByText('2 / 4 sinh viên')).toBeInTheDocument();
    expect(screen.queryByText('Trần Chi')).toBeNull();

    fireEvent.change(screen.getByRole('textbox', { name: 'Tìm sinh viên trong môn' }), { target: { value: 'bình' } });
    expect(await screen.findByText('1 / 4 sinh viên')).toBeInTheDocument();
    expect(screen.queryByText('Nguyễn An')).toBeNull();
  });

  it('removes a student from a class after confirmation without opening the student', async () => {
    const onOpenStudent = vi.fn();
    renderDrawer(onOpenStudent);
    fireEvent.click(await screen.findByRole('button', { name: 'Xóa Lê Bình khỏi lớp SE1832' }));
    expect(onOpenStudent).not.toHaveBeenCalled();

    await waitFor(() => expect(document.querySelector('.app-confirm-host')).not.toBeNull());
    fireEvent.click(within(document.querySelector('.app-confirm-host')).getByRole('button', { name: 'Xóa khỏi lớp' }));

    await waitFor(() => expect(adminAcademicApi.removeStudentFromClass).toHaveBeenCalledWith('PRJ301', 'SE1832', 'u2'));
    await waitFor(() => expect(learningStatisticsApi.course).toHaveBeenCalledTimes(2));
  });

  it('offers no remove action for a student without a class', async () => {
    renderDrawer();
    await screen.findByText('Võ Dung');
    expect(screen.queryByRole('button', { name: /Xóa Võ Dung/ })).toBeNull();
  });
});
