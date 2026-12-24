// Luôn loại bỏ "Nguồn tài liệu đã dùng" và materialId khỏi câu trả lời AI trong chat.

import 'ai_markdown_normalizer.dart';
import 'ai_study_tips.dart';

String sanitizeAiChatContent(String content) {
  return _stripSourceSection(content).trimRight();
}

/// Câu backend trả khi chưa tạo được câu trả lời (StudentFacingMessages
/// GENERATION_BUSY / GENERATION_UNAVAILABLE / RAG_EMPTY / CODE_MENTOR_BUSY).
/// Đây là lỗi tạm thời: chat phải cho học sinh bấm Thử lại.
final _tutorUnavailablePattern = RegExp(
  r'^Tôi (?:chưa soạn xong ý này|chưa giảng được phần này|chưa tổng hợp được câu trả lời|chưa phân tích xong phần này)',
  caseSensitive: false,
);

bool isTutorUnavailableAnswer(String content) {
  final text = sanitizeAiChatContent(content).trim();
  return text.length < 400 && _tutorUnavailablePattern.hasMatch(text);
}

/// Một phản hồi chỉ gồm heading (ví dụ `## Theo tài liệu môn học`) không phải
/// là câu trả lời có thể hiển thị. Dùng guard này trước khi tạo bubble/triggers.
bool hasMeaningfulAiChatContent(String content) {
  final sanitized = sanitizeAiChatContent(content);
  if (sanitized.trim().isEmpty) return false;

  for (final rawLine in sanitized.split('\n')) {
    final line = rawLine.trim();
    if (line.isEmpty || _isHeadingLine(line) || _isDividerLine(line)) continue;
    final visible = line
        .replaceAll(RegExp(r'^[-*+>]\s*'), '')
        .replaceAll(RegExp(r'[`*_~]'), '')
        .trim();
    if (RegExp(r'[\p{L}\p{N}]', unicode: true).hasMatch(visible)) return true;
  }
  return false;
}

/// Markdown hiển thị chat: bỏ nguồn, giữ "Lưu ý..." và biến bullet thành link bấm được.
/// Thứ tự giống FE web: chuẩn hoá cấu trúc markdown trước khi gắn link học.
String prepareAiChatMarkdown(String content) {
  final normalized = normalizeAiMarkdown(sanitizeAiChatContent(content));
  final enhanced = enhanceStudyTips(normalized);
  return splitLongProseParagraphs(enhanced);
}

/// Làm sạch nội dung AI lưu kèm escalation (bỏ text debug n8n/backend).
String sanitizeEscalationAiPreview(String content) {
  final trimmed = sanitizeAiChatContent(content);
  if (trimmed.isEmpty) return trimmed;

  final lower = trimmed.toLowerCase();
  if (lower.contains('ai tutor is not confident') ||
      lower.contains('escalated by n8n') ||
      lower.contains('escalated by') ||
      lower.contains('reason:')) {
    return 'AI Tutor chưa đủ tin cậy để trả lời câu hỏi này. '
        'Bạn có thể trao đổi trực tiếp với giảng viên/mentor bên dưới.';
  }
  return trimmed;
}

String _stripSourceSection(String content) {
  final lines = content.split('\n');
  final kept = <String>[];
  var insideSourceSection = false;

  for (final line in lines) {
    if (_isSourceSectionHeaderLine(line)) {
      insideSourceSection = true;
      continue;
    }
    if (insideSourceSection) {
      // Nguồn theo contract nằm cuối câu trả lời. Tuy nhiên một số model đặt
      // mục này ở giữa; khi gặp heading tiếp theo, giữ lại phần nội dung sau nó.
      if (_isHeadingLine(line)) {
        insideSourceSection = false;
        kept.add(line);
      }
      continue;
    }
    if (_looksLikeMaterialIdLine(_normalizeSourceLine(line)) ||
        _looksLikeRawMaterialId(line.trim())) {
      continue;
    }
    kept.add(line);
  }
  return kept.join('\n').trimRight();
}

bool _isSourceSectionHeaderLine(String line) {
  final lower = line.toLowerCase().trim();
  if (lower.contains('nguồn tài liệu') ||
      lower.contains('source material') ||
      lower.contains('sources used') ||
      lower.contains('tài liệu đã dùng')) {
    return true;
  }
  final normalized = _normalizeSourceLine(line);
  return normalized.contains('nguon tai lieu da dung') ||
      normalized.contains('nguon tai lieu') ||
      normalized.contains('source material');
}

String _normalizeSourceLine(String line) {
  return line
      .toLowerCase()
      .replaceAll(RegExp(r'[^\p{L}\p{N}\s]', unicode: true), ' ')
      .replaceAll(RegExp(r'\s+'), ' ')
      .trim();
}

bool _looksLikeRawMaterialId(String line) {
  if (line.isEmpty) return false;
  final stripped = line.replaceFirst(RegExp(r'^[-*•#>\s]+'), '').trim();
  return RegExp(r'^[a-f0-9]{24}$', caseSensitive: false).hasMatch(stripped);
}

bool _looksLikeMaterialIdLine(String normalized) {
  return normalized.startsWith('materialid') ||
      normalized.contains(' materialid ');
}

const _longProseMinChars = 520;
const _longProseMinSentences = 4;
const _longProseTargetChars = 430;

final _sentenceBreak = RegExp(
  '[^.!?。！？]+[.!?。！？]+(?:["”\'\\)]+)?|[^.!?。！？]+\$',
  unicode: true,
);

/// Tách đoạn văn dài giống FE web `splitLongProseParagraphs`.
String splitLongProseParagraphs(String text) {
  if (text.trim().isEmpty) return text;
  return text.split(RegExp(r'\n{2,}')).map(_splitPlainProseBlock).join('\n\n');
}

String _splitPlainProseBlock(String block) {
  if (!_isPlainProseBlock(block)) return block;
  final sentences = _splitSentences(block);
  if (sentences.length < _longProseMinSentences) return block;

  final paragraphs = <String>[];
  var current = '';
  for (final sentence in sentences) {
    final next = current.isEmpty ? sentence : '$current $sentence';
    if (current.isNotEmpty && next.length > _longProseTargetChars) {
      paragraphs.add(current);
      current = sentence;
    } else {
      current = next;
    }
  }
  if (current.isNotEmpty) paragraphs.add(current);
  return paragraphs.length > 1 ? paragraphs.join('\n\n') : block;
}

List<String> _splitSentences(String text) {
  return _sentenceBreak
      .allMatches(text.replaceAll(RegExp(r'\s+'), ' ').trim())
      .map((match) => match[0]!.trim())
      .where((sentence) => sentence.isNotEmpty)
      .toList();
}

bool _isPlainProseBlock(String block) {
  final trimmed = block.trim();
  if (trimmed.length < _longProseMinChars) return false;
  if (RegExp(r'\[[^\]]+\]\([^)]+\)').hasMatch(trimmed)) return false;

  return trimmed.split('\n').every((line) {
    final value = line.trim();
    return value.isNotEmpty &&
        !_isHeadingLine(value) &&
        !_isListLine(value) &&
        !_isTableLine(value) &&
        !_isFenceLine(value) &&
        !value.startsWith('>') &&
        !_isSourceSectionHeaderLine(value);
  });
}

bool _isHeadingLine(String line) => RegExp(r'^#{1,6}\s+').hasMatch(line.trim());

bool _isDividerLine(String line) =>
    RegExp(r'^\s*(?:-{3,}|_{3,}|\*{3,})\s*$').hasMatch(line);

bool _isListLine(String line) =>
    RegExp(r'^\s*(?:[-*+]\s+|\d+[.)]\s+)').hasMatch(line);

bool _isTableLine(String line) {
  final trimmed = line.trim();
  if (!trimmed.contains('|')) return false;
  final cells = trimmed
      .replaceFirst(RegExp(r'^\|'), '')
      .replaceFirst(RegExp(r'\|$'), '')
      .split('|')
      .map((cell) => cell.trim())
      .toList();
  return cells.length >= 2;
}

bool _isFenceLine(String line) => RegExp(r'^\s*(```|~~~)').hasMatch(line);
