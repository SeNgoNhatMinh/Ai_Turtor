import 'package:ai_tutor/features/ai_tutor/presentation/widgets/teaching_strategy_chip.dart';
import 'package:ai_tutor/shared/models/ai_conversation.dart';
import 'package:ai_tutor/shared/models/teaching_strategy.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('AI message reads the teaching strategy fields from history', () {
    final message = AiMessage.fromJson({
      'id': 'm1',
      'role': 'ASSISTANT',
      'content': 'Servlet là...',
      'teachingStrategy': 'STEP_BY_STEP',
      'teachingStrategyName': 'Giải thích từng bước',
      'teachingStrategyReason':
          'AI đang áp dụng cách giảng này với bạn lần đầu.',
      'teachingStrategyExploring': true,
    });

    expect(message.teachingStrategy?.code, 'STEP_BY_STEP');
    expect(message.teachingStrategy?.name, 'Giải thích từng bước');
    expect(message.teachingStrategy?.exploring, isTrue);
    expect(
      message.copyWith(pinned: true).teachingStrategy?.code,
      'STEP_BY_STEP',
    );
    expect(
      AiMessage.fromJson({'id': 'm2', 'content': 'x'}).teachingStrategy,
      isNull,
    );
  });

  test('evidence labels match the web wording', () {
    const used = TeachingStrategyEvidenceRow(code: 'A', name: 'A', uses: 1);
    const unused = TeachingStrategyEvidenceRow(code: 'B', name: 'B');
    const checked = TeachingStrategyEvidenceRow(
      code: 'C',
      name: 'C',
      uses: 3,
      checks: 2,
      correct: 1,
    );

    expect(used.valueLabel, 'Đã dùng 1 lần · chờ kiểm tra');
    expect(unused.valueLabel, 'Chưa dùng');
    expect(checked.valueLabel, '1/2 đúng');
    expect(
      const TeachingStrategySummary(strategies: [used, unused]).awaitingCheck,
      isTrue,
    );
  });

  testWidgets('chip says the strategy is being applied, not tried', (
    tester,
  ) async {
    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: TeachingStrategyChip(
            strategy: TeachingStrategyInfo(
              code: 'STEP_BY_STEP',
              name: 'Giải thích từng bước',
              exploring: true,
            ),
            studentId: 's1',
            courseId: 'CSD201',
          ),
        ),
      ),
    );

    expect(find.text('đang áp dụng'), findsOneWidget);
    expect(find.textContaining('thử'), findsNothing);
  });

  testWidgets('evidence list follows the web layout', (tester) async {
    final summary = TeachingStrategySummary.fromJson({
      'totalChecks': 3,
      'strategies': [
        {
          'code': 'VISUAL',
          'name': 'Ví dụ trực quan',
          'uses': 3,
          'checks': 3,
          'correct': 0,
          'successPercent': 0,
          'best': true,
        },
        {'code': 'CODE', 'name': 'Phân tích code', 'uses': 1},
        {'code': 'COMPARE', 'name': 'So sánh khái niệm'},
      ],
    });
    expect(summary.totalChecks, 3);
    expect(summary.strategies.first.provenBest, isFalse);

    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: TeachingStrategyEvidenceList(
            summary: summary,
            currentCode: 'CODE',
          ),
        ),
      ),
    );

    expect(find.text('0%'), findsOneWidget);
    expect(find.text('0/3 câu đúng'), findsOneWidget);
    expect(find.text('Chờ kiểm tra'), findsOneWidget);
    expect(find.text('đã dùng 1 lần'), findsOneWidget);
    expect(find.text('Chưa dùng'), findsOneWidget);
    expect(find.text('Câu này'), findsOneWidget);
    expect(find.text('Hợp nhất'), findsNothing);
  });
}
