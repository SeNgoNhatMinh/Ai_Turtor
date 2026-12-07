const USER_ID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * updatedBy is the admin's user id (a UUID). Show a short, readable label;
 * the full value stays available in the cell tooltip.
 */
export function formatProviderUpdatedBy(updatedBy) {
  const value = String(updatedBy || '').trim();
  if (!value) return 'Admin';
  return USER_ID_PATTERN.test(value) ? `Admin #${value.slice(0, 8)}` : value;
}
