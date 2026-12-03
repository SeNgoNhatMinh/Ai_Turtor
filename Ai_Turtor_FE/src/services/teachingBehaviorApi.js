import { API_BASE_URL, request } from './apiClient';
import { encodePath } from '../config/env';

function queryString(values) {
  const params = new URLSearchParams();
  Object.entries(values).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') params.set(key, String(value));
  });
  const text = params.toString();
  return text ? `?${text}` : '';
}

function studentBase(studentId) {
  return `${API_BASE_URL}/teacher/students/${encodePath(studentId)}/teaching`;
}

export const teachingBehaviorApi = {
  async getStudentProfile(studentId, courseId, classId, options = {}) {
    return request(`${studentBase(studentId)}/profile${queryString({ courseId, classId })}`, {
      signal: options.signal,
    });
  },

  /** Measured effect of each teaching strategy on this student (understanding checks). */
  async getStudentStrategies(studentId, courseId, classId, options = {}) {
    return request(`${studentBase(studentId)}/strategies${queryString({ courseId, classId })}`, {
      signal: options.signal,
    });
  },

  async getStudentBehaviors(studentId, courseId, classId, options = {}) {
    return request(`${studentBase(studentId)}/behaviors${queryString({ courseId, classId })}`, {
      signal: options.signal,
    });
  },
};
