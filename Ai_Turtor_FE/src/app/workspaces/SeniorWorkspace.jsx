import { lazy, Suspense } from 'react';
import AsyncState from '../../components/common/AsyncState';
import FeatureErrorBoundary from '../../components/common/FeatureErrorBoundary';

const seniorPages = {
  'senior-review': lazy(() => import('../../features/senior/review/SeniorReviewPage')),
  'senior-v2': lazy(() => import('../../features/senior/expert-training/SeniorExpertTrainingPage')),
  'senior-answer-cache': lazy(() => import('../../features/senior/answer-cache/SeniorAnswerCachePage')),
  'senior-profile': lazy(() => import('../../features/staff/profile/StaffProfilePage')),
};

function SeniorPageFallback() {
  return <AsyncState loading loadingLabel="Đang tải không gian kiểm duyệt..." loadingRows={6} />;
}

export default function SeniorWorkspace({
  activeTab,
  currentUser,
  courseId,
  setCourseId,
  triggerToast,
  switchTab,
}) {
  const Page = seniorPages[activeTab];
  if (!Page) return null;

  return (
    <FeatureErrorBoundary featureName="Trang kiểm duyệt" key={activeTab}>
      <Suspense fallback={<SeniorPageFallback />}>
        <Page
          currentUser={currentUser}
          teacherId={currentUser?.userId || currentUser?.id || ''}
          courseId={courseId}
          setCourseId={setCourseId}
          triggerToast={triggerToast}
          switchTab={switchTab}
          homeTab="senior-review"
        />
      </Suspense>
    </FeatureErrorBoundary>
  );
}
