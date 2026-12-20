import { render, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import AdminAiTracesPage from '../../src/features/admin/ai-traces/AdminAiTracesPage';
import { adminAiLogsApi } from '../../src/services/adminAiLogsApi';

vi.mock('../../src/services/adminAiLogsApi', () => ({
  adminAiLogsApi: { getTraceRequests: vi.fn(), getTrace: vi.fn() },
}));

const renderAt = (url) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MemoryRouter initialEntries={[url]}>
      <AdminAiTracesPage />
    </MemoryRouter>
  </QueryClientProvider>,
);

describe('AdminAiTracesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    adminAiLogsApi.getTraceRequests.mockResolvedValue({ items: [], total: 0, statusCounts: { FAILED: 3 } });
  });

  it('takes the status filter from the link', async () => {
    renderAt('/admin/ai-traces?status=failed');
    await waitFor(() => expect(adminAiLogsApi.getTraceRequests).toHaveBeenCalled());
    expect(adminAiLogsApi.getTraceRequests.mock.calls[0][0]).toMatchObject({ status: 'FAILED' });
  });

  it('ignores an unknown status', async () => {
    renderAt('/admin/ai-traces?status=nope');
    await waitFor(() => expect(adminAiLogsApi.getTraceRequests).toHaveBeenCalled());
    expect(adminAiLogsApi.getTraceRequests.mock.calls[0][0]).toMatchObject({ status: '' });
  });
});
