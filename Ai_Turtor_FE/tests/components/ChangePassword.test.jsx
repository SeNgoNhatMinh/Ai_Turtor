import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import ProfileModal from '../../src/components/common/ProfileModal';
import { getAuthToken, setAuthToken } from '../../src/features/auth/services/tokenStorage';

const json = (body, status = 200) => new Response(JSON.stringify(body), {
  status,
  headers: { 'Content-Type': 'application/json' },
});
let passwordCalls;
let passwordResponse;

beforeEach(() => {
  passwordCalls = [];
  setAuthToken('token-1');
  vi.stubGlobal('fetch', vi.fn(async (url, init = {}) => {
    const path = String(url);
    if (path.includes('/password')) {
      passwordCalls.push(JSON.parse(init.body));
      return passwordResponse();
    }
    if (path.includes('/refresh')) return json({ token: 'token-2' });
    return json({ userId: 'u1', fullName: 'An', email: 'an@x.vn' });
  }));
});
afterEach(() => vi.unstubAllGlobals());

function submit() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <ProfileModal isOpen onClose={() => {}} userId="u1" initialTab="security" />
    </QueryClientProvider>,
  );
  const type = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
  type('Mật khẩu hiện tại', 'old-secret');
  type('Mật khẩu mới', 'new-secret');
  type('Xác nhận mật khẩu mới', 'new-secret');
  fireEvent.click(screen.getByRole('button', { name: 'Đổi mật khẩu' }));
}

describe('change password', () => {
  it('sends the field names the backend reads', async () => {
    passwordResponse = () => json({ message: 'ok' });
    submit();
    expect(await screen.findByText('Đã đổi mật khẩu.')).toBeInTheDocument();
    expect(passwordCalls).toEqual([{ currentPassword: 'old-secret', newPassword: 'new-secret' }]);
  });

  it('keeps the session and explains a wrong current password', async () => {
    passwordResponse = () => json({ error: 'Current password is incorrect' }, 401);
    submit();
    expect(await screen.findByText('Mật khẩu hiện tại không đúng.')).toBeInTheDocument();
    expect(getAuthToken()).toBeTruthy();
  });
});
