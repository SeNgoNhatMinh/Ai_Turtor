import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AdminDashboard from '../../src/features/admin/dashboard/AdminDashboard';
import { adminAiLogsApi } from '../../src/services/adminAiLogsApi';

vi.mock('../../src/services/adminAiLogsApi', () => ({
  adminAiLogsApi: { getTraceRequests: vi.fn() },
}));

const renderDashboard = (props) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <AdminDashboard adminStats={{ users: 12, mentors: 3, courses: 4, escalations: 2 }} {...props} />
  </QueryClientProvider>,
);

describe('AdminDashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    adminAiLogsApi.getTraceRequests.mockResolvedValue({ items: [], statusCounts: { SUCCESS: 9, FAILED: 1 } });
  });

  it('navigates from KPI cards and hubs, without system status or trace logs', async () => {
    const onNavigate = vi.fn();
    renderDashboard({ onNavigate });

    expect(screen.queryByText('Trạng thái hệ thống')).not.toBeInTheDocument();
    expect(screen.queryByText(/Nhật ký & trace/)).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Tài khoản: mở danh sách/i }));
    expect(onNavigate).toHaveBeenCalledWith('/admin/accounts');

    expect(await screen.findByText('90%')).toBeInTheDocument();
  });

  it('opens the trace list filtered by each problem status', async () => {
    adminAiLogsApi.getTraceRequests.mockResolvedValue({
      items: [],
      statusCounts: { SUCCESS: 20, FAILED: 3, TIMED_OUT: 2, INCOMPLETE: 0 },
    });
    const onNavigate = vi.fn();
    renderDashboard({ onNavigate });

    fireEvent.click(await screen.findByRole('button', { name: 'Xem 3 yêu cầu lỗi' }));
    expect(onNavigate).toHaveBeenCalledWith('/admin/ai-traces?status=FAILED');

    fireEvent.click(screen.getByRole('button', { name: 'Xem 2 yêu cầu timeout' }));
    expect(onNavigate).toHaveBeenCalledWith('/admin/ai-traces?status=TIMED_OUT');

    expect(screen.queryByRole('button', { name: /không hoàn tất/ })).not.toBeInTheDocument();
  });

  it('says so when no request needs a look', async () => {
    adminAiLogsApi.getTraceRequests.mockResolvedValue({ items: [], statusCounts: { SUCCESS: 5 } });
    renderDashboard();
    expect(await screen.findByText('Không có yêu cầu lỗi')).toBeInTheDocument();
  });
});
