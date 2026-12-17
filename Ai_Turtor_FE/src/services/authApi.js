import { API_BASE_URL, request } from './apiClient';
import { setAuthToken } from '../features/auth/services/tokenStorage';
import { normalizeLoginResponse } from '../features/auth/services/authResponse';
import { revokeRefreshSession } from '../features/auth/services/tokenRefresh';

export const authApi = {
  async login(email, password) {
    const res = await request(`${API_BASE_URL}/users/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
      skipUnauthorizedRedirect: true,
      skipAuthRefresh: true,
      credentials: 'include',
    });
    const normalized = normalizeLoginResponse(res);
    if (normalized.token) setAuthToken(normalized.token);
    return normalized.user;
  },

  async googleLogin(credential) {
    const res = await request(`${API_BASE_URL}/users/google`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ credential }),
      skipUnauthorizedRedirect: true,
      skipAuthRefresh: true,
      credentials: 'include',
    });
    const normalized = normalizeLoginResponse(res);
    if (normalized.token) setAuthToken(normalized.token);
    return normalized.user;
  },

  async register(userData) {
    const res = await request(`${API_BASE_URL}/users/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(userData),
      skipUnauthorizedRedirect: true,
      skipAuthRefresh: true,
      credentials: 'include',
    });
    if (res && res.token) {
      setAuthToken(res.token);
    }
    return res;
  },

  async logout() {
    await revokeRefreshSession();
  },
};
