import { API_BASE_URL, request } from './apiClient';
import { ApiError } from './httpClient';
import { encodePath } from '../config/env';

export const profileApi = {
  async get(userId) {
    const params = new URLSearchParams({ userId });
    return request(`${API_BASE_URL}/users/profile?${params}`);
  },

  async update(userId, payload) {
    return request(`${API_BASE_URL}/users/${encodePath(userId)}/profile`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  },

  async changePassword(userId, payload) {
    try {
      return await request(`${API_BASE_URL}/users/${encodePath(userId)}/password`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
        // The backend answers 401 for a wrong current password; that must not end the session.
        skipUnauthorizedRedirect: true,
      });
    } catch (error) {
      if (error.status === 401 && /current password is incorrect/i.test(error.rawMessage || '')) {
        throw new ApiError({ message: 'Mật khẩu hiện tại không đúng.', status: 401, code: 'WRONG_PASSWORD' });
      }
      throw error;
    }
  },
};
