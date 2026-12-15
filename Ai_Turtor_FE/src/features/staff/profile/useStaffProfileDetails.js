import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { queryKeys } from '../../../app/queryKeys';
import { getUserFacingError } from '../../../services/apiClient';
import { profileApi } from '../../../services/profileApi';
import { staffProfileApi } from '../../../services/staffProfileApi';

/** Query key of the admin list of teacher and senior profiles. */
export const ADMIN_STAFF_PROFILES_KEY = ['admin', 'staff-profiles'];

export function useStaffProfileDetails(userId) {
  const queryClient = useQueryClient();
  const resolvedUserId = String(userId || '').trim();
  const detailsKey = queryKeys.staffProfileDetails(resolvedUserId);

  const detailsQuery = useQuery({
    queryKey: detailsKey,
    queryFn: () => staffProfileApi.get(resolvedUserId),
    enabled: Boolean(resolvedUserId),
    staleTime: 60_000,
  });

  // Name, phone and introduction live on the user profile API; everything else goes to the staff profile API.
  // The staff API checks its values and runs first, so a refused form changes nothing.
  const save = useMutation({
    mutationFn: async ({ accountPayload, detailsPayload }) => {
      const details = await staffProfileApi.update(resolvedUserId, detailsPayload);
      const account = await profileApi.update(resolvedUserId, accountPayload);
      return { account, details };
    },
    onSuccess: ({ account, details }) => {
      queryClient.setQueryData(detailsKey, details);
      queryClient.setQueryData(queryKeys.profile(resolvedUserId), (current) => ({ ...(current || {}), ...account }));
      queryClient.invalidateQueries({ queryKey: ADMIN_STAFF_PROFILES_KEY });
      message.success('Đã cập nhật hồ sơ.');
    },
    onError: (error) => message.error(getUserFacingError(error, 'Không thể cập nhật hồ sơ.')),
  });

  return {
    details: detailsQuery.data || null,
    isLoading: detailsQuery.isPending,
    error: detailsQuery.error,
    save,
  };
}
