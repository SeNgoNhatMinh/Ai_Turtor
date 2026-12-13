import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AuthedLayout from '../../src/app/layouts/AuthedLayout';
import { studentProfileApi } from '../../src/services/studentProfileApi';

vi.mock('../../src/services/studentProfileApi', () => ({ studentProfileApi: { get: vi.fn() } }));
vi.mock('../../src/features/notifications/NotificationBell', () => ({ default: () => null }));

function renderLayout(role, fullName) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <AuthedLayout
          activeRole={role.toLowerCase()}
          activeTab=""
          isDarkMode={false}
          setIsDarkMode={vi.fn()}
          currentUser={{ id: 'u1', role, fullName }}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('Student code in the header', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    studentProfileApi.get.mockResolvedValue({ userId: 'u1', studentCode: 'SE160001' });
  });

  it('shows the code under the student name', async () => {
    renderLayout('STUDENT', 'Nguyễn Văn An');
    expect(await screen.findByText('SE160001')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mở trang thông tin cá nhân' })).toHaveTextContent('Nguyễn Văn AnSE160001NA');
    expect(studentProfileApi.get).toHaveBeenCalledWith('u1');
  });

  it('does not ask for a student code for other roles', () => {
    renderLayout('TEACHER', 'Trần Bình');
    expect(screen.getByText('Giảng viên: Trần Bình')).toBeInTheDocument();
    expect(studentProfileApi.get).not.toHaveBeenCalled();
  });
});
