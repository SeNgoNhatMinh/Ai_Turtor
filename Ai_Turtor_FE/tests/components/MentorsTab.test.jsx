import { fireEvent, render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import MentorsTab from '../../src/features/admin/users/components/MentorsTab';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';

vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: { teachers: vi.fn(), course: vi.fn() },
}));

const list = [
  { id: 'm1', mentorName: 'Cô Lan', email: 'Lan@x.vn', specializations: ['Java'], isActive: true },
  { id: 'm2', mentorName: 'Thầy Nam', email: 'nam@x.vn', isActive: false },
];

const renderTab = () => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MentorsTab
      mentors={{
        list, loading: false, reload: vi.fn(), toggle: vi.fn(), remove: vi.fn(), changeRole: vi.fn(),
        importFile: vi.fn(), getRole: () => 'TEACHER', updatingRoleId: '',
      }}
    />
  </QueryClientProvider>,
);

describe('MentorsTab', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    learningStatisticsApi.teachers.mockResolvedValue([
      {
        teacherId: 't1', email: 'lan@x.vn', classCount: 1, classes: ['PRJ301/SE1801'],
        totals: { studentCount: 3, askedStudentCount: 1 }, escalationOpen: 2, escalationAssigned: 5,
      },
      { teacherId: 't2', email: 'nam@x.vn', classCount: 0, classes: [], totals: { studentCount: 0, askedStudentCount: 0 } },
    ]);
    learningStatisticsApi.course.mockResolvedValue({
      students: [
        { studentId: 's1', studentCode: 'SE100001', studentName: 'An', questionCount: 4 },
        { studentId: 's2', studentCode: 'SE100002', studentName: 'Bình', questionCount: 0 },
        { studentId: 's3', studentCode: 'SE100003', studentName: 'Chi', questionCount: 0 },
      ],
    });
  });

  it('shows how many students in the classes of each teacher never asked the AI', async () => {
    renderTab();
    const row = (await screen.findByText('Cô Lan')).closest('tr');
    expect(await within(row).findByText('2', { selector: '.mentors-idle' })).toBeInTheDocument();
    expect(within(row).getByText('3')).toBeInTheDocument();
    expect(screen.getByText('1 / 2')).toBeInTheDocument();
  });

  it('filters teachers whose classes still have students without questions or stopped taking requests', async () => {
    renderTab();
    await screen.findByText('Cô Lan');
    fireEvent.click(await screen.findByText('Lớp còn sinh viên chưa dùng gia sư AI'));
    expect(screen.queryByText('Thầy Nam')).not.toBeInTheDocument();
    fireEvent.click(screen.getByText('Đã tắt nhận yêu cầu'));
    expect(screen.queryByText('Cô Lan')).not.toBeInTheDocument();
    expect(screen.getByText('Thầy Nam')).toBeInTheDocument();
  });

  it('lists the idle students of a class in the drawer', async () => {
    renderTab();
    fireEvent.click(await screen.findByText('Cô Lan'));
    const drawer = await screen.findByRole('dialog');
    expect(await within(drawer).findByText('2 / 3 sinh viên chưa dùng gia sư AI')).toBeInTheDocument();
    fireEvent.click(within(drawer).getByText('PRJ301 · SE1801'));
    expect(await within(drawer).findByText('Bình')).toBeInTheDocument();
    expect(within(drawer).queryByText('An')).not.toBeInTheDocument();
    expect(learningStatisticsApi.course).toHaveBeenCalledWith('PRJ301', { classId: 'SE1801' }, expect.anything());
  });
});
