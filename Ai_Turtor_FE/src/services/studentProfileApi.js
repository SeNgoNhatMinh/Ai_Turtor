import { API_BASE_URL, request } from './apiClient';
import { encodePath } from '../config/env';

// Extended student record (identity, academic, ID card, parent, health insurance).
export const studentProfileApi = {
  async get(userId) {
    return request(`${API_BASE_URL}/students/${encodePath(userId)}/profile-details`);
  },

  async update(userId, payload) {
    return request(`${API_BASE_URL}/students/${encodePath(userId)}/profile-details`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  },

  // The student's own questions and correct rate, one item per course.
  async courseProgress(userId) {
    const response = await request(`${API_BASE_URL}/students/${encodePath(userId)}/course-progress`);
    return response?.courses || [];
  },

  // ADMIN only: every student with the main profile fields.
  async adminList({ signal } = {}) {
    const response = await request(`${API_BASE_URL}/admin/student-profiles`, { signal });
    return response?.students || [];
  },

  // ADMIN only: deletes the stored profile, not the account.
  async remove(userId) {
    return request(`${API_BASE_URL}/admin/student-profiles/${encodePath(userId)}`, { method: 'DELETE' });
  },
};
