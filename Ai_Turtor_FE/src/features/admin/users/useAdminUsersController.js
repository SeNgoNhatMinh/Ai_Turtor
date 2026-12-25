import { useCallback, useEffect, useMemo, useState } from 'react';
import { useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { queryKeys } from '../../../app/queryKeys';
import { adminUsersApi } from '../../../services/adminUsersApi';
import { getUserFacingError } from '../../../services/apiClient';
import { ACCOUNT_ROLES } from '../../../constants/roles';
import { useDebouncedValue } from '../../../hooks/useDebouncedValue';
import { useRealtimeEvent, useRealtimeReconnect } from '../../realtime/realtimeContext';
import { REALTIME_EVENT_TYPES } from '../../realtime/realtimeEvents';
import { sortSupportRequestsNewestFirst } from '../../../utils/supportRequestOrder';

const EMPTY_LIST = [];
const ACCOUNT_ROLE_ORDER = [
  ACCOUNT_ROLES.STUDENT,
  ACCOUNT_ROLES.TEACHER,
  ACCOUNT_ROLES.SENIOR_MENTOR,
  ACCOUNT_ROLES.ADMIN,
];

/**
 * Data for one section of the accounts page. Each section loads only what it shows:
 * account lists and role counts for the four role tabs, mentor profiles (with the
 * staff accounts that tell their role) for "mentors", support requests for
 * "escalations". A section of null loads everything, as before.
 */
export function useAdminUsersController({
  triggerToast,
  handleAdminImport,
  initialRole = ACCOUNT_ROLES.STUDENT,
  section = null,
}) {
  const showsAccounts = section === null || !['mentors', 'escalations'].includes(section);
  const showsMentors = section === null || section === 'mentors';
  const showsEscalations = section === null || section === 'escalations';
  const queryClient = useQueryClient();
  const [userSearchQ, setUserSearchQ] = useState('');
  const [userFilterRole, setUserFilterRole] = useState(initialRole);
  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(20);
  const debouncedSearch = useDebouncedValue(userSearchQ, 300);
  const [editUser, setEditUser] = useState(null);
  // { user, temporaryPassword } after an admin reset, shown once in a dialog.
  const [passwordReset, setPasswordReset] = useState(null);
  const [updatingTeacherRoleId, setUpdatingTeacherRoleId] = useState('');
  const [adminImportLog, setAdminImportLog] = useState(null);

  const usersQuery = useQuery({
    queryKey: queryKeys.adminUsers({
      search: debouncedSearch.trim(),
      role: userFilterRole,
      page,
      size: pageSize,
    }),
    queryFn: ({ signal }) => adminUsersApi.getAdminUsers(
      debouncedSearch.trim(),
      userFilterRole,
      '',
      { signal, page, size: pageSize },
    ),
    // The support tab matches requests to the loaded accounts for search.
    enabled: showsAccounts || showsEscalations,
    staleTime: 30_000,
  });
  const mentorsQuery = useQuery({
    queryKey: queryKeys.adminMentors(),
    queryFn: ({ signal }) => adminUsersApi.getAdminMentors('', { signal }),
    enabled: showsMentors,
    staleTime: 60_000,
  });
  const escalationsQuery = useQuery({
    queryKey: queryKeys.adminEscalations(),
    queryFn: ({ signal }) => adminUsersApi.getAdminEscalations('', { signal }),
    enabled: showsEscalations,
    staleTime: 15_000,
  });

  const roleCountQueries = useQueries({
    queries: ACCOUNT_ROLE_ORDER.map((role) => ({
      queryKey: queryKeys.adminUsers({
        search: debouncedSearch.trim(),
        role,
        page: 0,
        size: 1,
      }),
      queryFn: ({ signal }) => adminUsersApi.getAdminUsers(
        debouncedSearch.trim(),
        role,
        '',
        { signal, page: 0, size: 1 },
      ),
      enabled: showsAccounts && role !== userFilterRole,
      staleTime: 30_000,
    })),
  });
  const staffAccountsQuery = useQuery({
    queryKey: ['admin', 'users', 'staff-roles'],
    queryFn: async ({ signal }) => {
      const [teachers, seniors] = await Promise.all([
        adminUsersApi.getAdminUsers('', ACCOUNT_ROLES.TEACHER, '', { signal }),
        adminUsersApi.getAdminUsers('', ACCOUNT_ROLES.SENIOR_MENTOR, '', { signal }),
      ]);
      return [...teachers, ...seniors];
    },
    enabled: showsMentors,
    staleTime: 30_000,
  });

  const usersPage = usersQuery.data || { users: EMPTY_LIST, totalElements: 0, page: 0, size: pageSize };
  const usersList = usersPage.users || EMPTY_LIST;
  const roleTotals = Object.fromEntries(ACCOUNT_ROLE_ORDER.map((role, index) => [
    role,
    role === userFilterRole
      ? Number(usersPage.totalElements || 0)
      : Number(roleCountQueries[index]?.data?.totalElements || 0),
  ]));
  const accountTotal = Object.values(roleTotals).reduce((sum, count) => sum + count, 0);
  const mentorsList = mentorsQuery.data || EMPTY_LIST;
  const escalationsList = useMemo(
    () => sortSupportRequestsNewestFirst(escalationsQuery.data || EMPTY_LIST),
    [escalationsQuery.data],
  );

  useEffect(() => {
    const error = usersQuery.error || mentorsQuery.error || escalationsQuery.error;
    if (!error) return;
    triggerToast(getUserFacingError(error, 'Không thể tải đầy đủ dữ liệu quản trị tài khoản.'), 'error');
  }, [escalationsQuery.error, mentorsQuery.error, triggerToast, usersQuery.error]);

  const loadUsers = useCallback(async () => {
    await usersQuery.refetch();
  }, [usersQuery]);

  const loadMentors = useCallback(() => mentorsQuery.refetch(), [mentorsQuery]);
  const loadEscalations = useCallback(() => escalationsQuery.refetch(), [escalationsQuery]);

  const deleteUser = async (userId) => {
    try {
      await adminUsersApi.deleteAdminUser(userId);
      const deletedUser = usersList.find((user) => String(user.id) === String(userId));
      const deletedEmail = String(deletedUser?.email || '').trim().toLowerCase();
      queryClient.setQueriesData({ queryKey: ['admin', 'users'] }, (current) => {
        if (!current || !Array.isArray(current.users)) return current;
        const nextUsers = current.users.filter((user) => String(user.id) !== String(userId));
        if (nextUsers.length === current.users.length) return current;
        return {
          ...current,
          users: nextUsers,
          totalElements: Math.max(0, Number(current.totalElements || 0) - 1),
        };
      });
      queryClient.setQueryData(['admin', 'users', 'staff-roles'], (current) => (
        Array.isArray(current)
          ? current.filter((user) => String(user.id) !== String(userId))
          : current
      ));
      queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
      queryClient.setQueryData(queryKeys.adminMentors(), (current) => (
        Array.isArray(current)
          ? current.filter((mentor) => (
            String(mentor.id) !== String(userId)
            && (!deletedEmail || String(mentor.email || '').trim().toLowerCase() !== deletedEmail)
          ))
          : current
      ));
      triggerToast('Đã xóa tài khoản.');
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể xóa tài khoản.'), 'error');
    }
  };

  const resetPassword = async (user) => {
    try {
      const data = await adminUsersApi.resetAdminUserPassword(user.id);
      if (!data?.temporaryPassword) throw new Error('Máy chủ không trả về mật khẩu tạm.');
      setPasswordReset({ user, temporaryPassword: data.temporaryPassword });
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể đặt lại mật khẩu.'), 'error');
    }
  };

  const updateUser = async (values) => {
    if (!editUser?.id) return false;
    try {
      await adminUsersApi.updateAdminUser(editUser.id, values);
      setEditUser(null);
      await queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
      triggerToast('Đã cập nhật tài khoản.');
      return true;
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể cập nhật tài khoản.'), 'error');
      return false;
    }
  };

  const deleteMentor = async (mentorId) => {
    try {
      await adminUsersApi.deleteAdminMentor(mentorId);
      queryClient.setQueryData(queryKeys.adminMentors(), (current) => (
        Array.isArray(current) ? current.filter((mentor) => mentor.id !== mentorId) : current
      ));
      triggerToast('Đã xóa giảng viên khỏi danh sách nhận hỗ trợ.');
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể xóa hồ sơ giảng viên.'), 'error');
    }
  };

  const toggleMentor = async (mentorId, field, value) => {
    try {
      await adminUsersApi.updateAdminMentor(mentorId, { [field]: value });
      queryClient.setQueryData(queryKeys.adminMentors(), (current) => (
        Array.isArray(current)
          ? current.map((mentor) => (mentor.id === mentorId ? { ...mentor, [field]: value } : mentor))
          : current
      ));
      triggerToast('Đã cập nhật trạng thái giảng viên.');
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể cập nhật trạng thái giảng viên.'), 'error');
    }
  };

  const getMentorAccountRole = useCallback((mentor) => {
    const mentorEmail = String(mentor.email || '').trim().toLowerCase();
    const staffAccounts = staffAccountsQuery.data || EMPTY_LIST;
    const account = staffAccounts.find((user) => (
      user.id === mentor.id
      || (mentorEmail && String(user.email || '').trim().toLowerCase() === mentorEmail)
    ));
    const role = mentor.role || account?.role;
    return role === ACCOUNT_ROLES.SENIOR_MENTOR
      ? ACCOUNT_ROLES.SENIOR_MENTOR
      : ACCOUNT_ROLES.TEACHER;
  }, [staffAccountsQuery.data]);

  const changeTeacherRole = async (mentor, nextRole) => {
    if (!mentor?.id || updatingTeacherRoleId) return;
    setUpdatingTeacherRoleId(mentor.id);
    try {
      const response = await adminUsersApi.updateTeacherRole(mentor.id, nextRole);
      const resolvedRole = response?.role || nextRole;
      queryClient.setQueryData(queryKeys.adminMentors(), (current) => (
        Array.isArray(current)
          ? current.map((item) => (item.id === mentor.id ? { ...item, role: resolvedRole } : item))
          : current
      ));
      queryClient.setQueryData(['admin', 'users', 'staff-roles'], (current) => (
        Array.isArray(current)
          ? current.map((user) => (
            user.id === mentor.id
            || String(user.email || '').toLowerCase() === String(mentor.email || '').toLowerCase()
              ? { ...user, role: resolvedRole }
              : user
          ))
          : current
      ));
      await queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
      triggerToast(response?.message || 'Đã cập nhật vai trò. Giảng viên cần đăng nhập lại.');
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không thể cập nhật vai trò giảng viên.'), 'error');
    } finally {
      setUpdatingTeacherRoleId('');
    }
  };

  const deleteEscalation = async (escalationId) => {
    try {
      await adminUsersApi.deleteAdminEscalation(escalationId);
      queryClient.setQueryData(queryKeys.adminEscalations(), (current) => (
        Array.isArray(current) ? current.filter((item) => item.id !== escalationId) : current
      ));
      triggerToast('Đã lưu trữ yêu cầu hỗ trợ.');
    } catch (error) {
      triggerToast(getUserFacingError(error, 'Không lưu trữ được yêu cầu hỗ trợ.'), 'error');
    }
  };

  const invalidateAllUsers = useCallback(() => {
    loadUsers();
    loadMentors();
    loadEscalations();
  }, [loadEscalations, loadMentors, loadUsers]);

  useRealtimeEvent(REALTIME_EVENT_TYPES.adminUser, invalidateAllUsers);
  useRealtimeEvent(REALTIME_EVENT_TYPES.supportEscalation, loadEscalations);
  useRealtimeReconnect(invalidateAllUsers);

  const importMentors = (file) => {
    Promise.resolve(handleAdminImport?.(file))
      .then(async (result) => {
        setAdminImportLog(result);
        await Promise.all([
          queryClient.invalidateQueries({ queryKey: queryKeys.adminMentors() }),
          queryClient.invalidateQueries({ queryKey: ['admin', 'users'] }),
        ]);
      })
      .catch((error) => triggerToast(getUserFacingError(error, 'Không thể import giảng viên.'), 'error'));
    return false;
  };

  return {
    users: {
      list: usersList,
      loading: usersQuery.isPending || usersQuery.isFetching,
      error: usersQuery.error,
      search: userSearchQ,
      role: userFilterRole,
      page,
      pageSize,
      total: Number(usersPage.totalElements || 0),
      accountTotal,
      roleTotals,
      setPage: (nextPage, nextSize) => {
        setPage(nextSize === pageSize ? nextPage : 0);
        if (nextSize) setPageSize(nextSize);
      },
      editUser,
      setSearch: (value) => {
        setUserSearchQ(value);
        setPage(0);
      },
      setRole: (value) => {
        setUserFilterRole(value);
        setPage(0);
      },
      openEdit: setEditUser,
      closeEdit: () => setEditUser(null),
      reload: loadUsers,
      update: updateUser,
      remove: deleteUser,
      passwordReset,
      resetPassword,
      closePasswordReset: () => setPasswordReset(null),
    },
    mentors: {
      list: mentorsList,
      loading: mentorsQuery.isPending || mentorsQuery.isFetching,
      error: mentorsQuery.error,
      importLog: adminImportLog,
      updatingRoleId: updatingTeacherRoleId,
      reload: loadMentors,
      remove: deleteMentor,
      toggle: toggleMentor,
      getRole: getMentorAccountRole,
      changeRole: changeTeacherRole,
      importFile: importMentors,
    },
    escalations: {
      list: escalationsList,
      loading: escalationsQuery.isPending || escalationsQuery.isFetching,
      error: escalationsQuery.error,
      reload: loadEscalations,
      remove: deleteEscalation,
    },
  };
}
