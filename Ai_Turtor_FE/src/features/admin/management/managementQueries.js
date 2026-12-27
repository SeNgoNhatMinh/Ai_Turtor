import { useQuery } from '@tanstack/react-query';
import { teachingLoadApi } from '../../../services/adminManagementApi';

export const SEMESTERS_KEY = ['admin', 'semesters'];
export const TEACHING_LOAD_KEY = ['admin', 'teaching-load'];
export const ALL_CLASSES_KEY = [...TEACHING_LOAD_KEY, 'all-classes'];
export const ANNOUNCEMENTS_KEY = ['admin', 'announcements'];
export const MY_ANNOUNCEMENTS_KEY = ['announcements', 'me'];
export const PASSWORD_RESET_REQUESTS_KEY = ['admin', 'password-reset-requests'];
/** Under the list key, so handling a request refreshes the dashboard notice too. */
export const PASSWORD_RESET_PENDING_KEY = [...PASSWORD_RESET_REQUESTS_KEY, 'pending-count'];
/** Under ['admin', 'users'], so refreshing accounts after a delete refreshes this list too. */
export const DELETED_ACCOUNTS_KEY = ['admin', 'users', 'deleted'];

/** Every class (open or closed) with its term, from the teaching load API. */
export function useAllClasses() {
  return useQuery({
    queryKey: ALL_CLASSES_KEY,
    queryFn: async ({ signal }) => {
      const load = await teachingLoadApi.get({ includeClosed: true }, { signal });
      return [
        ...(load?.teachers || []).flatMap((teacher) => teacher.classes.map((row) => ({ ...row, teacherName: teacher.name }))),
        ...(load?.classesWithoutTeacher || []),
      ].sort((a, b) => `${a.courseId}/${a.classId}`.localeCompare(`${b.courseId}/${b.classId}`));
    },
    staleTime: 30_000,
  });
}
