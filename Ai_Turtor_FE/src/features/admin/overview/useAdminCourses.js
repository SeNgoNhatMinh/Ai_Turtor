import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../../app/queryKeys';
import { adminAcademicApi } from '../../../services/adminAcademicApi';
import { learningStatisticsApi } from '../../../services/learningStatisticsApi';
import { STATISTICS_QUERY_ROOT } from '../../learning-statistics/statisticsFormat';

const ALL_TIME = { from: '', to: '' };

/**
 * Courses as stored (with who created and last saved them) plus their all-time learning counts
 * and AI answer rate. A statistics failure only leaves the count columns empty.
 */
export function useAdminCourses() {
  const courses = useQuery({
    queryKey: queryKeys.adminCourses(),
    queryFn: ({ signal }) => adminAcademicApi.getCourses({ signal }),
    staleTime: 60_000,
  });
  const courseStats = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'courses', ALL_TIME.from, ALL_TIME.to],
    queryFn: ({ signal }) => learningStatisticsApi.courses(ALL_TIME, { signal }),
    staleTime: 60_000,
  });
  const overview = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'overview', ALL_TIME.from, ALL_TIME.to],
    queryFn: ({ signal }) => learningStatisticsApi.overview(ALL_TIME, { signal }),
    staleTime: 60_000,
  });

  return useMemo(() => {
    const statsById = new Map((courseStats.data || []).map((row) => [row.courseId, row]));
    const rows = (courses.data || []).map((course) => {
      const stats = statsById.get(course.courseId);
      return {
        ...course,
        classCount: stats?.classCount,
        studentCount: stats?.totals?.studentCount,
        askedStudentCount: stats?.totals?.askedStudentCount,
        questionCount: stats?.totals?.questionCount,
        aiRequestCount: stats?.ai?.requestCount,
        aiAnsweredCount: stats?.ai?.answeredCount,
        aiCompletionRate: stats?.ai?.completionRate ?? null,
      };
    });
    return {
      rows,
      query: courses,
      overview: overview.data || null,
      statsError: courseStats.error || overview.error,
    };
  }, [courses, courseStats, overview]);
}

/** Keys added by useAdminCourses; they are not part of the stored course and are never sent back. */
export const COURSE_COUNT_KEYS = [
  'classCount', 'studentCount', 'askedStudentCount', 'questionCount',
  'aiRequestCount', 'aiAnsweredCount', 'aiCompletionRate',
];
