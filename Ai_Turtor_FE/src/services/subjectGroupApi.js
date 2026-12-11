import { API_BASE_URL, request } from './apiClient';
import { asArray } from './normalizers';
import { encodePath } from '../config/env';

const BASE = `${API_BASE_URL}/subject-groups`;
const jsonHeaders = { 'Content-Type': 'application/json' };

function rangeQuery({ from, to } = {}) {
  const params = new URLSearchParams();
  if (from) params.set('from', from);
  if (to) params.set('to', to);
  const query = params.toString();
  return query ? `?${query}` : '';
}

/** Subject groups ("nhóm môn"): CRUD and learning statistics. Teacher, Senior Mentor and Admin. */
export const subjectGroupApi = {
  async list(options = {}) {
    return asArray(await request(BASE, { signal: options.signal }), 'groups');
  },

  async get(groupId, options = {}) {
    return request(`${BASE}/${encodePath(groupId)}`, { signal: options.signal });
  },

  async create(payload) {
    return request(BASE, { method: 'POST', headers: jsonHeaders, body: JSON.stringify(payload) });
  },

  async update(groupId, payload) {
    return request(`${BASE}/${encodePath(groupId)}`, {
      method: 'PUT',
      headers: jsonHeaders,
      body: JSON.stringify(payload),
    });
  },

  async remove(groupId) {
    return request(`${BASE}/${encodePath(groupId)}`, { method: 'DELETE' });
  },

  async statisticsForAll(range = {}, options = {}) {
    return asArray(await request(`${BASE}/statistics${rangeQuery(range)}`, { signal: options.signal }), 'groups');
  },

  async statistics(groupId, range = {}, options = {}) {
    return request(`${BASE}/${encodePath(groupId)}/statistics${rangeQuery(range)}`, { signal: options.signal });
  },
};
