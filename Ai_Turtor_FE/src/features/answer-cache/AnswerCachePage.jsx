import { useState } from 'react';
import { Alert } from 'antd';
import { useManualRefresh } from '../../app/queryLoading';
import PageHeader from '../../components/common/PageHeader';
import AnswerCacheFilters from './components/AnswerCacheFilters';
import AnswerCacheStats from './components/AnswerCacheStats';
import AnswerCacheTable from './components/AnswerCacheTable';
import CacheHitAuditTable from './components/CacheHitAuditTable';
import { useAnswerCacheManagement } from './hooks/useAnswerCacheManagement';
import { useAnswerCacheScope } from './hooks/useAnswerCacheScope';
import './AnswerCachePage.css';

export default function AnswerCachePage({
  currentUser,
  courseId,
  setCourseId,
  triggerToast,
  mode = 'senior',
}) {
  const isAdmin = mode === 'admin';
  const scope = useAnswerCacheScope({ courseId, setCourseId });
  const controller = useAnswerCacheManagement({ currentUser, courseId, triggerToast });
  const [refreshing, refresh] = useManualRefresh(() => Promise.all([
    scope.reloadCourses(), controller.refresh(),
  ]));
  // Shared by the list and the reuse log, so a log row opens the answer it served.
  const [detailId, setDetailId] = useState(null);

  return (
    <div className="portal-section answer-cache-page">
      <PageHeader
        eyebrow={isAdmin ? 'Giám sát AI' : 'Kiểm duyệt chuyên môn'}
        title={isAdmin ? 'Quản lý cache câu trả lời AI' : 'Cache câu trả lời AI'}
        description={isAdmin
          ? 'Quản lý câu trả lời đã lưu theo môn học và theo dõi các lượt tái sử dụng.'
          : 'Rà soát câu trả lời đã lưu và đối chiếu lại khi học liệu thay đổi.'}
      />

      {controller.error && (
        <Alert className="answer-cache-alert" type="error" showIcon title={controller.error} />
      )}
      {controller.notice && (
        <Alert
          className="answer-cache-alert"
          type="success"
          showIcon
          closable
          title={controller.notice}
          onClose={() => controller.setNotice('')}
        />
      )}

      <AnswerCacheFilters
        courseId={courseId}
        courseOptions={scope.courseOptions}
        loadingCourses={scope.loadingCourses}
        filters={controller.filters}
        loading={refreshing}
        onCourseChange={(value) => {
          controller.setFilters((filters) => ({ ...filters, classId: '' }));
          setDetailId(null);
          setCourseId(value);
        }}
        onChange={controller.setFilters}
        onRefresh={refresh}
      />

      {/* Course hints arrive after the course list loads; below the filters they
          fill the empty content area instead of pushing the filters down. */}
      {scope.coursesError && (
        <Alert className="answer-cache-alert" type="warning" showIcon title={scope.coursesError} />
      )}
      {!courseId && !scope.loadingCourses && (
        <Alert
          className="answer-cache-alert"
          type="info"
          showIcon
          title="Chọn môn học để xem cache câu trả lời AI."
        />
      )}

      {courseId && (
        <AnswerCacheStats
          stats={controller.stats}
          failed={controller.statsError}
          diagnostics={controller.diagnostics}
          diagnosticsLoading={controller.diagnosticsLoading}
        />
      )}

      {courseId && (
        <AnswerCacheTable
          key={courseId}
          error={controller.listError}
          entries={controller.entries}
          loading={controller.loading}
          mutationKey={controller.mutationKey}
          detailId={detailId}
          onDetailChange={setDetailId}
          onApprove={controller.approveEntry}
          onCorrect={controller.correctEntry}
          onDisable={controller.disableEntry}
          onDelete={controller.deleteEntry}
        />
      )}
      {courseId && (
        <CacheHitAuditTable
          hits={controller.recentHits}
          entries={controller.entries}
          loading={controller.hitsLoading}
          failed={controller.hitsError}
          onOpenEntry={setDetailId}
        />
      )}
    </div>
  );
}
