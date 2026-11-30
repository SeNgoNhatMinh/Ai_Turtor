import { API_BASE_URL, request } from './apiClient';
import { encodePath } from '../config/env';

export const teacherApi = {
  async getCourses(teacherId, options = {}) {
    return request(`${API_BASE_URL}/mentors/${encodePath(teacherId)}/courses`, {
      signal: options.signal,
    });
  },

  async getDashboard(teacherId, courseId = '', classId = '', options = {}) {
    const params = new URLSearchParams();
    if (courseId) params.append('courseId', courseId);
    if (classId) params.append('classId', classId);
    const query = params.toString();
    return request(`${API_BASE_URL}/mentors/${encodePath(teacherId)}/dashboard${query ? `?${query}` : ''}`, {
      signal: options.signal,
    });
  },

  async getClassSections(teacherId, options = {}) {
    return request(`${API_BASE_URL}/teachers/${encodePath(teacherId)}/classes`, {
      signal: options.signal,
    });
  },

  async getClassStudents(courseId, classId, teacherId = '', options = {}) {
    const params = new URLSearchParams();
    if (teacherId) params.append('teacherId', teacherId);
    if (options.page != null) params.set('page', String(options.page));
    if (options.size != null) params.set('size', String(options.size));
    if (options.query) params.set('query', String(options.query));
    const query = params.toString();
    // Teachers cannot call /api/academic/** (admin-only). Use the shared courses alias.
    return request(`${API_BASE_URL}/courses/${encodePath(courseId)}/class-sections/${encodePath(classId)}/students${query ? `?${query}` : ''}`, {
      signal: options.signal,
    });
  },

  async getTopicInsights(teacherId, courseId = '', classId = '', options = {}) {
    const params = new URLSearchParams();
    if (courseId) params.append('courseId', courseId);
    if (classId) params.append('classId', classId);
    const query = params.toString();
    return request(`${API_BASE_URL}/teachers/${encodePath(teacherId)}/topic-insights${query ? `?${query}` : ''}`, {
      signal: options.signal,
    });
  },

  async getCourseMemories(courseId, classId = '', options = {}) {
    const params = new URLSearchParams();
    if (classId) params.append('classId', classId);
    const query = params.toString();
    return request(`${API_BASE_URL}/tutor/courses/${encodePath(courseId)}/memories${query ? `?${query}` : ''}`, {
      signal: options.signal,
    });
  },
};
