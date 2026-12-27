import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import TodayTasks from '../../src/features/admin/dashboard/TodayTasks';
import { learningStatisticsApi } from '../../src/services/learningStatisticsApi';

vi.mock('../../src/services/learningStatisticsApi', () => ({
  learningStatisticsApi: { replyTimes: vi.fn(), unusedClasses: vi.fn(), attention: vi.fn() },
}));

const student = (id, type) => ({ studentId: id, reasons: [{ type }] });
const renderTasks = (onNavigate = vi.fn()) => {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <TodayTasks onNavigate={onNavigate} />
    </QueryClientProvider>,
  );
  return onNavigate;
};

describe('TodayTasks', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    learningStatisticsApi.replyTimes.mockResolvedValue({
      summary: { overdue: 11, notPicked: 142, oldestNotPickedMinutes: 10 * 1440 }, waiting: [{ waitedMinutes: 2 * 1440 }],
    });
    learningStatisticsApi.unusedClasses.mockResolvedValue(
      ['SE01', 'SE02', 'SE03', 'SE04'].map((classId) => ({ courseId: 'PRF192', classId, studentCount: 30 })),
    );
    learningStatisticsApi.attention.mockResolvedValue({
      counts: { NEVER_USED: 2 }, students: [student('a', 'LOW_QUIZ'), student('b', 'NEVER_USED'), student('c', 'NEVER_USED')],
    });
  });

  it('lists the open jobs, most urgent first, each with a link to its list', async () => {
    const onNavigate = renderTasks();
    await screen.findByText('PRF192/SE01, PRF192/SE02, PRF192/SE03 và 1 lớp khác');
    const rows = await screen.findAllByRole('listitem');
    expect(rows.map((row) => row.querySelector('strong').textContent)).toEqual(['11', '142', '1', '4', '2']);
    expect(rows[0]).toHaveTextContent('Câu chờ lâu nhất: 2 ngày');
    expect(rows[1]).toHaveTextContent('Câu cũ nhất: 10 ngày trước');

    ['Xem câu đang chờ', 'Xem yêu cầu', 'Xem sinh viên', 'Xem lớp', 'Xem danh sách']
      .forEach((name) => fireEvent.click(screen.getByRole('button', { name })));
    expect(onNavigate.mock.calls.flat()).toEqual([
      '/admin/learning-statistics?tab=teachers',
      '/admin/users/escalations?stage=waiting',
      '/admin/learning-statistics?tab=attention',
      '/admin/learning-statistics?tab=courses',
      '/admin/learning-statistics?tab=attention&reason=NEVER_USED',
    ]);
  });

  it('says so when nothing is open', async () => {
    learningStatisticsApi.replyTimes.mockResolvedValue({ summary: { overdue: 0, notPicked: 0 }, waiting: [] });
    learningStatisticsApi.unusedClasses.mockResolvedValue([]);
    learningStatisticsApi.attention.mockResolvedValue({ counts: {}, students: [] });
    renderTasks();
    expect(await screen.findByText('Không có việc nào cần xử lý.')).toBeInTheDocument();
  });

  it('keeps the other jobs and offers a retry when one request fails', async () => {
    learningStatisticsApi.replyTimes.mockRejectedValue(new Error('down'));
    renderTasks();
    expect(await screen.findByText(/danh sách có thể còn thiếu/)).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(screen.queryByText('Không có việc nào cần xử lý.')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
    expect(learningStatisticsApi.replyTimes).toHaveBeenCalledTimes(2);
  });
});
