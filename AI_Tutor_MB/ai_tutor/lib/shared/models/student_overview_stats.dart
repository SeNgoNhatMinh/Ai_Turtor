/// Số liệu tổng quan của sinh viên — cùng API `overview-stats` với trang
/// Tổng quan trên web (thẻ số, chuỗi học, biểu đồ 7 ngày).
class StudentOverviewStats {
  const StudentOverviewStats({
    required this.summary,
    required this.week,
    this.courseStreaks = const {},
  });

  final OverviewSummary summary;
  final List<OverviewDay> week;

  /// Chuỗi ngày học theo môn, khóa là mã môn viết hoa (như web).
  final Map<String, int> courseStreaks;

  /// Chuỗi ngày học của một môn; 0 khi môn chưa có hoạt động.
  int streakForCourse(String courseIdOrCode) =>
      courseStreaks[courseIdOrCode.trim().toUpperCase()] ?? 0;

  factory StudentOverviewStats.fromJson(Map<String, dynamic> json) {
    final summary = json['summary'];
    final week = json['week'];
    final courses = json['courses'];
    final courseStreaks = <String, int>{};
    if (courses is List) {
      for (final item in courses.whereType<Map>()) {
        final id = (item['courseId'] ?? '').toString().trim().toUpperCase();
        if (id.isEmpty) continue;
        courseStreaks[id] = _int(item['streakDays']);
      }
    }
    return StudentOverviewStats(
      courseStreaks: courseStreaks,
      summary: OverviewSummary.fromJson(
        summary is Map ? Map<String, dynamic>.from(summary) : const {},
      ),
      week: week is List
          ? week
                .whereType<Map>()
                .map(
                  (day) => OverviewDay.fromJson(Map<String, dynamic>.from(day)),
                )
                .toList()
          : const [],
    );
  }
}

class OverviewSummary {
  const OverviewSummary({
    this.askCount = 0,
    this.questionCount = 0,
    this.quizAttemptCount = 0,
    this.quizQuestionCount = 0,
    this.averageQuizPercent,
    this.activeCourseCount = 0,
    this.studyDayCount = 0,
    this.streakDays = 0,
  });

  final int askCount;
  final int questionCount;
  final int quizAttemptCount;
  final int quizQuestionCount;

  /// null khi chưa có bài quiz nào được chấm.
  final double? averageQuizPercent;
  final int activeCourseCount;
  final int studyDayCount;
  final int streakDays;

  factory OverviewSummary.fromJson(Map<String, dynamic> json) {
    return OverviewSummary(
      askCount: _int(json['askCount']),
      questionCount: _int(json['questionCount']),
      quizAttemptCount: _int(json['quizAttemptCount']),
      quizQuestionCount: _int(json['quizQuestionCount']),
      averageQuizPercent: _double(json['averageQuizPercent']),
      activeCourseCount: _int(json['activeCourseCount']),
      studyDayCount: _int(json['studyDayCount']),
      streakDays: _int(json['streakDays']),
    );
  }
}

class OverviewDay {
  const OverviewDay({
    required this.date,
    required this.label,
    this.active = false,
    this.questionCount = 0,
    this.quizQuestionCount = 0,
  });

  final String date;

  /// Nhãn thứ do server trả về: T2…T7, CN.
  final String label;
  final bool active;
  final int questionCount;
  final int quizQuestionCount;

  int get activityCount => questionCount + quizQuestionCount;

  factory OverviewDay.fromJson(Map<String, dynamic> json) {
    return OverviewDay(
      date: json['date']?.toString() ?? '',
      label: json['label']?.toString() ?? '',
      active: json['active'] == true,
      questionCount: _int(json['questionCount']),
      quizQuestionCount: _int(json['quizQuestionCount']),
    );
  }
}

int _int(dynamic value) {
  if (value is num) return value.round();
  return int.tryParse(value?.toString() ?? '') ?? 0;
}

double? _double(dynamic value) {
  if (value is num) return value.toDouble();
  return double.tryParse(value?.toString() ?? '');
}
