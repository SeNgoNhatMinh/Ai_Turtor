import { useCallback, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { isQueryLoading, useManualRefresh } from '../../../../app/queryLoading';
import { queryKeys } from '../../../../app/queryKeys';
import { adminAiLogsApi } from '../../../../services/adminAiLogsApi';
import { getUserFacingError } from '../../../../services/apiClient';
import { useRealtimeEvent } from '../../../realtime/realtimeContext';
import { REALTIME_EVENT_TYPES } from '../../../realtime/realtimeEvents';

const EMPTY_LIST = [];

const buildLogFilters = (values = {}) => {
  const range = Array.isArray(values.range) ? values.range : [];
  return {
    studentId: values.studentId || '',
    courseId: values.courseId || '',
    q: values.q || '',
    from: range[0]?.toISOString?.() || '',
    to: range[1]?.toISOString?.() || '',
  };
};

const providerErrorMessage = (reason, fallback) => (
  reason?.status === 401 || reason?.status === 403
    ? 'API quản lý LLM provider chưa chấp nhận quyền Admin hiện tại. Phiên đăng nhập của bạn vẫn được giữ nguyên.'
    : getUserFacingError(reason, fallback)
);

export function useAdminAiLogs(section = 'history') {
  const queryClient = useQueryClient();
  const [filters, setFilters] = useState(() => buildLogFilters());
  const [page, setPage] = useState(0);
  const [pageSize, setPageSize] = useState(20);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [providerNotice, setProviderNotice] = useState('');
  const [providerMutationError, setProviderMutationError] = useState('');

  const logsQuery = useQuery({
    queryKey: queryKeys.adminAiLogs({ ...filters, page, size: pageSize }),
    queryFn: ({ signal }) => adminAiLogsApi.getLogs({ ...filters, page, size: pageSize }, { signal }),
    enabled: section === 'history',
    staleTime: 0,
    refetchInterval: section === 'history' && autoRefresh ? 15_000 : false,
    refetchIntervalInBackground: false,
  });
  const providerConfigsQuery = useQuery({
    queryKey: queryKeys.adminLlmProviders(),
    queryFn: ({ signal }) => adminAiLogsApi.getProviders({ signal }),
    enabled: section === 'providers' || section === 'runtime',
    staleTime: 30_000,
  });
  const providerStatsQuery = useQuery({
    queryKey: queryKeys.adminLlmProviderStats(),
    queryFn: ({ signal }) => adminAiLogsApi.getProviderStats({ signal }),
    enabled: section === 'runtime',
    staleTime: 15_000,
  });

  // A freshly persisted AI answer invalidates every log filter variant so
  // the table updates instantly; the periodic auto-refresh stays as fallback.
  useRealtimeEvent(REALTIME_EVENT_TYPES.aiRequestLog, () => {
    queryClient.invalidateQueries({ queryKey: ['admin', 'ai-logs'] });
  });

  const providerMutation = useMutation({
    mutationFn: ({ action }) => action(),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.adminLlmProviders() }),
        queryClient.invalidateQueries({ queryKey: queryKeys.adminLlmProviderStats() }),
      ]);
    },
  });

  const applyFilters = useCallback(async (values = {}) => {
    const nextFilters = { ...buildLogFilters(values), q: filters.q || '' };
    if (JSON.stringify(nextFilters) === JSON.stringify(filters)) {
      await logsQuery.refetch();
      return;
    }
    setPage(0);
    setFilters(nextFilters);
  }, [filters, logsQuery]);

  const [refreshing, refreshLogs] = useManualRefresh(logsQuery.refetch);

  const refreshAll = useCallback(async () => {
    setProviderMutationError('');
    const emptyFilters = buildLogFilters();
    const tasks = [
      queryClient.invalidateQueries({ queryKey: queryKeys.adminLlmProviders() }),
      queryClient.invalidateQueries({ queryKey: queryKeys.adminLlmProviderStats() }),
    ];
    if (JSON.stringify(filters) === JSON.stringify(emptyFilters)) {
      tasks.push(logsQuery.refetch());
    } else {
      setPage(0);
      setFilters(emptyFilters);
    }
    await Promise.all(tasks);
  }, [filters, logsQuery, queryClient]);

  const runProviderMutation = useCallback(async (mutationKey, action, successMessage) => {
    if (providerMutation.isPending) return false;
    setProviderMutationError('');
    setProviderNotice('');
    try {
      await providerMutation.mutateAsync({ mutationKey, action });
      setProviderNotice(successMessage);
      return true;
    } catch (reason) {
      setProviderMutationError(providerErrorMessage(reason, 'Không thể cập nhật LLM provider.'));
      return false;
    }
  }, [providerMutation]);

  const updateProvider = useCallback((providerId, payload) => runProviderMutation(
    `update:${providerId}`,
    () => adminAiLogsApi.updateProvider(providerId, payload),
    'Đã lưu cấu hình provider và reload runtime chain.',
  ), [runProviderMutation]);

  const setProviderEnabled = useCallback((providerId, enabled) => runProviderMutation(
    `${enabled ? 'enable' : 'disable'}:${providerId}`,
    () => enabled
      ? adminAiLogsApi.enableProvider(providerId)
      : adminAiLogsApi.disableProvider(providerId),
    enabled ? 'Đã bật provider.' : 'Đã tắt provider.',
  ), [runProviderMutation]);

  const deleteProvider = useCallback((providerId) => runProviderMutation(
    `delete:${providerId}`,
    () => adminAiLogsApi.deleteProvider(providerId),
    'Đã xóa provider khỏi runtime chain. Có thể khôi phục khi cần.',
  ), [runProviderMutation]);

  const restoreProvider = useCallback((providerId) => runProviderMutation(
    `restore:${providerId}`,
    () => adminAiLogsApi.restoreProvider(providerId),
    'Đã khôi phục provider và reload runtime chain.',
  ), [runProviderMutation]);

  const reloadProviderChain = useCallback(() => runProviderMutation(
    'reload',
    () => adminAiLogsApi.reloadProviders(),
    'Đã reload LLM provider chain từ cấu hình hiện tại.',
  ), [runProviderMutation]);

  const logsPayload = logsQuery.data || {};
  const logPermissionMessage = logsQuery.error?.status === 401 || logsQuery.error?.status === 403
    ? 'API nhật ký AI chưa chấp nhận quyền Admin hiện tại. Phiên đăng nhập của bạn vẫn được giữ nguyên.'
    : 'Không thể tải nhật ký hỏi đáp AI.';
  const providerQueryError = providerConfigsQuery.error || providerStatsQuery.error;

  return {
    logs: Array.isArray(logsPayload.logs) ? logsPayload.logs : EMPTY_LIST,
    summary: logsPayload.summary || {},
    providerConfigs: providerConfigsQuery.data || EMPTY_LIST,
    providerStats: Array.isArray(providerStatsQuery.data?.providers)
      ? providerStatsQuery.data.providers
      : EMPTY_LIST,
    loading: isQueryLoading(logsQuery),
    refreshing,
    autoRefresh,
    setAutoRefresh,
    providerConfigLoading: isQueryLoading(providerConfigsQuery),
    providerLoading: isQueryLoading(providerStatsQuery),
    providerMutationKey: providerMutation.isPending
      ? providerMutation.variables?.mutationKey || ''
      : '',
    providerError: providerMutationError || (providerQueryError
      ? providerErrorMessage(providerQueryError, 'Không thể tải thông tin LLM provider.')
      : ''),
    providerNotice,
    error: logsQuery.error
      ? (logsQuery.error.status === 401 || logsQuery.error.status === 403
        ? logPermissionMessage
        : getUserFacingError(logsQuery.error, logPermissionMessage))
      : '',
    applyFilters,
    logQuery: filters.q || '',
    searchLogs: (q) => {
      setPage(0);
      setFilters((current) => ({ ...current, q: String(q || '').trim() }));
    },
    logPagination: {
      page: Number(logsPayload.page ?? page),
      pageSize: Number(logsPayload.size || pageSize),
      totalElements: Number(logsPayload.totalElements ?? logsPayload.count ?? 0),
      pageSizeOptions: ['10', '20', '50', '100'],
      onChange: (nextPage, nextSize) => {
        setPage(nextSize === pageSize ? nextPage : 0);
        setPageSize(nextSize);
      },
    },
    refreshAll,
    refreshLogs,
    updateProvider,
    setProviderEnabled,
    deleteProvider,
    restoreProvider,
    reloadProviderChain,
  };
}
