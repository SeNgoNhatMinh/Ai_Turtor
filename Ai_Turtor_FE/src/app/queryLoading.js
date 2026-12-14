import { useCallback, useState } from 'react';

/**
 * True only while a query has nothing current to show: the first load of its key, or a new key
 * still showing the previous key's data as a placeholder. A background refetch (polling, a
 * realtime event, a reconnect) keeps the content on screen; swapping it for a skeleton or a
 * spinner made open drawers, modals and tables flash on every refresh.
 */
export function isQueryLoading(query) {
  return Boolean(query && (query.isPending || (query.isFetching && query.isPlaceholderData)));
}

/**
 * A refresh button's own busy state: on while the refresh the user asked for runs, and not
 * during background refetches, so the button does not blink with every poll.
 */
export function useManualRefresh(refetch) {
  const [refreshing, setRefreshing] = useState(false);
  // Takes no arguments, so it can be passed straight to onClick.
  const refresh = useCallback(async () => {
    setRefreshing(true);
    try {
      return await refetch?.();
    } finally {
      setRefreshing(false);
    }
  }, [refetch]);
  return [refreshing, refresh];
}
