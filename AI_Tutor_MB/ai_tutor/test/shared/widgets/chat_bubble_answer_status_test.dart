import 'package:ai_tutor/shared/models/ai_conversation.dart';
import 'package:ai_tutor/shared/models/answer_status.dart';
import 'package:ai_tutor/shared/models/rag_source_evidence.dart';
import 'package:ai_tutor/shared/widgets/chat_bubble.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

Widget _bubble({required String content, AnswerStatus? status}) {
  return ProviderScope(
    child: MaterialApp(
      home: Scaffold(
        body: SingleChildScrollView(
          child: ChatBubble(
            isUser: false,
            content: content,
            answerStatus: status,
            confidence: 0.9,
            groundingType: 'COURSE_MATERIAL',
            sourceEvidence: const [
              RagSourceEvidence(
                materialId: 'material-1',
                materialTitle: 'Giáo trình Java',
                excerpt:
                    'Servlet là lớp Java chạy trong web container và xử lý '
                    'HTTP request bằng doGet hoặc doPost.',
              ),
            ],
            useMarkdown: false,
          ),
        ),
      ),
    ),
  );
}

void main() {
  test('reads the status of a live reply and of a stored message', () {
    expect(
      AiAnswer.fromJson({
        'answer': 'Servlet là...',
        'answerStatus': 'PARTIAL',
      }).answerStatus,
      AnswerStatus.partial,
    );
    expect(
      AiMessage.fromJson({
        'id': 'a1',
        'role': 'ASSISTANT',
        'content': 'Servlet là...',
        'answerStatus': 'VERIFICATION_UNAVAILABLE',
      }).answerStatus,
      AnswerStatus.verificationUnavailable,
    );
    // Messages saved before the status existed, or a value this app does not know, have none.
    expect(
      AiMessage.fromJson({
        'id': 'a2',
        'role': 'ASSISTANT',
        'content': 'Servlet là...',
      }).answerStatus,
      isNull,
    );
    expect(parseAnswerStatus('SOMETHING_NEW'), isNull);
  });

  test('a copied message keeps its status', () {
    const message = AiMessage(
      id: 'a1',
      content: 'Servlet là...',
      isUser: false,
      answerStatus: AnswerStatus.partial,
    );
    expect(message.copyWith(pinned: true).answerStatus, AnswerStatus.partial);
  });

  testWidgets('ends a shortened lesson with one quiet line', (tester) async {
    await tester.pumpWidget(
      _bubble(
        content: 'Servlet là lớp Java xử lý HTTP request.',
        status: AnswerStatus.partial,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text(partialAnswerNotice), findsOneWidget);
    expect(find.textContaining('C1'), findsNothing);
  });

  testWidgets('shows no notice for a verified lesson or an older message', (
    tester,
  ) async {
    await tester.pumpWidget(
      _bubble(
        content: 'Servlet là lớp Java xử lý HTTP request.',
        status: AnswerStatus.verified,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text(partialAnswerNotice), findsNothing);

    await tester.pumpWidget(
      _bubble(content: 'Servlet là lớp Java xử lý HTTP request.'),
    );
    await tester.pumpAndSettle();
    expect(find.text(partialAnswerNotice), findsNothing);
  });

  testWidgets('the status, not the wording, decides whether sources show', (
    tester,
  ) async {
    // The wording alone would read as "material insufficient"; the check verified it.
    await tester.pumpWidget(
      _bubble(
        content: 'Tài liệu không đề cập JSF, nhưng Servlet xử lý HTTP request.',
        status: AnswerStatus.verified,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('Độ khớp của nguồn'), findsOneWidget);

    await tester.pumpWidget(
      _bubble(
        content: 'Câu hỏi đã được chuyển cho giảng viên.',
        status: AnswerStatus.insufficientMaterial,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('Độ khớp của nguồn'), findsNothing);
  });
}
