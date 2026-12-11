/// What became of a course-material answer. The backend sets it where the outcome is decided
/// (the grounding check, the writer's refusal, a failed generation), never from the answer text.
/// Messages saved before it existed have none: callers then keep their previous text checks.
enum AnswerStatus {
  verified,
  partial,
  insufficientMaterial,
  verificationUnavailable,
  generationUnavailable,
}

const partialAnswerNotice =
    'Một số ý không có trong tài liệu môn học nên đã được lược bỏ. '
    'Bạn có thể hỏi giảng viên nếu cần thêm.';

/// The status the API sent, or null when it sent none or a value this app does not know.
AnswerStatus? parseAnswerStatus(Object? value) {
  switch ((value ?? '').toString().trim().toUpperCase()) {
    case 'VERIFIED':
      return AnswerStatus.verified;
    case 'PARTIAL':
      return AnswerStatus.partial;
    case 'INSUFFICIENT_MATERIAL':
      return AnswerStatus.insufficientMaterial;
    case 'VERIFICATION_UNAVAILABLE':
      return AnswerStatus.verificationUnavailable;
    case 'GENERATION_UNAVAILABLE':
      return AnswerStatus.generationUnavailable;
    default:
      return null;
  }
}

/// Whether the course material backs the answer: true or false from the status, null when unknown.
bool? answerHasMaterialSupport(AnswerStatus? status) {
  if (status == null) return null;
  return status == AnswerStatus.verified || status == AnswerStatus.partial;
}
