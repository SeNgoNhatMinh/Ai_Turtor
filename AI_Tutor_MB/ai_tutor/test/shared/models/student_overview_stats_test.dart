import 'package:ai_tutor/features/quiz/presentation/student_quiz_screens.dart';
import 'package:ai_tutor/shared/models/student_overview_stats.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('parses overview-stats summary and week like the web dashboard', () {
    final stats = StudentOverviewStats.fromJson({
      'summary': {
        'askCount': 88,
        'quizAttemptCount': 8,
        'averageQuizPercent': 56.4,
        'activeCourseCount': 9,
        'studyDayCount': 71,
        'streakDays': 0,
      },
      'week': [
        {
          'date': '2026-12-01',
          'label': 'T3',
          'active': true,
          'questionCount': 12,
          'quizQuestionCount': 3,
        },
        {'date': '2026-12-02', 'label': 'T4', 'active': false},
      ],
    });

    expect(stats.summary.askCount, 88);
    expect(stats.summary.quizAttemptCount, 8);
    expect(stats.summary.averageQuizPercent, closeTo(56.4, 0.001));
    expect(stats.summary.activeCourseCount, 9);
    expect(stats.summary.studyDayCount, 71);
    expect(stats.week, hasLength(2));
    expect(stats.week.first.active, isTrue);
    expect(stats.week.first.activityCount, 15);
    expect(stats.week.last.questionCount, 0);
  });

  test('missing or malformed fields fall back to safe defaults', () {
    final stats = StudentOverviewStats.fromJson({'summary': 'oops'});
    expect(stats.summary.askCount, 0);
    expect(stats.summary.averageQuizPercent, isNull);
    expect(stats.week, isEmpty);
  });

  test('buildQuizTopic combines suggestion and custom focus like the web', () {
    expect(buildQuizTopic(null, ' OOP '), 'OOP');
    expect(buildQuizTopic('Servlet', ''), 'Servlet');
    expect(buildQuizTopic('Servlet', 'servlet'), 'Servlet');
    expect(
      buildQuizTopic('Servlet', 'vòng đời'),
      'Servlet. Trọng tâm: vòng đời',
    );
    expect(buildQuizTopic(null, '   '), isEmpty);
  });
}
