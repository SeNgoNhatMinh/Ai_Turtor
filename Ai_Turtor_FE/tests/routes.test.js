import assert from 'node:assert/strict';
import test from 'node:test';
import {
  appRoutes,
  getAdminSectionRedirect,
  getHomeRouteForRole,
  getRouteForTab,
  getRouteState,
  isRestorablePath,
  routeRedirects,
} from '../src/app/routes.js';

test('keeps every canonical route unique', () => {
  assert.equal(new Set(appRoutes.map((route) => route.path)).size, appRoutes.length);
});

test('maps route paths and navigation tabs in both directions', () => {
  for (const route of appRoutes) {
    if (route.navigationPath) {
      assert.equal(getRouteForTab(route.tab), route.path);
    }
    if (!route.path.includes(':')) {
      assert.deepEqual(getRouteState(`${route.path}/`), { role: route.role, tab: route.tab });
    }
  }

  assert.deepEqual(
    getRouteState('/teacher/expert-tasks/task-123/contribute'),
    { role: 'teacher', tab: 'teacher-expert-training' },
  );
  assert.equal(getRouteForTab('teacher-expert-training'), '/teacher/expert-tasks');
  assert.deepEqual(
    getRouteState('/teacher/expert-training'),
    { role: 'teacher', tab: 'teacher-expert-training' },
  );
  assert.deepEqual(
    getRouteState('/admin/expert-training'),
    { role: 'admin', tab: 'admin-reindex' },
  );
});

test('uses stable role home routes and rejects unknown routes', () => {
  assert.equal(getHomeRouteForRole('STUDENT'), '/student/dashboard');
  assert.equal(getHomeRouteForRole('TEACHER'), '/teacher/classes');
  assert.equal(getHomeRouteForRole('senior'), '/senior/review');
  assert.equal(getHomeRouteForRole('SENIOR_MENTOR'), '/senior/review');
  assert.equal(getHomeRouteForRole('ADMIN'), '/admin/dashboard');
  assert.equal(getAdminSectionRedirect('/admin/users'), '/admin/accounts');
  assert.equal(getAdminSectionRedirect('/admin/users/students'), '/admin/accounts?tab=students');
  assert.equal(getAdminSectionRedirect('/admin/users/senior-mentors'), '/admin/accounts?tab=seniors');
  assert.equal(getAdminSectionRedirect('/admin/users/escalations'), '');
  assert.equal(getAdminSectionRedirect('/admin/student-profiles'), '/admin/accounts?tab=students');
  assert.equal(getAdminSectionRedirect('/admin/staff-profiles'), '/admin/accounts?tab=teachers');
  assert.equal(getRouteState('/admin/student-profiles')?.tab, 'admin-accounts');
  assert.equal(getAdminSectionRedirect('/admin/academic/'), '/admin/academic/courses');
  // Terms are back (21/12/2026): the page is no longer redirected.
  assert.equal(getAdminSectionRedirect('/admin/academic/semesters'), '');
  assert.equal(getRouteState('/admin/academic/semesters')?.tab, 'admin-academic-semesters');
  assert.equal(getRouteState('/admin/academic/teaching-load')?.tab, 'admin-academic-teaching-load');
  assert.equal(getRouteState('/admin/accounts/import')?.tab, 'admin-accounts-import');
  assert.equal(getRouteState('/admin/announcements')?.tab, 'admin-announcements');
  assert.equal(getRouteState('/admin/audit-logs')?.tab, 'admin-audit-logs');
  assert.equal(getRouteState('/admin/password-reset-requests')?.tab, 'admin-password-reset-requests');
  assert.equal(getRouteState('/admin/users/teachers')?.tab, 'admin-accounts');
  assert.equal(getRouteState('/admin/academic/enrollments')?.tab, 'admin-academic-enrollments');
  assert.equal(getRouteState('/teacher/voice'), null);
  assert.equal(getRouteState('/unknown'), null);
});

test('admin path matrix opens the expected tab, with or without a trailing slash', () => {
  const matrix = {
    '/admin/dashboard': 'admin-dashboard',
    '/admin/feedback': 'admin-feedback',
    '/admin/users/mentors': 'admin-users-mentors',
    '/admin/users/escalations': 'admin-users-escalations',
    '/admin/academic/courses': 'admin-academic-courses',
    '/admin/academic/classes': 'admin-academic-classes',
    '/admin/academic/enrollments': 'admin-academic-enrollments',
    '/admin/academic/import': 'admin-academic-import',
    '/admin/academic/materials': 'admin-academic-materials',
    '/admin/academic/curriculum': 'admin-academic-curriculum',
    '/admin/academic/ai-context': 'admin-academic-ai-context',
    '/admin/ai-logs/providers': 'admin-ai-logs-providers',
    '/admin/ai-logs/history': 'admin-ai-logs-history',
    '/admin/ai-traces': 'admin-ai-traces',
    '/admin/answer-cache': 'admin-answer-cache',
    '/admin/reindex': 'admin-reindex',
    '/admin/indexed-teaching-notes': 'admin-indexed-notes',
  };
  for (const [path, tab] of Object.entries(matrix)) {
    for (const variant of [path, `${path}/`]) {
      assert.deepEqual(getRouteState(variant), { role: 'admin', tab }, variant);
      assert.equal(isRestorablePath(variant), true, variant);
    }
    assert.equal(getRouteForTab(tab), path);
  }
});

test('every old admin URL has exactly one redirect to a real page', () => {
  const expected = {
    '/admin/users': '/admin/accounts',
    '/admin/users/students': '/admin/accounts?tab=students',
    '/admin/users/teachers': '/admin/accounts?tab=teachers',
    '/admin/users/senior-mentors': '/admin/accounts?tab=seniors',
    '/admin/users/admins': '/admin/accounts?tab=admins',
    '/admin/student-profiles': '/admin/accounts?tab=students',
    '/admin/staff-profiles': '/admin/accounts?tab=teachers',
    '/admin/academic': '/admin/academic/courses',
    '/admin/review-queue': '/admin/dashboard',
    '/admin/expert-training': '/admin/reindex',
    '/admin/v2': '/admin/reindex',
    '/admin/ai-logs': '/admin/ai-logs/providers',
    '/admin/ai-logs/runtime': '/admin/ai-logs/providers',
  };
  assert.deepEqual({ ...routeRedirects }, expected);
  for (const [from, to] of Object.entries(expected)) {
    assert.equal(getAdminSectionRedirect(`${from}/`), to);
    assert.equal(getAdminSectionRedirect(`${from}?tab=x`), to);
    // The alias reports the tab of its target, so the menu highlights the right page.
    assert.deepEqual(getRouteState(from), getRouteState(to));
    // Aliases are not stored as the last page, so a reload never bounces through them.
    assert.equal(isRestorablePath(from), false);
    assert.equal(isRestorablePath(to), true);
    assert.equal(appRoutes.some((route) => route.path === from), false, `${from} must not also be a page`);
  }
});

test('unknown URLs are not restorable pages', () => {
  for (const path of ['/admin/unknown', '/admin/users/everyone', '/admin', '/nothing-here']) {
    assert.equal(getRouteState(path), null, path);
    assert.equal(isRestorablePath(path), false, path);
  }
});
