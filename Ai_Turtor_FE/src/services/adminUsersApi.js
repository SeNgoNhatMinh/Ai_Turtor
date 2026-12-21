import { API_BASE_URL, request, uploadRequest } from './apiClient';
import { asArray } from './normalizers';
import { encodePath } from '../config/env';

export const adminUsersApi = {
  async importMentors(formData) {
    return uploadRequest(`${API_BASE_URL}/mentors/import`, formData, 'Import failed');
  },

  async getAdminUsers(q = '', role = '', active = '', options = {}) {
    const params = new URLSearchParams();
    if (q) params.append('q', q);
    if (role) params.append('role', role);
    if (active !== '') params.append('active', active);
    const paged = options.page !== undefined || Boolean(options.size);
    if (options.page !== undefined && options.page !== null) params.append('page', String(options.page));
    if (options.size) params.append('size', String(options.size));
    const qs = params.toString();
    const data = await request(`${API_BASE_URL}/admin/users${qs ? `?${qs}` : ''}`, {
      signal: options.signal,
    });
    if (!paged) return asArray(data, 'users', 'content');
    return {
      users: asArray(data, 'users', 'content'),
      totalElements: Number(data?.totalElements ?? data?.count ?? 0),
      page: Number(data?.page ?? options.page ?? 0),
      size: Number(data?.size ?? options.size ?? 20),
    };
  },

  async updateAdminUser(userId, payload) {
    return request(`${API_BASE_URL}/admin/users/${encodePath(userId)}`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  },

  async updateTeacherRole(teacherId, role) {
    return request(`${API_BASE_URL}/admin/teachers/${encodePath(teacherId)}/role`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ role }),
    });
  },

  /** Sets a temporary password; the response carries it once in `temporaryPassword`. */
  async resetAdminUserPassword(userId) {
    return request(`${API_BASE_URL}/admin/users/${encodePath(userId)}/reset-password`, { method: 'PUT' });
  },

  /** `reason` (optional, at most 300 characters) shows in the deleted accounts list. */
  async deleteAdminUser(userId, reason = '') {
    const query = reason ? `?reason=${encodeURIComponent(reason)}` : '';
    return request(`${API_BASE_URL}/admin/users/${encodePath(userId)}${query}`, { method: 'DELETE' });
  },

  async getMentors(category = '', options = {}) {
    const params = new URLSearchParams();
    if (category) params.append('category', category);
    const query = params.toString();
    return asArray(await request(`${API_BASE_URL}/mentors${query ? `?${query}` : ''}`, {
      signal: options.signal,
    }), 'mentors', 'content');
  },

  async getAdminMentors(q = '', options = {}) {
    const params = new URLSearchParams();
    if (q) params.append('q', q);
    const query = params.toString();
    return asArray(await request(`${API_BASE_URL}/admin/mentors${query ? `?${query}` : ''}`, {
      signal: options.signal,
    }), 'mentors', 'content');
  },

  async updateAdminMentor(mentorId, payload) {
    return request(`${API_BASE_URL}/admin/mentors/${encodePath(mentorId)}`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
  },

  async deleteAdminMentor(mentorId) {
    return request(`${API_BASE_URL}/admin/mentors/${encodePath(mentorId)}`, { method: 'DELETE' });
  },

  async getAdminEscalations(status = '', options = {}) {
    const params = new URLSearchParams();
    if (status) params.append('status', status);
    const query = params.toString();
    return asArray(
      await request(`${API_BASE_URL}/admin/mentor-escalations${query ? `?${query}` : ''}`, {
        signal: options.signal,
      }),
      'escalations',
      'content',
    );
  },

  async deleteAdminEscalation(escalationId) {
    return request(`${API_BASE_URL}/admin/mentor-escalations/${encodePath(escalationId)}`, {
      method: 'DELETE',
    });
  },
};
