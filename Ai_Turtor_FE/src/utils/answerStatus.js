// The backend sets answerStatus where the outcome is decided (the grounding check, the writer's
// refusal, a failed generation). Messages saved before it existed have none: callers then keep
// their previous text-based checks.

const KNOWN_STATUSES = new Set([
  'VERIFIED',
  'PARTIAL',
  'INCOMPLETE',
  'ROADMAP',
  'INSUFFICIENT_MATERIAL',
  'VERIFICATION_UNAVAILABLE',
  'GENERATION_UNAVAILABLE',
]);

export const PARTIAL_ANSWER_NOTICE = 'Một số ý không có trong tài liệu môn học nên đã được lược bỏ. '
  + 'Bạn có thể hỏi giảng viên nếu cần thêm.';

export const normalizeAnswerStatus = (value) => {
  const status = String(value || '').trim().toUpperCase();
  return KNOWN_STATUSES.has(status) ? status : null;
};

export const isPartialAnswer = (message) => normalizeAnswerStatus(message?.answerStatus) === 'PARTIAL';

/** The busy message was shown because no lesson could be written or checked. */
export const isUnavailableAnswer = (message) => {
  const status = normalizeAnswerStatus(message?.answerStatus);
  return status === 'GENERATION_UNAVAILABLE' || status === 'VERIFICATION_UNAVAILABLE'
    || status === 'INCOMPLETE';
};

/** true or false when the status says whether the material supports the answer; null when unknown. */
export const answerHasMaterialSupport = (message) => {
  const status = normalizeAnswerStatus(message?.answerStatus);
  if (status === 'VERIFIED' || status === 'PARTIAL' || status === 'ROADMAP') return true;
  if (status) return false;
  return null;
};

/** true or false when the status says the material does not cover the question; null when unknown. */
export const reportsInsufficientMaterialStatus = (message) => {
  const status = normalizeAnswerStatus(message?.answerStatus);
  if (!status) return null;
  return status === 'INSUFFICIENT_MATERIAL';
};
