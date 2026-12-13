export const CACHE_REVIEW_STATUS = {
  ACTIVE: { label: 'Cache tự động', color: 'default' },
  SENIOR_APPROVED: { label: 'Senior đã duyệt', color: 'blue' },
  SENIOR_CORRECTED: { label: 'Senior đã sửa', color: 'purple' },
  DISABLED: { label: 'Đã tắt', color: 'error' },
};

export const CACHE_HIT_LABELS = {
  EXACT: 'Khớp chính xác',
  SEMANTIC_EARLY: 'Semantic sớm',
  SEMANTIC_VERIFIED: 'Semantic đối chiếu nguồn',
};

export function cacheApprovalLabel(entry) {
  if (entry.reviewStatus === 'DISABLED') return 'Bật và duyệt';
  if (entry.materialChangedAt) return 'Duyệt lại';
  return entry.reviewStatus === 'SENIOR_APPROVED' ? null : 'Duyệt';
}

/** Material changed after the answer was saved: it is no longer reused until someone reviews it. */
export function needsReReview(entry) {
  return Boolean(entry?.materialChangedAt) && entry.reviewStatus !== 'DISABLED';
}

export const CACHE_STATUS_FILTERS = [
  { value: '', label: 'Tất cả', matches: () => true },
  { value: 'REVIEW_NEEDED', label: 'Cần duyệt lại', matches: needsReReview },
  ...Object.entries(CACHE_REVIEW_STATUS).map(([value, { label }]) => ({
    value,
    label,
    matches: (entry) => entry.reviewStatus === value,
  })),
];
