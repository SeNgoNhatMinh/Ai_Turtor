import { useQuery } from '@tanstack/react-query';
import { announcementsApi } from '../../services/adminManagementApi';
import { MY_ANNOUNCEMENTS_KEY } from '../admin/management/managementQueries';

/** The announcements the signed-in user receives now (shared by the top bar and the bell). */
export function useMyAnnouncements(userId) {
  return useQuery({
    queryKey: [...MY_ANNOUNCEMENTS_KEY, userId || ''],
    queryFn: ({ signal }) => announcementsApi.mine({ signal }),
    enabled: Boolean(userId),
    staleTime: 60_000,
    refetchInterval: 5 * 60_000,
    retry: false,
  });
}
