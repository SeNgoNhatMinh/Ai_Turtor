import assert from 'node:assert/strict';
import test from 'node:test';
import { appRoutes, getAdminSectionRedirect, getHomeRouteForRole, getRouteForTab, getRouteState } from '../src/app/routes.js';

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
    { role: 'admin', tab: 'admin-expert-training' },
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
  assert.equal(getRouteState('/admin/student-profiles')?.tab, 'admin-student-profiles');
  assert.equal(getAdminSectionRedirect('/admin/academic/'), '/admin/academic/courses');
  // Terms are back (21/12/2026): the page is no longer redirected.
  assert.equal(getAdminSectionRedirect('/admin/academic/semesters'), '');
  assert.equal(getRouteState('/admin/academic/semesters')?.tab, 'admin-academic-semesters');
  assert.equal(getRouteState('/admin/academic/teaching-load')?.tab, 'admin-academic-teaching-load');
  assert.equal(getRouteState('/admin/accounts/import')?.tab, 'admin-accounts-import');
  assert.equal(getRouteState('/admin/announcements')?.tab, 'admin-announcements');
  assert.equal(getRouteState('/admin/audit-logs')?.tab, 'admin-audit-logs');
  assert.equal(getRouteState('/admin/users/teachers')?.tab, 'admin-users-teachers');
  assert.equal(getRouteState('/admin/academic/enrollments')?.tab, 'admin-academic-enrollments');
  assert.equal(getRouteState('/teacher/voice'), null);
  assert.equal(getRouteState('/unknown'), null);
});
