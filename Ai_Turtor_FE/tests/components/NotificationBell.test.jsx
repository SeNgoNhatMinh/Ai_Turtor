import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useSearchParams } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { RealtimeEventsContext } from '../../src/features/realtime/realtimeContext';
import NotificationBell from '../../src/features/notifications/NotificationBell';
import { notificationsApi } from '../../src/services/notificationsApi';
import { announcementsApi } from '../../src/services/adminManagementApi';

vi.mock('../../src/services/notificationsApi', () => ({
  notificationsApi: {
    list: vi.fn(),
    markRead: vi.fn(),
    markAllRead: vi.fn(),
  },
}));

vi.mock('../../src/services/adminManagementApi', () => ({
  announcementsApi: { mine: vi.fn() },
}));

function OpenedTicket() {
  const [params] = useSearchParams();
  return <div>Đã mở {params.get('ticket')}</div>;
}

function renderBell() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <RealtimeEventsContext.Provider value={{
        connectionState: 'CONNECTED',
        connectionVersion: 1,
        subscribe: () => () => {},
      }}
      >
        <MemoryRouter initialEntries={['/student/dashboard']}>
          <Routes>
            <Route path="/student/dashboard" element={<NotificationBell userId="student-1" accountRole="STUDENT" />} />
            <Route path="/student/mentor-review" element={<OpenedTicket />} />
          </Routes>
        </MemoryRouter>
      </RealtimeEventsContext.Provider>
    </QueryClientProvider>,
  );
}

describe('NotificationBell', () => {
  beforeEach(() => {
    notificationsApi.list.mockResolvedValue({
      notifications: [{
        id: 'notice-1',
        title: 'Cô Lan đã phản hồi yêu cầu hỗ trợ',
        body: 'JDK khác JRE ở điểm nào?',
        questionEscalationId: 'escalation-1',
        createdAt: '2026-11-01T00:40:00',
        readAt: null,
        unread: true,
      }],
      unreadCount: 1,
    });
    notificationsApi.markRead.mockResolvedValue({});
    announcementsApi.mine.mockResolvedValue([]);
  });

  it('shows the unread count, the short reply, and opens that support request', async () => {
    renderBell();

    expect(await screen.findByRole('button', { name: 'Thông báo, 1 chưa đọc' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Thông báo, 1 chưa đọc' }));
    expect(screen.getByText('JDK khác JRE ở điểm nào?')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Cô Lan đã phản hồi yêu cầu hỗ trợ/ }));

    await waitFor(() => {
      expect(notificationsApi.markRead).toHaveBeenCalledWith('notice-1');
      expect(screen.getByText('Đã mở escalation-1')).toBeInTheDocument();
    });
    expect(screen.queryByText('Thông báo chung')).not.toBeInTheDocument();
  });

  it('lists the admin announcements above the personal ones and opens the full text', async () => {
    notificationsApi.list.mockResolvedValue({ notifications: [], unreadCount: 0 });
    announcementsApi.mine.mockResolvedValue([{
      id: 'a1', title: 'Bảo trì hệ thống', content: 'Hệ thống tạm dừng từ 22h đến 23h thứ Bảy.', publishAt: '2026-12-22T06:00:00',
    }]);
    renderBell();

    fireEvent.click(await screen.findByRole('button', { name: 'Thông báo' }));
    expect(await screen.findByText('Thông báo chung')).toBeInTheDocument();
    expect(screen.getByText('Thông báo của bạn')).toBeInTheDocument();
    // The announcements are above, so the empty personal list says so.
    expect(screen.getByText('Chưa có thông báo riêng')).toBeInTheDocument();
    expect(screen.queryByText('Chưa có thông báo')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Bảo trì hệ thống/ }));
    const drawer = (await screen.findAllByText('Bảo trì hệ thống')).at(-1).closest('.ant-drawer');
    expect(drawer).not.toBeNull();
    expect(screen.queryByText('Thông báo chung')).not.toBeInTheDocument();
  });

  it('still says there is nothing when there are no announcements and no notifications', async () => {
    notificationsApi.list.mockResolvedValue({ notifications: [], unreadCount: 0 });
    renderBell();

    fireEvent.click(await screen.findByRole('button', { name: 'Thông báo' }));
    expect(await screen.findByText('Chưa có thông báo')).toBeInTheDocument();
    expect(screen.queryByText('Thông báo chung')).not.toBeInTheDocument();
  });

  it('shows a support-level change with its levels and filters unread items', async () => {
    notificationsApi.list.mockResolvedValue({
      notifications: [
        {
          id: 'level-1',
          type: 'SUPPORT_LEVEL',
          title: 'AI đã chuyển Lan Anh sang mức Hỗ trợ cao',
          body: 'Tiêu chuẩn → Hỗ trợ cao · Sai liên tiếp, đúng 0/2 câu kiểm tra gần nhất. Đã áp dụng ngay.',
          courseId: 'PRJ301',
          classId: 'SE1832',
          createdAt: '2026-11-01T00:40:00',
          readAt: null,
          unread: true,
        },
        {
          id: 'old-1',
          type: 'SUPPORT_REPLY',
          title: 'Cô Lan đã phản hồi yêu cầu hỗ trợ',
          body: 'JDK khác JRE ở điểm nào?',
          createdAt: '2026-10-01T00:40:00',
          readAt: '2026-10-01T01:00:00',
          unread: false,
        },
      ],
      unreadCount: 1,
    });
    renderBell();

    fireEvent.click(await screen.findByRole('button', { name: 'Thông báo, 1 chưa đọc' }));

    expect(screen.getByText('Tiêu chuẩn', { selector: '.notification-level__pill' })).toBeInTheDocument();
    expect(screen.getByText('Hỗ trợ cao', { selector: '.notification-level__pill' })).toBeInTheDocument();
    expect(screen.getByText('Đã áp dụng')).toBeInTheDocument();
    expect(screen.getByText('SE1832')).toBeInTheDocument();
    expect(screen.getByText(/Cô Lan đã phản hồi/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Chưa đọc (1)' }));

    expect(screen.queryByText(/Cô Lan đã phản hồi/)).toBeNull();
    expect(screen.getByRole('button', { name: /AI đã chuyển Lan Anh sang mức Hỗ trợ cao/ })).toBeInTheDocument();
  });
});
