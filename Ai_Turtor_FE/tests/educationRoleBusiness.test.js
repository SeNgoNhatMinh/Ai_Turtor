import assert from 'node:assert/strict';
import test from 'node:test';
import { appRoutes, getAdminSectionRedirect, getHomeRouteForRole, getRouteState, isRestorablePath } from '../src/app/routes.js';
import { groupTeacherExpertTasks } from '../src/features/expert-training/expertTaskBoardUtils.js';
import { isTutorV2Reviewer } from '../src/features/expert-training/expertTrainingUtils.js';
import {
  buildExpertTrainingSummary,
  getEvaluationReadiness,
  getExpertTrainingNextAction,
} from '../src/features/expert-training/expertTrainingSelectors.js';
import {
  FEEDBACK_ACTIONS,
  getFeedbackActionKeyForStar,
} from '../src/constants/answerReview.js';

const roles = ['STUDENT', 'TEACHER', 'SENIOR_MENTOR', 'ADMIN'];

test('education routes: each role has a home and student cannot open expert-training shells', () => {
  assert.equal(getHomeRouteForRole('STUDENT'), '/student/dashboard');
  assert.equal(getHomeRouteForRole('TEACHER'), '/teacher/classes');
  assert.equal(getHomeRouteForRole('SENIOR_MENTOR'), '/senior/review');
  assert.equal(getHomeRouteForRole('ADMIN'), '/admin/dashboard');

  const studentPaths = appRoutes.filter((route) => route.role === 'student').map((route) => route.path);
  const teacherExpert = appRoutes.filter((route) => route.tab === 'teacher-expert-training');
  assert.ok(studentPaths.every((path) => path.startsWith('/student/')));
  assert.ok(teacherExpert.every((route) => route.allowedAccountRoles?.includes('TEACHER')));
  assert.equal(getRouteState('/student/chat')?.role, 'student');
  // /admin/v2 is an old alias, not a page: it redirects to reindex and is never restored.
  assert.equal(getAdminSectionRedirect('/admin/v2'), '/admin/reindex');
  assert.equal(isRestorablePath('/admin/v2'), false);
});

test('education navigation tabs stay within each workspace role', () => {
  const tabsForRole = (role) => new Set(
    appRoutes.filter((route) => route.role === role && route.navigationPath !== false).map((route) => route.tab),
  );
  const studentTabs = tabsForRole('student');
  const teacherTabs = tabsForRole('teacher');
  const seniorTabs = tabsForRole('senior');
  const adminTabs = tabsForRole('admin');

  assert.ok(studentTabs.has('student-quizzes'));
  assert.ok(studentTabs.has('student-chat'));
  assert.ok(!studentTabs.has('teacher-expert-training'));
  assert.ok(!teacherTabs.has('teacher-quizzes'));
  assert.ok(!teacherTabs.has('teacher-grading'));
  assert.ok(teacherTabs.has('teacher-expert-training'));
  assert.ok(!teacherTabs.has('senior-review'));
  assert.ok(seniorTabs.has('senior-review'));
  assert.ok(!seniorTabs.has('senior-indexed-notes'));
  assert.ok(seniorTabs.has('senior-v2'));
  assert.ok(!seniorTabs.has('admin-users'));
  assert.ok(!adminTabs.has('admin-review'));
  assert.ok(adminTabs.has('admin-ai-logs-providers'));
  assert.ok(adminTabs.has('admin-ai-logs-history'));
  assert.ok(adminTabs.has('admin-ai-traces'));
  assert.ok(!adminTabs.has('admin-expert-training'));
  assert.ok(!adminTabs.has('senior-review'));
});

test('student answer feedback follows education escalation tiers', () => {
  assert.equal(getFeedbackActionKeyForStar(5), 'helpful');
  assert.equal(FEEDBACK_ACTIONS[getFeedbackActionKeyForStar(2)].reviewType, 'ANSWER_DISPUTE');
  assert.equal(FEEDBACK_ACTIONS[getFeedbackActionKeyForStar(1)].reviewType, 'ANSWER_DISPUTE');
  assert.equal(FEEDBACK_ACTIONS.sourceConflict.reviewType, 'SOURCE_CONFLICT');
});

test('teacher expert tasks split open pool, active work, and completed contributions', () => {
  const teacherId = 't-1';
  const tasks = [
    { id: '1', type: 'GOLD_QA', status: 'OPEN', priority: 2 },
    { id: '2', type: 'GOLD_QA', status: 'ASSIGNED', assigneeId: teacherId, priority: 1 },
    { id: '3', type: 'GOLD_QA', status: 'SUBMITTED', assigneeId: teacherId },
    { id: '4', type: 'GOLD_QA', status: 'COMPLETED', assigneeId: teacherId },
    { id: '5', type: 'GOLD_QA', status: 'ASSIGNED', assigneeId: 'other-teacher' },
  ];
  const groups = groupTeacherExpertTasks(tasks, teacherId);
  assert.deepEqual(groups.TODO.map((task) => task.id), ['1']);
  assert.deepEqual(groups.DOING.map((task) => task.id), ['2', '3']);
  assert.deepEqual(groups.DONE.map((task) => task.id), ['4']);
});

test('senior and admin quality gates: review priority and evaluation readiness', () => {
  roles.forEach((role) => {
    if (role === 'TEACHER') assert.equal(isTutorV2Reviewer({ role }), false);
    if (role === 'SENIOR_MENTOR' || role === 'ADMIN') assert.equal(isTutorV2Reviewer({ role }), true);
  });

  const resources = {
    gaps: [],
    tasks: [],
    goldQa: [{ id: 'g1', status: 'PENDING_REVIEW', submittedAt: '2026-07-21T09:00:00Z' }],
    rubrics: [],
    evalRuns: [],
  };
  const seniorNext = getExpertTrainingNextAction(resources, { canReview: true, userId: 'senior-1' });
  assert.equal(seniorNext.view, 'content');
  assert.equal(seniorNext.reviewId, 'g1');

  const readiness = getEvaluationReadiness({
    goldQa: [{ usage: 'EVALUATION', status: 'APPROVED', chapter: 'OOP' }],
    rubrics: [],
  });
  assert.equal(readiness.ready, true);
  const summary = buildExpertTrainingSummary({
    gaps: [{ status: 'OPEN' }],
    tasks: [{ status: 'OPEN' }, { status: 'COMPLETED' }],
    goldQa: [{ status: 'PENDING_REVIEW', usage: 'TRAINING' }],
    rubrics: [],
    evalRuns: [],
  });
  assert.equal(summary.gapCount, 1);
  assert.equal(summary.activeTaskCount, 1);
  assert.equal(summary.completedTaskCount, 1);
  assert.equal(summary.pendingReviewCount, 1);
});
