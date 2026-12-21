import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { adminUsersApi } from '../../../services/adminUsersApi';
import { getUserFacingError } from '../../../services/apiClient';
import { learningStatisticsApi } from '../../../services/learningStatisticsApi';
import { staffProfileApi } from '../../../services/staffProfileApi';
import { studentProfileApi } from '../../../services/studentProfileApi';
import { STATISTICS_QUERY_ROOT } from '../../learning-statistics/statisticsFormat';
import { ADMIN_STAFF_PROFILES_KEY } from '../../staff/profile/useStaffProfileDetails';
import { ADMIN_STUDENT_PROFILES_KEY } from '../../student/profile/useStudentProfileDetails';

const ALL_TIME = { from: '', to: '' };

/** Query key of one course's statistics with its students (all time, every class); shared with the course drawer. */
export const courseDetailKey = (courseId) => [STATISTICS_QUERY_ROOT, 'course', courseId, '', '', ''];

/** The students of one course with what each did in it; idle while no course is chosen. */
export function useCourseStudents(courseId) {
  return useQuery({
    queryKey: courseDetailKey(courseId),
    queryFn: ({ signal }) => learningStatisticsApi.course(courseId, {}, { signal }),
    enabled: Boolean(courseId),
    staleTime: 60_000,
  });
}
const byId = (rows, key) => new Map((rows || []).map((row) => [row[key], row]));

/**
 * Everything the account page needs: people and the learning counts that go with them.
 * Learning counts come from the statistics API; a failure there only hides the counts.
 */
export function useAdminOverviewData() {
  const students = useQuery({
    queryKey: ADMIN_STUDENT_PROFILES_KEY,
    queryFn: ({ signal }) => studentProfileApi.adminList({ signal }),
    staleTime: 30_000,
  });
  const staff = useQuery({
    queryKey: ADMIN_STAFF_PROFILES_KEY,
    queryFn: ({ signal }) => staffProfileApi.adminList({ signal }),
    staleTime: 30_000,
  });
  const admins = useQuery({
    queryKey: ['admin', 'users', 'overview-admins'],
    queryFn: ({ signal }) => adminUsersApi.getAdminUsers('', 'ADMIN', '', { signal }),
    staleTime: 30_000,
  });
  const studentStats = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'students', ALL_TIME.from, ALL_TIME.to],
    queryFn: ({ signal }) => learningStatisticsApi.students(ALL_TIME, { signal }),
    staleTime: 60_000,
  });
  const teacherStats = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'teachers', ALL_TIME.from, ALL_TIME.to],
    queryFn: ({ signal }) => learningStatisticsApi.teachers(ALL_TIME, { signal }),
    staleTime: 60_000,
  });

  const seniorStats = useQuery({
    queryKey: [STATISTICS_QUERY_ROOT, 'seniors', ALL_TIME.from, ALL_TIME.to],
    queryFn: ({ signal }) => learningStatisticsApi.seniors(ALL_TIME, { signal }),
    staleTime: 60_000,
  });

  return useMemo(() => {
    const studentStatsById = byId(studentStats.data, 'studentId');
    const teacherStatsById = byId(teacherStats.data, 'teacherId');
    const seniorStatsById = byId(seniorStats.data, 'seniorId');
    const staffRows = (staff.data || []).map((row) => {
      const senior = seniorStatsById.get(row.userId);
      return {
        ...row,
        classCount: teacherStatsById.get(row.userId)?.classCount,
        classes: teacherStatsById.get(row.userId)?.classes || [],
        // Reviews decided, knowledge approved or rejected, expert tasks created.
        seniorWork: senior
          ? ['answerReviewsDecided', 'knowledgeApproved', 'knowledgeRejected', 'expertTasksCreated']
            .reduce((sum, key) => sum + Number(senior[key] || 0), 0)
          : undefined,
      };
    });
    return {
      students: {
        rows: (students.data || []).map((row) => ({
          ...row,
          courseCount: studentStatsById.get(row.userId)?.courseCount,
          questionCount: studentStatsById.get(row.userId)?.questionCount,
        })),
        query: students,
      },
      teachers: { rows: staffRows.filter((row) => row.role === 'TEACHER'), query: staff },
      seniors: { rows: staffRows.filter((row) => row.role === 'SENIOR_MENTOR'), query: staff },
      // Admins have no profile record; only the account is shown and managed.
      admins: {
        rows: (admins.data || []).filter((user) => !user.deletedAt).map((user) => ({
          userId: user.id,
          fullName: user.fullName,
          email: user.email,
          role: 'ADMIN',
          active: user.isActive !== false,
          hasProfile: false,
          accountCreatedAt: user.createdAt,
          lastLoginAt: user.lastLoginAt,
        })),
        query: admins,
      },
      statsError: studentStats.error || teacherStats.error || seniorStats.error,
    };
  }, [students, staff, admins, studentStats, teacherStats, seniorStats]);
}

/** Account and profile actions shared by every person drawer and table. */
export function usePersonActions() {
  const queryClient = useQueryClient();
  const [passwordReset, setPasswordReset] = useState(null);
  const [busy, setBusy] = useState('');

  const refresh = () => Promise.all([
    queryClient.invalidateQueries({ queryKey: ADMIN_STUDENT_PROFILES_KEY }),
    queryClient.invalidateQueries({ queryKey: ADMIN_STAFF_PROFILES_KEY }),
    queryClient.invalidateQueries({ queryKey: ['admin', 'users'] }),
  ]);

  const run = async (key, action, success, failure) => {
    setBusy(key);
    try {
      const result = await action();
      if (success) message.success(success);
      await refresh();
      return result;
    } catch (error) {
      message.error(getUserFacingError(error, failure));
      return null;
    } finally {
      setBusy('');
    }
  };

  return {
    busy,
    passwordReset,
    closePasswordReset: () => setPasswordReset(null),
    setActive: (person, active) => run(
      'active',
      () => adminUsersApi.updateAdminUser(person.userId, { isActive: active }),
      active ? 'Đã mở khóa tài khoản.' : 'Đã khóa tài khoản.',
      'Không thể đổi trạng thái tài khoản.',
    ),
    resetPassword: async (person) => {
      const data = await run(
        'password',
        () => adminUsersApi.resetAdminUserPassword(person.userId),
        null,
        'Không thể đặt lại mật khẩu.',
      );
      if (data?.temporaryPassword) setPasswordReset({ user: person, temporaryPassword: data.temporaryPassword });
    },
    removeProfile: (person, isStudent) => run(
      'profile',
      () => (isStudent ? studentProfileApi : staffProfileApi).remove(person.userId),
      'Đã xóa hồ sơ.',
      'Không thể xóa hồ sơ.',
    ),
    removeAccount: (person, reason = '') => run(
      'account',
      () => adminUsersApi.deleteAdminUser(person.userId, reason),
      'Đã xóa tài khoản.',
      'Không thể xóa tài khoản.',
    ),
  };
}
