import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { queryKeys } from '../../../app/queryKeys';
import { getUserFacingError } from '../../../services/apiClient';
import { profileApi } from '../../../services/profileApi';
import { studentProfileApi } from '../../../services/studentProfileApi';
import { STATISTICS_QUERY_ROOT } from '../../learning-statistics/statisticsFormat';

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
  // everything else, with the MSSV and email an admin may change, goes to the student profile API.
  // The student profile goes first: a refused MSSV or email then saves nothing.
  const save = useMutation({
    mutationFn: async ({ accountPayload, detailsPayload }) => {
      const details = await studentProfileApi.update(resolvedUserId, detailsPayload);
      const account = accountPayload ? await profileApi.update(resolvedUserId, accountPayload) : null;
      return { account, details };
    },
    onSuccess: ({ account, details }) => {
      queryClient.setQueryData(detailsKey, details);
      queryClient.setQueryData(queryKeys.profile(resolvedUserId), (current) => (current || account ? {
        ...(current || {}),
        ...(account || {}),
        ...(details?.email ? { email: details.email } : {}),
      } : current));
      queryClient.invalidateQueries({ queryKey: ADMIN_STUDENT_PROFILES_KEY });
      queryClient.invalidateQueries({ queryKey: [STATISTICS_QUERY_ROOT] });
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
