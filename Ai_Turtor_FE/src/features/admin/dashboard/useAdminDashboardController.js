import { useCallback, useEffect } from 'react';
import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../../app/queryKeys';
import { diagnosticsApi } from '../../../services/diagnosticsApi';
import { adminAcademicApi } from '../../../services/adminAcademicApi';
import { getUserFacingError } from '../../../services/apiClient';
import { useRealtimeEvent, useRealtimeReconnect } from '../../realtime/realtimeContext';
import { REALTIME_EVENT_TYPES } from '../../realtime/realtimeEvents';

const isCount = (value) => value !== null && value !== undefined && value !== '' && Number.isFinite(Number(value));

/**
 * The course count the "Môn học" card reads as `courses`. The server sends it; older
 * servers sent it under academic.courses or not at all, and only then is the course
 * list loaded to count it. 0 is a real count, not a missing one.
 */
export async function normalizeAdminStats(stats, loadCourses) {
  const base = stats && typeof stats === 'object' ? stats : {};
  if (isCount(base.courses)) return { ...base, courses: Number(base.courses) };
  if (isCount(base.academic?.courses)) return { ...base, courses: Number(base.academic.courses) };
  const courses = await loadCourses();
  return { ...base, courses: Array.isArray(courses) ? courses.length : 0 };
}

export function useAdminDashboardController({ triggerToast }) {
  const statsQuery = useQuery({
    queryKey: queryKeys.adminDashboardStats(),
    queryFn: async ({ signal }) => {
      const stats = await diagnosticsApi.getAdminStats({ signal });
      return normalizeAdminStats(stats, () => adminAcademicApi.getCourses({ signal }));
    },
    staleTime: 30_000,
  });

  useEffect(() => {
    if (!statsQuery.error) return;
    triggerToast?.(getUserFacingError(statsQuery.error, 'Không thể tải số liệu tổng quan.'), 'error');
  }, [statsQuery.error, triggerToast]);

  const loadAdminStats = useCallback(() => statsQuery.refetch(), [statsQuery]);

  useRealtimeEvent([
    ...REALTIME_EVENT_TYPES.adminUser,
    ...REALTIME_EVENT_TYPES.academicEntity,
    ...REALTIME_EVENT_TYPES.material,
  ], loadAdminStats);
  useRealtimeReconnect(loadAdminStats);

  return {
    adminStats: statsQuery.data || {},
    statsReady: Boolean(statsQuery.data),
    statsLoading: statsQuery.isPending || statsQuery.isFetching,
    statsError: statsQuery.error,
    loadAdminStats,
  };
}
