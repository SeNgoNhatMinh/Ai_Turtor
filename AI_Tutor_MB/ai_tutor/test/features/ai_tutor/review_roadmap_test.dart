import 'package:ai_tutor/features/ai_tutor/data/understanding_check.dart';
import 'package:ai_tutor/features/ai_tutor/presentation/widgets/curriculum_study_suggestions.dart';
import 'package:ai_tutor/shared/models/ai_conversation.dart';
import 'package:ai_tutor/shared/models/improve_suggestion.dart';
import 'package:flutter_test/flutter_test.dart';

AiMessage _msg(String id, String content, {bool user = false}) => AiMessage(
  id: id,
  content: content,
  isUser: user,
  createdAt: DateTime(2026, 12, 25),
);

const _welcome = '''# Chào mừng bạn đến với môn CEA201

## 4. Gợi ý học tập
- Bài 1: Giới thiệu (Introduction) || Chapter 1 Introduction
- Bài 2: Tiến hoá máy tính (Computer Evolution) || Chapter 2 Computer Evolution
- Bài 4: Bộ nhớ cache (Cache Memory) || Chapter 4 Cache Memory
''';

void main() {
  test(
    'an all-correct review is recognised, a review with a mistake is not',
    () {
      expect(
        isAllCorrectWorkReviewAnswer(
          '## 1. Chỗ điền\n- Chỗ 1: Đúng. Tag\n- Chỗ 2: Đúng. Offset',
        ),
        isTrue,
      );
      expect(
        isAllCorrectWorkReviewAnswer(
          '## 1. Chỗ điền\n- Chỗ 1: Đúng.\n- Chỗ 2: Chưa đúng. Viết lại: Offset',
        ),
        isFalse,
      );
      expect(
        isAllCorrectWorkReviewAnswer('## 1. Chỗ điền\n- Chỗ 1: Chưa điền.'),
        isFalse,
      );
      // A follow-up quiz means the backend still found something to re-check.
      expect(
        isAllCorrectWorkReviewAnswer(
          '## 1. Chỗ điền\n- Chỗ 1: Đúng.\n\n## Kiểm tra hiểu\nQ1. ...',
        ),
        isFalse,
      );
      expect(
        isAllCorrectWorkReviewAnswer('Tôi chưa soạn xong ý này.'),
        isFalse,
      );
    },
  );

  test('the quiz must also be all correct', () {
    final allRight = buildFinishedWorkReviewPrompt(
      draftText: '1. Tag',
      originalQuestion: 'Bắt đầu bài 4: Bộ nhớ cache (Cache Memory)',
      blankCount: 1,
      blankValues: const ['Tag'],
    );
    expect(isAllQuizCorrectWorkReviewPrompt(allRight), isTrue);

    const quiz = UnderstandingQuiz(
      question: 'Mục đích chính của cache là gì?',
      options: [
        UnderstandingOption(key: 'A', text: 'Giảm thời gian truy cập'),
        UnderstandingOption(key: 'B', text: 'Tăng dung lượng'),
      ],
      correctKey: 'A',
    );
    final quizWrong = buildFinishedWorkReviewPrompt(
      draftText: '1. Tag',
      blankCount: 1,
      blankValues: const ['Tag'],
      incorrectAnswers: [
        UnderstandingRemediationAttempt(
          quizIndex: 0,
          quiz: quiz,
          selected: quiz.options.last,
          grade: const UnderstandingCheckGrade(
            quizIndex: 0,
            selectedKey: 'B',
            correct: false,
            correctKey: 'A',
            correctOptionText: 'Giảm thời gian truy cập',
            explanation: '',
            messageId: 'm',
            attemptId: 'a',
          ),
        ),
      ],
    );
    expect(isAllQuizCorrectWorkReviewPrompt(quizWrong), isFalse);
    expect(isAllQuizCorrectWorkReviewPrompt('Ôn tập lại'), isFalse);
  });

  test('lessons started in the chat with a usable answer are learned', () {
    final messages = [
      _msg('w', _welcome),
      _msg('u1', 'Bắt đầu bài 1: Giới thiệu (Introduction)', user: true),
      _msg('a1', '## 1. Khái niệm\nKiến trúc máy tính là ...'),
      _msg('u4', 'Bắt đầu bài 4: Bộ nhớ cache (Cache Memory)', user: true),
      _msg(
        'a4',
        'Tôi chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp tôi, hoặc hỏi gọn hơn một ý nhé.',
      ),
    ];
    final roadmap = curriculumSuggestionsFromHistory(messages);
    expect(roadmap.map((item) => item.suggestionText), [
      'Bài 1: Giới thiệu (Introduction)',
      'Bài 2: Tiến hoá máy tính (Computer Evolution)',
      'Bài 4: Bộ nhớ cache (Cache Memory)',
    ]);
    final learned = learnedCurriculumKeys(messages, roadmap);
    String key(String label) => ImproveSuggestionItem.fromLabel(label).key;
    expect(learned, contains(key('Bài 1: Giới thiệu (Introduction)')));
    // Lesson 4 never got a real answer, lesson 2 was never started.
    expect(learned, isNot(contains(key('Bài 4: Bộ nhớ cache (Cache Memory)'))));
    expect(
      learned,
      isNot(contains(key('Bài 2: Tiến hoá máy tính (Computer Evolution)'))),
    );
  });
}
