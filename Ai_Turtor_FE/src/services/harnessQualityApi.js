import { API_BASE_URL, blobRequest, request } from './apiClient';
import { encodePath } from '../config/env';

/** Off-topic questions (teacher review) and the admin quality summary of the AI harness. */
export const harnessQualityApi = {
  async listOffTopic(courseId, status = '', options = {}) {
    const params = new URLSearchParams({ courseId });
    if (status) params.append('status', status);
    return request(`${API_BASE_URL}/teacher/off-topic-questions?${params}`, { signal: options.signal });
  },

  async reviewOffTopic(id, { status, note = '', answer = '' }) {
    return request(`${API_BASE_URL}/teacher/off-topic-questions/${encodePath(id)}`, {
      method: 'PATCH',
      body: { status, note, answer },
    });
  },

  async exportOffTopicCsv(courseId) {
    return blobRequest(`${API_BASE_URL}/teacher/off-topic-questions/export?${new URLSearchParams({ courseId })}`);
  },

  async getSummary(days = 30, options = {}) {
    return request(`${API_BASE_URL}/admin/dashboard/harness-summary?days=${days}`, { signal: options.signal });
  },

  async getGuardrails(options = {}) {
    return request(`${API_BASE_URL}/admin/guardrails`, { signal: options.signal });
  },
};
