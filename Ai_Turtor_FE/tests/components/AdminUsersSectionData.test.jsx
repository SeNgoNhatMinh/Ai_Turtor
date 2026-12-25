import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderHook, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { useAdminUsersController } from '../../src/features/admin/users/useAdminUsersController';
import { adminUsersApi } from '../../src/services/adminUsersApi';

vi.mock('../../src/services/adminUsersApi', () => ({
  adminUsersApi: {
    getAdminUsers: vi.fn(async (_q, _role, _active, options = {}) => (
      options.page !== undefined ? { users: [], totalElements: 0, page: 0, size: 20 } : []
    )),
    getAdminMentors: vi.fn(async () => []),
    getAdminEscalations: vi.fn(async () => []),
  },
}));

function renderSection(section, initialRole) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  return renderHook(() => useAdminUsersController({ triggerToast: vi.fn(), section, initialRole }), { wrapper });
}

afterEach(() => vi.clearAllMocks());

describe('accounts page loads only what the open tab shows', () => {
  it('a role tab loads accounts and role counts, not mentors or support requests', async () => {
    renderSection('teachers', 'TEACHER');
    await waitFor(() => expect(adminUsersApi.getAdminUsers).toHaveBeenCalled());
    expect(adminUsersApi.getAdminUsers.mock.calls[0].slice(0, 2)).toEqual(['', 'TEACHER']);
    expect(adminUsersApi.getAdminMentors).not.toHaveBeenCalled();
    expect(adminUsersApi.getAdminEscalations).not.toHaveBeenCalled();
  });

  it('the mentor tab loads mentor profiles and staff roles only', async () => {
    renderSection('mentors');
    await waitFor(() => expect(adminUsersApi.getAdminMentors).toHaveBeenCalledTimes(1));
    const roles = adminUsersApi.getAdminUsers.mock.calls.map((call) => call[1]).sort();
    expect(roles).toEqual(['SENIOR_MENTOR', 'TEACHER']);
    expect(adminUsersApi.getAdminEscalations).not.toHaveBeenCalled();
  });

  it('the support tab loads support requests and no mentor data', async () => {
    renderSection('escalations');
    await waitFor(() => expect(adminUsersApi.getAdminEscalations).toHaveBeenCalledTimes(1));
    expect(adminUsersApi.getAdminMentors).not.toHaveBeenCalled();
  });
});
