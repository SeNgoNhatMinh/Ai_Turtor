import { API_BASE_URL, request } from './apiClient';
import { encodePath } from '../config/env';

// Profile of a teacher or a senior mentor.
export const staffProfileApi = {
  async get(userId) {
    return request(`${API_BASE_URL}/staff/${encodePath(userId)}/profile-details`);
  },

  async update(userId, payload) {
    return request(`${API_BASE_URL}/staff/${encodePath(userId)}/profile-details`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  },

  // { teacher: classes and questions } or { senior: review counts }.
  async workSummary(userId) {
    return request(`${API_BASE_URL}/staff/${encodePath(userId)}/work-summary`);
  },

  // ADMIN only: every teacher and senior with the main profile fields.
  async adminList({ signal } = {}) {
    const response = await request(`${API_BASE_URL}/admin/staff-profiles`, { signal });
    return response?.staff || [];
  },

  // ADMIN only: deletes the stored profile, not the account.
  async remove(userId) {
    return request(`${API_BASE_URL}/admin/staff-profiles/${encodePath(userId)}`, { method: 'DELETE' });
  },
};
