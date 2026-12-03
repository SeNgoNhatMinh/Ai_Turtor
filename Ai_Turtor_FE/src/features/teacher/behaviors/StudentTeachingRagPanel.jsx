import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Alert, Skeleton } from 'antd';
import { queryKeys } from '../../../app/queryKeys';
import { getUserFacingError } from '../../../services/apiClient';
import { teachingBehaviorApi } from '../../../services/teachingBehaviorApi';
import {
  buildLearningOverview,
  buildTeachingApproaches,
} from '../../student/learning/aiSupportPresentation';
import { TeachingStrategyEvidence } from '../../student/chat/components/TeachingStrategyBadge';
import './TeachingBehaviors.css';

const EMPTY_LIST = [];

/**
 * How AI supports one student in a course. Read-only: the AI picks and applies
 * its teaching approach itself from the student's results.
 */
export default function StudentTeachingRagPanel({
  studentId,
  courseId,
  classId,
  masteredTopics,
  improveTopics,
  recentResults,
  learningUpdatedAt,
  supportLevel,
}) {
  const enabled = Boolean(studentId && courseId && classId);
  const strategyQuery = useQuery({
    queryKey: ['teacher', 'student-strategies', studentId, courseId, classId],
    queryFn: ({ signal }) => teachingBehaviorApi.getStudentStrategies(studentId, courseId, classId, { signal }),
    enabled,
    staleTime: 30_000,
  });
  const ragQuery = useQuery({
    queryKey: queryKeys.studentTeachingRag(studentId, courseId, classId),
    queryFn: ({ signal }) => teachingBehaviorApi.getStudentBehaviors(studentId, courseId, classId, { signal }),
    enabled,
    staleTime: 15_000,
  });
  const data = ragQuery.data;
  const profile = data?.profile;
  const personal = data?.personal ?? EMPTY_LIST;
  const pinned = data?.pinned ?? EMPTY_LIST;
  const blocked = data?.blocked ?? EMPTY_LIST;

  const learningOverview = useMemo(() => buildLearningOverview({
    // Only show topics backed by learning evidence props — never invent progress.
    masteredTopics,
    improveTopics,
    recentResults,
    updatedAt: learningUpdatedAt || profile?.updatedAt,
  }), [
    improveTopics,
    learningUpdatedAt,
    masteredTopics,
    profile?.updatedAt,
    recentResults,
  ]);

  // What the tutor applies: the student's own approaches (chosen by the AI) plus
  // any still-active pins from before, minus blocked ones.
  const activeBehaviors = useMemo(() => {
    const blockedIds = new Set(blocked.map((item) => item.id));
    const pinnedIds = new Set(pinned.map((item) => item.id));
    return [
      ...personal.filter((item) => item.status === 'APPROVED' || item.status === 'AI_PENDING'),
      ...pinned.filter((item) => item.scope !== 'STUDENT' || !personal.some((row) => row.id === item.id)),
    ].filter((item, index, list) => list.findIndex((row) => row.id === item.id) === index)
      .filter((item) => !blockedIds.has(item.id) || pinnedIds.has(item.id));
  }, [blocked, personal, pinned]);

  const teachingApproaches = useMemo(() => buildTeachingApproaches({
    behaviors: activeBehaviors,
    supportLevel,
    masteredTopics: learningOverview.masteredTopics,
    improveTopics: learningOverview.improveTopics,
  }), [activeBehaviors, learningOverview.improveTopics, learningOverview.masteredTopics, supportLevel]);

  if (!enabled) {
    return <Alert type="info" showIcon message="Chọn lớp của sinh viên để xem cách AI hỗ trợ học." />;
  }
  if (ragQuery.isLoading) return <Skeleton active paragraph={{ rows: 4 }} />;
  if (ragQuery.isError) {
    return <Alert type="error" showIcon message="Không tải được cách AI hỗ trợ học"
      description={getUserFacingError(ragQuery.error, 'Thử lại sau ít phút.')} />;
  }

  return (
    <div className="student-rag-panel">
      <section className="student-rag-card">
        <h5>Tình hình học tập</h5>
        <p className="student-rag-card__hint">
          Lấy từ lịch sử học với AI Tutor. Chủ đề đã học chưa phải là đánh giá mức nắm vững; xem phần đánh giá tiến bộ ở trên.
        </p>
        <div className="student-rag-overview">
          <div>
            <strong>Chủ đề đã học</strong>
            {learningOverview.masteredTopics.length ? (
              <ul>{learningOverview.masteredTopics.slice(0, 6).map((item) => <li key={item}>{item}</li>)}</ul>
            ) : (
              <p className="student-rag-card__hint">Sinh viên chưa học chủ đề nào với AI Tutor.</p>
            )}
          </div>
          <div>
            <strong>Chủ đề cần củng cố</strong>
            {learningOverview.improveTopics.length ? (
              <ul>{learningOverview.improveTopics.slice(0, 6).map((item) => <li key={item}>{item}</li>)}</ul>
            ) : (
              <p className="student-rag-card__hint">Chưa phát hiện chủ đề cần củng cố.</p>
            )}
          </div>
          <div>
            <strong>Câu sinh viên hỏi gần đây</strong>
            {learningOverview.recentResults.length ? (
              <ul>{learningOverview.recentResults.slice(0, 5).map((item) => <li key={item}>{item}</li>)}</ul>
            ) : (
              <p className="student-rag-card__hint">Sinh viên chưa tự đặt câu hỏi nào gần đây.</p>
            )}
          </div>
        </div>
      </section>

      <section className="student-rag-card">
        <h5>Cách AI đang dạy</h5>
        {teachingApproaches.length ? (
          <ul className="student-rag-approaches">
            {teachingApproaches.map((item) => (
              <li key={item.key}>
                <strong>{item.title}</strong>
                <span>{item.description}</span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="student-rag-card__hint">
            AI sẽ chọn cách giảng phù hợp sau khi có thêm kết quả học tập.
          </p>
        )}
        <p className="student-rag-card__hint student-rag-card__hint--footer">
          AI tự chọn cách hỗ trợ sinh viên dựa trên kết quả học tập
          {learningOverview.updatedAt ? ` · Cập nhật lần cuối: ${learningOverview.updatedAt}` : ''}
        </p>
      </section>

      <section className="student-rag-card">
        <h5>Cách giảng hiệu quả với sinh viên này</h5>
        <p className="student-rag-card__hint">
          AI luân phiên thử các cách giảng và đếm số câu “Kiểm tra hiểu” sinh viên trả lời đúng ngay sau mỗi cách.
          {strategyQuery.data?.bestName
            ? ` Hiện ưu tiên: ${strategyQuery.data.bestName}.`
            : ' Chưa đủ 3 câu kiểm tra cho một cách nào để kết luận.'}
        </p>
        {strategyQuery.isPending ? (
          <p className="student-rag-card__hint">Đang tải…</p>
        ) : strategyQuery.isError ? (
          <p className="student-rag-card__hint">Chưa tải được số liệu cách giảng.</p>
        ) : (
          <TeachingStrategyEvidence summary={strategyQuery.data} />
        )}
      </section>

    </div>
  );
}
