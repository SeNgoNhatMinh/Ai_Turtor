import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { queryKeys } from '../../../app/queryKeys';
import { getUserFacingError } from '../../../services/apiClient';
import { profileApi } from '../../../services/profileApi';
import { studentProfileApi } from '../../../services/studentProfileApi';

/** Query key of the admin list of student profiles. */
export const ADMIN_STUDENT_PROFILES_KEY = ['admin', 'student-profiles'];

export function useStudentProfileDetails(userId) {
  const queryClient = useQueryClient();
  const resolvedUserId = String(userId || '').trim();
  const detailsKey = queryKeys.studentProfileDetails(resolvedUserId);

  const detailsQuery = useQuery({
    queryKey: detailsKey,
    queryFn: () => studentProfileApi.get(resolvedUserId),
    enabled: Boolean(resolvedUserId),
    staleTime: 60_000,
  });

  // Account fields (name, phone, address, city) live on the user profile API;
  // everything else goes to the student profile API.
  const save = useMutation({
    mutationFn: async ({ accountPayload, detailsPayload }) => {
      const account = accountPayload ? await profileApi.update(resolvedUserId, accountPayload) : null;
      const details = await studentProfileApi.update(resolvedUserId, detailsPayload);
      return { account, details };
    },
    onSuccess: ({ account, details }) => {
      queryClient.setQueryData(detailsKey, details);
      if (account) {
        queryClient.setQueryData(queryKeys.profile(resolvedUserId), (current) => ({ ...(current || {}), ...account }));
      }
      queryClient.invalidateQueries({ queryKey: ADMIN_STUDENT_PROFILES_KEY });
      message.success('Đã cập nhật hồ sơ sinh viên.');
    },
    onError: (error) => message.error(getUserFacingError(error, 'Không thể cập nhật hồ sơ sinh viên.')),
  });

  return {
    details: detailsQuery.data || null,
    isLoading: detailsQuery.isPending,
    error: detailsQuery.error,
    save,
  };
}
