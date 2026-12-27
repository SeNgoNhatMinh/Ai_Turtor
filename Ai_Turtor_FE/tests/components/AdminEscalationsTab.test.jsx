import { fireEvent, render, screen, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import AdminEscalationsTab from '../../src/features/admin/users/components/AdminEscalationsTab';
import { escalationStage } from '../../src/features/admin/users/components/escalationStatus';

const list = [
  {
    id: 'e1', userName: 'Văn Hà', userEmail: 'ha@x.vn', originalQuestion: 'Tính đa hình là gì?',
    courseId: 'PRJ301', classId: 'SE1801', status: 'OFFERED', questionAskedAt: '2026-12-01T09:00:00',
    aiResponse: 'Đa hình là ...', assignedMentorName: 'Cô Lan',
  },
  {
    id: 'e2', userName: 'Minh', originalQuestion: 'JPA là gì?', courseId: 'SWP391',
    status: 'IN_CHAT', chatRoomId: 'room-1', questionAskedAt: '2026-12-02T09:00:00',
  },
  { id: 'e3', userName: 'An', originalQuestion: 'Servlet?', courseId: 'PRJ301', status: 'COMPLETED' },
];

const renderTab = (remove = vi.fn()) => render(
  <AdminEscalationsTab escalations={{ list, loading: false, reload: vi.fn(), remove }} users={[]} />,
);

describe('AdminEscalationsTab', () => {
  it('groups statuses for the filter', () => {
    expect(escalationStage('OFFERED')).toBe('waiting');
    expect(escalationStage('IN_CHAT')).toBe('chat');
    expect(escalationStage('MENTOR_ANSWERED')).toBe('done');
    expect(escalationStage('CANCELLED')).toBe('cancelled');
  });

  it('filters by status group and course', async () => {
    renderTab();
    expect(screen.getByText('Tính đa hình là gì?')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Đang trao đổi 1'));
    expect(screen.queryByText('Tính đa hình là gì?')).not.toBeInTheDocument();
    expect(screen.getByText('JPA là gì?')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Tất cả 3'));
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Lọc theo môn' }));
    fireEvent.click(await screen.findByTitle('SWP391'));
    expect(screen.queryByText('Servlet?')).not.toBeInTheDocument();
    expect(screen.getByText('JPA là gì?')).toBeInTheDocument();
  });

  it('opens on the group named in the address and ignores an unknown one', () => {
    const tab = (stage) => <AdminEscalationsTab escalations={{ list, loading: false, reload: vi.fn(), remove: vi.fn() }} users={[]} initialStage={stage} />;
    const { unmount } = render(tab('waiting'));
    expect(screen.getByText('Chưa chọn giảng viên 1')).toBeInTheDocument();
    expect(screen.getByText('Tính đa hình là gì?')).toBeInTheDocument();
    expect(screen.queryByText('JPA là gì?')).not.toBeInTheDocument();
    unmount();
    render(tab('nothing'));
    expect(screen.getByText('JPA là gì?')).toBeInTheDocument();
  });

  it('opens the detail drawer with the AI answer and blocks archiving an open chat', async () => {
    renderTab();
    fireEvent.click(screen.getByText('Tính đa hình là gì?'));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByText('Đa hình là ...')).toBeInTheDocument();
    expect(within(drawer).getByText('Cô Lan')).toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: /Hủy và lưu trữ/ })).toBeEnabled();
  });

  it('does not let an open chat be archived', async () => {
    renderTab();
    fireEvent.click(screen.getByText('JPA là gì?'));
    const drawer = await screen.findByRole('dialog');
    expect(within(drawer).getByRole('button', { name: /Hủy và lưu trữ/ })).toBeDisabled();
  });
});
