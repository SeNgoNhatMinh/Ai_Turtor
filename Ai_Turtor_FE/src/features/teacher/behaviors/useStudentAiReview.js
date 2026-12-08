import { useQuery } from '@tanstack/react-query';
import { teacherReviewApi } from '../../../services/teacherReviewApi';

const EMPTY = [];

/**
 * Latest AI review of one student: the class roster row and the review it
 * points to. The drawer's review card and learning overview read the same data.
 */
export function useStudentAiReview(studentId, courseId, classId) {
  const enabled = Boolean(studentId && courseId && classId);
  const reviewsKey = ['teacher', 'adaptive-learning-reviews', courseId, classId];
  const reviewsQuery = useQuery({
    queryKey: reviewsKey,
    queryFn: ({ signal }) => teacherReviewApi.getAdaptiveLearningReviews(courseId, classId, { signal }),
    enabled,
    staleTime: 15_000,
  });
  const rosterQuery = useQuery({
    queryKey: ['teacher', 'adaptive-learning-roster', courseId, classId],
    queryFn: ({ signal }) => teacherReviewApi.getAdaptiveStudentRoster(courseId, classId, { signal }),
    enabled,
    staleTime: 15_000,
  });
  const reviews = reviewsQuery.data ?? EMPTY;
  const rosterRow = (rosterQuery.data ?? EMPTY).find((item) => item.studentId === studentId) || null;
  const review = rosterRow?.latestReviewId
    ? reviews.find((item) => item.id === rosterRow.latestReviewId) || null
    : null;
  return {
    review,
    rosterRow,
    reviewsKey,
    loading: enabled && (reviewsQuery.isPending || rosterQuery.isPending),
    error: reviewsQuery.error || rosterQuery.error,
    refetch: () => { reviewsQuery.refetch(); rosterQuery.refetch(); },
  };
}
