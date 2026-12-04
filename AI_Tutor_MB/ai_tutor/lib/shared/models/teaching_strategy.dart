/// Cách giảng AI dùng cho một câu trả lời (gửi kèm mỗi tin nhắn AI).
class TeachingStrategyInfo {
  const TeachingStrategyInfo({
    required this.code,
    required this.name,
    this.reason = '',
    this.exploring = false,
  });

  /// Chip cho câu trả lời chưa áp dụng cách giảng nào.
  static const pending = TeachingStrategyInfo(
    code: '',
    name: 'Chưa áp dụng',
    reason:
        'Câu này AI chưa áp dụng cách giảng riêng (ví dụ lời chào, lộ trình '
        'học, câu hỏi cần giảng viên, hoặc AI chưa đủ dữ liệu để chọn). Trả lời '
        'câu “Kiểm tra hiểu” để AI chọn cách giảng hợp với bạn.',
  );

  final String code;
  final String name;
  final String reason;

  bool get isPending => code.isEmpty;

  /// `true` khi AI còn đang áp dụng để lấy thêm kết quả kiểm tra;
  /// `false` khi cách này đã được chứng minh hợp với sinh viên.
  final bool exploring;

  /// Đọc các trường phẳng `teachingStrategy*` của tin nhắn hoặc câu trả lời.
  static TeachingStrategyInfo? fromMessageJson(Map<String, dynamic> json) {
    final metadata = json['metadata'] is Map
        ? Map<String, dynamic>.from(json['metadata'] as Map)
        : const <String, dynamic>{};
    dynamic read(String key) => json[key] ?? metadata[key];

    final code = read('teachingStrategy')?.toString().trim() ?? '';
    if (code.isEmpty) return null;
    final name = read('teachingStrategyName')?.toString().trim() ?? '';
    final exploring = read('teachingStrategyExploring');
    return TeachingStrategyInfo(
      code: code,
      name: name.isEmpty ? code : name,
      reason: read('teachingStrategyReason')?.toString().trim() ?? '',
      exploring: exploring == true || exploring?.toString() == 'true',
    );
  }
}

/// Kết quả của một cách giảng với một sinh viên trong một môn.
class TeachingStrategyEvidenceRow {
  const TeachingStrategyEvidenceRow({
    required this.code,
    required this.name,
    this.uses = 0,
    this.checks = 0,
    this.correct = 0,
    this.successPercent,
    this.best = false,
  });

  final String code;
  final String name;
  final int uses;
  final int checks;
  final int correct;
  final int? successPercent;
  final bool best;

  factory TeachingStrategyEvidenceRow.fromJson(Map<String, dynamic> json) {
    int readInt(String key) => (json[key] as num?)?.toInt() ?? 0;
    final code = json['code']?.toString() ?? '';
    return TeachingStrategyEvidenceRow(
      code: code,
      name: json['name']?.toString() ?? code,
      uses: readInt('uses'),
      checks: readInt('checks'),
      correct: readInt('correct'),
      successPercent: (json['successPercent'] as num?)?.toInt(),
      best: json['best'] == true,
    );
  }

  /// Web `isProvenBest`: "hợp nhất" also needs a passing record; older
  /// backends marked the only strategy with checks as best even at 0%.
  bool get provenBest => best && checks > 0 && (successPercent ?? 0) >= 50;

  /// Cùng cách ghi với web: đã có kết quả, đã dùng nhưng chờ kiểm tra, hoặc chưa dùng.
  String get valueLabel {
    if (checks > 0) return '$correct/$checks đúng';
    if (uses > 0) return 'Đã dùng $uses lần · chờ kiểm tra';
    return 'Chưa dùng';
  }
}

class TeachingStrategySummary {
  const TeachingStrategySummary({
    this.strategies = const [],
    this.totalChecks = 0,
  });

  final List<TeachingStrategyEvidenceRow> strategies;

  /// Số câu "Kiểm tra hiểu" đã chấm trong môn (web `totalChecks`).
  final int totalChecks;

  /// Đã áp dụng ít nhất một cách nhưng chưa có câu "Kiểm tra hiểu" nào được trả lời.
  bool get awaitingCheck =>
      strategies.any((row) => row.uses > 0) &&
      strategies.every((row) => row.checks == 0);

  factory TeachingStrategySummary.fromJson(Map<String, dynamic>? json) {
    final raw = json?['strategies'];
    if (raw is! List) return const TeachingStrategySummary();
    return TeachingStrategySummary(
      totalChecks: (json?['totalChecks'] as num?)?.toInt() ?? 0,
      strategies: raw
          .whereType<Map>()
          .map(
            (row) => TeachingStrategyEvidenceRow.fromJson(
              Map<String, dynamic>.from(row),
            ),
          )
          .toList(),
    );
  }
}
