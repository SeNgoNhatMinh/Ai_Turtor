import { matchPath } from 'react-router-dom';

const roleHomeRoutes = {
  student: '/student/dashboard',
  teacher: '/teacher/classes',
  senior: '/senior/review',
  senior_mentor: '/senior/review',
  admin: '/admin/dashboard',
};

export const appRoutes = [
  { role: 'student', tab: 'student-dashboard', path: '/student/dashboard' },
  { role: 'student', tab: 'student-chat', path: '/student/chat' },
  { role: 'student', tab: 'student-quizzes', path: '/student/quizzes' },
  { role: 'student', tab: 'student-escalation', path: '/student/mentor-review' },
  { role: 'student', tab: 'student-escalation', path: '/student/mentor-review/:ticketId' },
  { role: 'student', tab: 'student-feedback', path: '/student/feedback' },
  { role: 'student', tab: 'student-profile', path: '/student/profile' },
  { role: 'teacher', tab: 'teacher-classes', path: '/teacher/classes', allowedAccountRoles: ['TEACHER'] },
  { role: 'teacher', tab: 'teacher-escalations', path: '/teacher/review-queue', allowedAccountRoles: ['TEACHER'] },
  { role: 'teacher', tab: 'teacher-tutoring', path: '/teacher/ai-tutoring', allowedAccountRoles: ['TEACHER'] },
  { role: 'teacher', tab: 'teacher-profile', path: '/teacher/profile', allowedAccountRoles: ['TEACHER'] },
  { role: 'senior', tab: 'senior-profile', path: '/senior/profile', allowedAccountRoles: ['SENIOR_MENTOR'] },
  {
    role: 'senior',
    tab: 'senior-review',
    path: '/senior/review',
    allowedAccountRoles: ['SENIOR_MENTOR'],
    navigationPath: true,
  },
  {
    role: 'teacher',
    tab: 'teacher-expert-training',
    path: '/teacher/expert-tasks',
    allowedAccountRoles: ['TEACHER'],
    navigationPath: true,
  },
  {
    role: 'teacher',
    tab: 'teacher-expert-training',
    path: '/teacher/expert-tasks/:taskId/contribute',
    allowedAccountRoles: ['TEACHER'],
  },
  {
    role: 'senior',
    tab: 'senior-v2',
    path: '/senior/v2',
    allowedAccountRoles: ['SENIOR_MENTOR'],
    navigationPath: true,
  },
  {
    role: 'senior',
    tab: 'senior-answer-cache',
    path: '/senior/answer-cache',
    allowedAccountRoles: ['SENIOR_MENTOR'],
    navigationPath: true,
  },
  { role: 'admin', tab: 'admin-dashboard', path: '/admin/dashboard' },
  { role: 'admin', tab: 'admin-feedback', path: '/admin/feedback', navigationPath: true },
  {
    role: 'admin',
    tab: 'admin-profile',
    path: '/admin/profile',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-learning-statistics',
    path: '/admin/learning-statistics',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-accounts',
    path: '/admin/accounts',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-accounts-import',
    path: '/admin/accounts/import',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-announcements',
    path: '/admin/announcements',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-password-reset-requests',
    path: '/admin/password-reset-requests',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-audit-logs',
    path: '/admin/audit-logs',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-academic-semesters',
    path: '/admin/academic/semesters',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-academic-teaching-load',
    path: '/admin/academic/teaching-load',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  { role: 'admin', tab: 'admin-users-mentors', path: '/admin/users/mentors', navigationPath: true },
  { role: 'admin', tab: 'admin-users-escalations', path: '/admin/users/escalations', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-courses', path: '/admin/academic/courses', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-classes', path: '/admin/academic/classes', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-enrollments', path: '/admin/academic/enrollments', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-import', path: '/admin/academic/import', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-materials', path: '/admin/academic/materials', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-curriculum', path: '/admin/academic/curriculum', navigationPath: true },
  { role: 'admin', tab: 'admin-academic-ai-context', path: '/admin/academic/ai-context', navigationPath: true },
  { role: 'admin', tab: 'admin-ai-logs-providers', path: '/admin/ai-logs/providers', navigationPath: true },
  { role: 'admin', tab: 'admin-ai-logs-history', path: '/admin/ai-logs/history', navigationPath: true },
  {
    role: 'admin',
    tab: 'admin-ai-traces',
    path: '/admin/ai-traces',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-answer-cache',
    path: '/admin/answer-cache',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-reindex',
    path: '/admin/reindex',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
  {
    role: 'admin',
    tab: 'admin-indexed-notes',
    path: '/admin/indexed-teaching-notes',
    allowedAccountRoles: ['ADMIN'],
    navigationPath: true,
  },
];

const tabRoutes = appRoutes.reduce((routes, route) => {
  if (route.navigationPath || !routes[route.tab]) routes[route.tab] = route.path;
  return routes;
}, {});

// The teacher alias depends on the account (teacher or senior), so AppRouter decides it.
const legacyRouteStates = {
  '/teacher/expert-training': { role: 'teacher', tab: 'teacher-expert-training' },
};

/**
 * Old or section-level admin URLs and the page each one opens. AppRouter renders one
 * <Navigate replace> per entry; nothing else redirects these paths. Query strings are
 * dropped because they belonged to the old page.
 */
export const routeRedirects = Object.freeze({
  // The old per-role account pages are now tabs of the one accounts page.
  '/admin/users': '/admin/accounts',
  '/admin/users/students': '/admin/accounts?tab=students',
  '/admin/users/teachers': '/admin/accounts?tab=teachers',
  '/admin/users/senior-mentors': '/admin/accounts?tab=seniors',
  '/admin/users/admins': '/admin/accounts?tab=admins',
  // The profile pages were folded into the accounts page (Hồ sơ tab of each person).
  '/admin/student-profiles': '/admin/accounts?tab=students',
  '/admin/staff-profiles': '/admin/accounts?tab=teachers',
  '/admin/academic': '/admin/academic/courses',
  '/admin/review-queue': '/admin/dashboard',
  '/admin/expert-training': '/admin/reindex',
  '/admin/v2': '/admin/reindex',
  '/admin/ai-logs': '/admin/ai-logs/providers',
  '/admin/ai-logs/runtime': '/admin/ai-logs/providers',
});

function normalizePath(pathname) {
  return String(pathname || '').split(/[?#]/)[0].replace(/\/+$/, '') || '/';
}

export function getAdminSectionRedirect(pathname) {
  return routeRedirects[normalizePath(pathname)] || '';
}

/** True for paths worth reopening after a reload: real pages, not aliases or unknown URLs. */
export function isRestorablePath(pathname) {
  const normalizedPath = normalizePath(pathname);
  if (routeRedirects[normalizedPath] || legacyRouteStates[normalizedPath]) return false;
  return appRoutes.some(({ path }) => matchPath({ path, end: true }, normalizedPath));
}

export function getRouteForTab(tab) {
  return tabRoutes[tab] || '';
}

export function getStudentSupportPath(escalationId) {
  const path = getRouteForTab('student-escalation');
  const ticketId = String(escalationId || '').trim();
  return ticketId ? `${path}?${new URLSearchParams({ ticket: ticketId })}` : path;
}

export function getHomeRouteForRole(role) {
  return roleHomeRoutes[String(role || '').toLowerCase()] || roleHomeRoutes.student;
}

export function getRouteConfig(pathname) {
  const redirect = routeRedirects[normalizePath(pathname)];
  const normalizedPath = normalizePath(redirect || pathname);
  if (legacyRouteStates[normalizedPath]) {
    return { ...legacyRouteStates[normalizedPath], path: normalizedPath, legacy: true };
  }
  return appRoutes.find(({ path }) => matchPath({ path, end: true }, normalizedPath)) || null;
}

export function getRouteState(pathname) {
  const route = getRouteConfig(pathname);
  if (!route) return null;
  return {
    tab: route.tab,
    role: route.role,
  };
}
