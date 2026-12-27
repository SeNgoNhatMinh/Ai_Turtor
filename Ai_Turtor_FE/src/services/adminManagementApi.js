import { API_BASE_URL, blobRequest, request, uploadRequest } from './apiClient';
import { encodePath } from '../config/env';

/** Admin management APIs: terms, announcements, audit log, deleted accounts, teaching load, account import. */

const json = (method, body) => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

const withQuery = (path, params = {}) => {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') query.append(key, String(value));
  });
  const text = query.toString();
  return `${API_BASE_URL}${path}${text ? `?${text}` : ''}`;
};

const fileForm = (file) => {
  const form = new FormData();
  form.append('file', file);
  return form;
};

export const semestersApi = {
  list: async (options = {}) => (await request(`${API_BASE_URL}/admin/semesters`, { signal: options.signal }))?.semesters || [],
  create: (payload) => request(`${API_BASE_URL}/admin/semesters`, json('POST', payload)),
  update: (code, payload) => request(`${API_BASE_URL}/admin/semesters/${encodePath(code)}`, json('PUT', payload)),
  remove: (code) => request(`${API_BASE_URL}/admin/semesters/${encodePath(code)}`, { method: 'DELETE' }),
  classes: async (code, options = {}) => (await request(
    `${API_BASE_URL}/admin/semesters/${encodePath(code)}/classes`,
    { signal: options.signal },
  ))?.classes || [],
  assignClasses: async (code, add = [], remove = []) => (await request(
    `${API_BASE_URL}/admin/semesters/${encodePath(code)}/classes`,
    json('PUT', { add, remove }),
  ))?.classes || [],
};

export const announcementsApi = {
  list: async (options = {}) => (await request(`${API_BASE_URL}/admin/announcements`, { signal: options.signal }))?.announcements || [],
  create: (payload) => request(`${API_BASE_URL}/admin/announcements`, json('POST', payload)),
  update: (id, payload) => request(`${API_BASE_URL}/admin/announcements/${encodePath(id)}`, json('PUT', payload)),
  remove: (id) => request(`${API_BASE_URL}/admin/announcements/${encodePath(id)}`, { method: 'DELETE' }),
  mine: async (options = {}) => (await request(`${API_BASE_URL}/announcements/me`, {
    signal: options.signal,
    skipUnauthorizedRedirect: true,
  }))?.announcements || [],
};

export const auditLogsApi = {
  search: (filter = {}, options = {}) => request(withQuery('/admin/audit-logs', filter), { signal: options.signal }),
  actors: async (options = {}) => (await request(`${API_BASE_URL}/admin/audit-logs/actors`, { signal: options.signal }))?.actors || [],
};

export const deletedAccountsApi = {
  list: async (filter = {}, options = {}) => (await request(withQuery('/admin/deleted-accounts', filter), { signal: options.signal }))?.accounts || [],
};

export const passwordResetRequestsApi = {
  list: async (options = {}) => (await request(`${API_BASE_URL}/admin/password-reset-requests`, { signal: options.signal }))?.requests || [],
  pendingCount: async (options = {}) => Number((await request(`${API_BASE_URL}/admin/password-reset-requests/pending-count`, { signal: options.signal }))?.pending) || 0,
  /** { request, temporaryPassword }: the password is shown once. */
  reset: (id) => request(`${API_BASE_URL}/admin/password-reset-requests/${encodePath(id)}/reset`, { method: 'PUT' }),
  close: (id, adminNote) => request(`${API_BASE_URL}/admin/password-reset-requests/${encodePath(id)}/close`, json('PUT', { adminNote })),
};

export const teachingLoadApi = {
  get: (filter = {}, options = {}) => request(withQuery('/admin/teaching-load', filter), { signal: options.signal }),
};

/** The enrollments of one class, with each student's name, code and email taken from their account. */
export async function classStudents(courseId, classId, options = {}) {
  const path = `${API_BASE_URL}/academic/courses/${encodePath(courseId)}/class-sections/${encodePath(classId)}/students`;
  return (await request(path, { signal: options.signal }))?.students || [];
}

export const studentAccountImportApi = {
  template: () => blobRequest(`${API_BASE_URL}/admin/student-accounts/import/template.xlsx`),
  preview: (file) => uploadRequest(`${API_BASE_URL}/admin/student-accounts/import/preview`, fileForm(file), 'Không kiểm tra được tệp.'),
  create: (file) => uploadRequest(`${API_BASE_URL}/admin/student-accounts/import`, fileForm(file), 'Không tạo được tài khoản.'),
};

export const outreachApi = {
  overview: (options = {}) => request(`${API_BASE_URL}/admin/outreach`, { signal: options.signal, skipUnauthorizedRedirect: true }),
  messageStudent: (studentId, text) => request(
    `${API_BASE_URL}/admin/outreach/students/${encodePath(studentId)}/message`,
    json('POST', { text }),
  ),
  remindTeacher: (escalationId) => request(
    `${API_BASE_URL}/admin/outreach/questions/${encodePath(escalationId)}/remind`,
    { method: 'POST' },
  ),
};

/** Saves a downloaded file (Blob) under the given name. */
export function saveBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(url);
}

/**
 * Gives a class a teacher. The class API saves the whole record, so the stored class is read
 * first and sent back with only the teacher changed (term, status and dates stay).
 */
export async function assignClassTeacher(courseId, classId, teacher) {
  const path = `${API_BASE_URL}/admin/courses/${encodePath(courseId)}/class-sections/${encodePath(classId)}`;
  const current = await request(path);
  return request(path, json('PUT', {
    ...current,
    teacherId: teacher.teacherId,
    teacherName: teacher.name || '',
    teacherEmail: teacher.email || '',
  }));
}
