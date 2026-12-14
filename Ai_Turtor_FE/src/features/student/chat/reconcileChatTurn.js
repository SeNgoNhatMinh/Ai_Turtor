// A conversation refetch can replace the optimistic pending turn before the
// harness response arrives. Reuse the persisted exchange by message IDs.
export function reconcileChatTurn(list, requestId, transform) {
  const items = Array.isArray(list) ? [...list] : [];
  const pendingIndex = items.findIndex((item) => (
    item?.requestId === requestId || item?.clientMessageId === `local-${requestId}`
  ));
  if (pendingIndex >= 0) {
    items[pendingIndex] = transform(items[pendingIndex]);
    return items;
  }

  const finished = transform({});
  const assistantId = finished?.assistantMessageId || finished?.messageId;
  const userId = finished?.userMessageId;
  const savedIndex = items.findIndex((item) => (
    (assistantId && (item?.assistantMessageId === assistantId || item?.id === assistantId))
    || (userId && (item?.userMessageId === userId || item?.id === userId))
  ));
  if (savedIndex >= 0) {
    items[savedIndex] = { ...items[savedIndex], ...finished };
    return items;
  }
  return [...items, finished];
}
