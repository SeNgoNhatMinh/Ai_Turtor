import { lazy, Suspense } from 'react';
import AsyncState from '../../components/common/AsyncState';
import FeatureErrorBoundary from '../../components/common/FeatureErrorBoundary';

const adminPages = {
  'admin-dashboard': lazy(() => import('../../features/admin/dashboard/AdminDashboardPage')),
  'admin-profile': lazy(() => import('../../features/admin/account/AdminAccountPage')),
  'admin-accounts': lazy(() => import('../../features/admin/overview/AdminAccountsPage')),
  'admin-users': lazy(() => import('../../features/admin/users/AdminUsersPage')),
  'admin-academic': lazy(() => import('../../features/admin/academic/AdminAcademicPage')),
  'admin-ai-logs': lazy(() => import('../../features/admin/ai-logs/AdminAiLogsPage')),
  'admin-ai-logs-providers': lazy(() => import('../../features/admin/ai-logs/AdminAiLogsPage')),
  'admin-ai-logs-stats': lazy(() => import('../../features/admin/ai-logs/AdminAiLogsPage')),
  'admin-ai-logs-history': lazy(() => import('../../features/admin/ai-logs/AdminAiLogsPage')),
  'admin-ai-traces': lazy(() => import('../../features/admin/ai-traces/AdminAiTracesPage')),
  'admin-answer-cache': lazy(() => import('../../features/admin/answer-cache/AdminAnswerCachePage')),
  'admin-reindex': lazy(() => import('../../features/admin/reindex/AdminReindexPage')),
  'admin-feedback': lazy(() => import('../../features/feedback/AdminFeedbackPage')),
  'admin-learning-statistics': lazy(() => import('../../features/learning-statistics/AdminLearningStatisticsPage')),
  'admin-indexed-notes': lazy(() => import('../../features/admin/indexed-teaching-notes/AdminIndexedTeachingNotesPage')),
  'admin-accounts-import': lazy(() => import('../../features/admin/management/StudentAccountImportPage')),
  'admin-announcements': lazy(() => import('../../features/admin/management/AnnouncementsPage')),
  'admin-audit-logs': lazy(() => import('../../features/admin/management/AuditLogPage')),
  'admin-academic-semesters': lazy(() => import('../../features/admin/management/SemestersPage')),
  'admin-academic-teaching-load': lazy(() => import('../../features/admin/management/TeachingLoadPage')),
};

function AdminPageFallback() {
  return <AsyncState loading loadingLabel="Đang tải trang quản trị..." loadingRows={6} />;
}

export default function AdminWorkspace({
  activeTab,
  currentUser,
  updateCurrentUser,
  switchTab,
  courseId,
  setCourseId,
  triggerToast,
}) {
  // A page of its own wins over the prefix groups below (admin-academic-semesters is not the academic page).
  const pageKey = adminPages[activeTab] ? activeTab : activeTab.startsWith('admin-users')
    ? 'admin-users'
    : activeTab.startsWith('admin-academic')
      ? 'admin-academic'
      : activeTab.startsWith('admin-ai-logs')
        ? 'admin-ai-logs'
        : activeTab;
  const Page = adminPages[pageKey];
  if (!Page) return null;
  const aiLogSection = {
    'admin-ai-logs': 'providers',
    'admin-ai-logs-providers': 'providers',
    'admin-ai-logs-stats': 'runtime',
    'admin-ai-logs-history': 'history',
  }[activeTab];
  const userSection = {
    'admin-users': 'students',
    'admin-users-students': 'students',
    'admin-users-teachers': 'teachers',
    'admin-users-senior-mentors': 'senior-mentors',
    'admin-users-admins': 'admins',
    'admin-users-mentors': 'mentors',
    'admin-users-escalations': 'escalations',
  }[activeTab];
  const academicSection = {
    'admin-academic': 'courses',
    'admin-academic-courses': 'courses',
    'admin-academic-classes': 'classes',
    'admin-academic-enrollments': 'enrollments',
    'admin-academic-import': 'import',
    'admin-academic-materials': 'materials',
    'admin-academic-curriculum': 'curriculum',
    'admin-academic-ai-context': 'ai-context',
  }[activeTab];

  return (
    <FeatureErrorBoundary featureName="Trang quản trị" key={activeTab}>
      <Suspense fallback={<AdminPageFallback />}>
        <Page
          section={aiLogSection || userSection || academicSection}
          currentUser={currentUser}
          updateCurrentUser={updateCurrentUser}
          switchTab={switchTab}
          teacherId={currentUser?.userId || currentUser?.id || ''}
          courseId={courseId}
          setCourseId={setCourseId}
          triggerToast={triggerToast}
        />
      </Suspense>
    </FeatureErrorBoundary>
  );
}
