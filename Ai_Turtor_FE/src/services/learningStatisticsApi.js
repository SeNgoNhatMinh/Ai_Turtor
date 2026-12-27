import { API_BASE_URL, request } from './apiClient';
import { asArray } from './normalizers';
import { encodePath } from '../config/env';

const BASE = `${API_BASE_URL}/learning-statistics`;

function query(params = {}) {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value) search.set(key, value);
  });
  const text = search.toString();
  return text ? `?${text}` : '';
}

const get = (path, params, options = {}) => request(`${BASE}${path}${query(params)}`, { signal: options.signal });

/** Read-only learning statistics for the Admin statistics page (ADMIN only). */
export const learningStatisticsApi = {
  overview: (range = {}, options) => get('/overview', range, options),
  /** Use by day and week, AI answer quality, student ratings and support-level progress. */
  insights: (range = {}, options) => get('/insights', range, options),
  async courses(range = {}, options) {
    return asArray(await get('/courses', range, options), 'courses');
  },
  course: (courseId, params = {}, options) => get(`/courses/${encodePath(courseId)}`, params, options),
  /** The classes of one course side by side. */
  courseClasses: (courseId, range = {}, options) => get(`/courses/${encodePath(courseId)}/classes`, range, options),
  async students(range = {}, options) {
    return asArray(await get('/students', range, options), 'students');
  },
  student: (studentId, range = {}, options) => get(`/students/${encodePath(studentId)}`, range, options),
  /** One student course by course: sessions with their level, quizzes, questions per day, escalations. */
  studentTimeline: (studentId, range = {}, options) => get(`/students/${encodePath(studentId)}/timeline`, range, options),
  async teachers(range = {}, options) {
    return asArray(await get('/teachers', range, options), 'teachers');
  },
  /**
   * Active classes with students where nobody has ever asked the AI tutor (always all time).
   * An older backend answers 401 to this path; that must not sign the admin out of the home page.
   */
  async unusedClasses(_range, options) {
    return asArray(await request(`${BASE}/unused-classes`, {
      signal: options?.signal, skipUnauthorizedRedirect: true,
    }), 'classes');
  },
  /** How long students wait for a teacher's first reply, by teacher, the questions still waiting, and how many have no teacher yet. */
  replyTimes: (range = {}, options) => get('/reply-times', range, options),
  async seniors(range = {}, options) {
    return asArray(await get('/seniors', range, options), 'seniors');
  },
  /** Self-practice quizzes: attempts, scores, unfinished quizzes, by week and by course. */
  quizzes: (range = {}, options) => get('/quizzes', range, options),
  /** Students who need a look, each with every reason, and the thresholds used. */
  attention: (range = {}, options) => get('/attention', range, options),
};
