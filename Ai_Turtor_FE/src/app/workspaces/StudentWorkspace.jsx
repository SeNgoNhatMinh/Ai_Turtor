import { lazy, Suspense, useEffect, useMemo } from 'react';
import AsyncState from '../../components/common/AsyncState';
import FeatureErrorBoundary from '../../components/common/FeatureErrorBoundary';
import { useStudentEnrollmentOptions } from '../../hooks/useStudentEnrollmentOptions';

const studentPages = {
  'student-dashboard': lazy(() => import('../../features/student/dashboard/StudentDashboardPage')),
  'student-chat': lazy(() => import('../../features/student/chat/StudentChatPage')),
  'student-quizzes': lazy(() => import('../../features/student/quizzes/PracticeQuizzesPage')),
  'student-escalation': lazy(() => import('../../features/student/mentor-review/MentorReviewPage')),
  'student-feedback': lazy(() => import('../../features/feedback/StudentFeedbackPage')),
  'student-learning-statistics': lazy(() => import('../../features/learning-statistics/StudentLearningStatisticsPage')),
};

function StudentPageFallback() {
  return <AsyncState loading loadingLabel="Đang tải trang sinh viên..." loadingRows={6} />;
}

export default function StudentWorkspace({
  currentUser,
  activeTab,
  switchTab,
  courseId,
  setCourseId,
  classId,
  setClassId,
  isDarkMode,
  triggerToast,
  onLogout,
}) {
  const currentUserId = currentUser?.userId || currentUser?.id || '';
  const studentLookupIds = useMemo(() => [
    currentUser?.studentId,
    currentUser?.studentCode,
    currentUser?.email,
    currentUser?._id,
  ], [currentUser?.studentId, currentUser?.studentCode, currentUser?.email, currentUser?._id]);
  const enrollment = useStudentEnrollmentOptions({
    studentId: currentUserId,
    lookupIds: studentLookupIds,
    courseId,
    classId,
    setCourseId,
    setClassId,
    skipUnauthorizedRedirect: true,
  });
  const studentId = enrollment.resolvedStudentId || currentUserId;
  const Page = studentPages[activeTab];

  useEffect(() => {
    if (!currentUserId) return;
    enrollment.loadStudentEnrollments();
    // Enrollment is identity-scoped; course selection is derived from this response.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentUserId]);

  if (!Page) return null;

  return (
    <FeatureErrorBoundary featureName="Trang sinh viên" key={activeTab}>
      <Suspense fallback={<StudentPageFallback />}>
        <Page
          currentUser={currentUser}
          studentId={studentId}
          courseId={courseId}
          setCourseId={setCourseId}
          classId={classId}
          isDarkMode={isDarkMode}
          switchTab={switchTab}
          triggerToast={triggerToast}
          enrollment={enrollment}
          onLogout={onLogout}
          role="student"
        />
      </Suspense>
    </FeatureErrorBoundary>
  );
}
