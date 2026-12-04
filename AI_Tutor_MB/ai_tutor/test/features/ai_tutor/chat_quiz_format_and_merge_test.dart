import 'package:ai_tutor/features/ai_tutor/application/ai_tutor_controller.dart';
import 'package:ai_tutor/features/ai_tutor/data/understanding_check.dart';
import 'package:ai_tutor/features/ai_tutor/presentation/widgets/understanding_check_quiz.dart';
import 'package:ai_tutor/shared/models/ai_conversation.dart';
import 'package:ai_tutor/shared/models/teaching_strategy.dart';
import 'package:ai_tutor/shared/widgets/markdown_code_block.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('quiz text', () {
    test('plain text keeps markup characters from any subject', () {
      for (final text in const [
        '<jsp:root xmlns:jsp="http://java.sun.com/JSP/Page">',
        '<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>',
        'int *p = &x; // C pointer',
        'def __init__(self): pass',
        'List<String> names = new ArrayList<>();',
        '# Heading-like text, 1. and * stay literal',
      ]) {
        final segments = splitQuizTextSegments(text);
        expect(segments, hasLength(1));
        expect(segments.single.isCode, isFalse);
        expect(segments.single.text, text);
      }
    });

    test('collapsed fenced code becomes a code segment with its language', () {
      final segments = splitQuizTextSegments(
        'Xét đoạn mã sau: ```java int x = 1; ``` Giá trị của x là gì?',
      );
      expect(segments.map((s) => s.isCode), [false, true, false]);
      expect(segments[1].language, 'java');
      expect(segments[1].text, 'int x = 1;');
    });

    test('a fence without language keeps its first word as code', () {
      final segments = splitQuizTextSegments('```print(1)```');
      expect(segments.single.isCode, isTrue);
      expect(segments.single.language, '');
      expect(segments.single.text, 'print(1)');
    });

    testWidgets('question and options render HTML-like code literally', (
      tester,
    ) async {
      const quiz = UnderstandingQuiz(
        question: 'Thẻ nào khai báo không gian tên <jsp:root> trong .jspx?',
        options: [
          UnderstandingOption(key: 'A', text: '<%@ page language="java" %>'),
          UnderstandingOption(key: 'B', text: '<html>'),
        ],
      );
      await tester.pumpWidget(
        const MaterialApp(
          home: Scaffold(
            body: SingleChildScrollView(
              child: UnderstandingCheckQuiz(quiz: quiz),
            ),
          ),
        ),
      );
      expect(
        find.text('Thẻ nào khai báo không gian tên <jsp:root> trong .jspx?'),
        findsOneWidget,
      );
      expect(find.text('<%@ page language="java" %>'), findsOneWidget);
      expect(find.text('<html>'), findsOneWidget);
      expect(find.byType(MarkdownCodeBlock), findsNothing);
      expect(tester.takeException(), isNull);
    });
  });

  group('history merge after an answer', () {
    AiMessage user(String id, String text) =>
        AiMessage(id: id, content: text, isUser: true);
    AiMessage ai(String id, String text) =>
        AiMessage(id: id, content: text, isUser: false);

    test('waits while the server has not saved the new reply', () {
      // Welcome turn, then the question; the reply is not stored yet. Merging
      // here put the answer above the question ("question sent twice").
      expect(
        historyEndsWithAssistantReply([
          ai('welcome', 'Lộ trình môn học'),
          user('u1', 'Bắt đầu bài 3: Viết Servlet đầu tiên'),
        ]),
        isFalse,
      );
    });

    test('merges once the reply follows the last question', () {
      expect(
        historyEndsWithAssistantReply([
          ai('welcome', 'Lộ trình môn học'),
          user('u1', 'Bắt đầu bài 3: Viết Servlet đầu tiên'),
          ai('a1', 'Bài 3 ...'),
        ]),
        isTrue,
      );
      expect(historyEndsWithAssistantReply([ai('welcome', 'x')]), isFalse);
      expect(historyEndsWithAssistantReply(const []), isFalse);
    });
  });

  group('learning event card', () {
    test('stored remediation prompt shows the quiz question', () {
      final quiz = UnderstandingQuiz(
        question: 'Servlet khởi tạo bằng phương thức nào?',
        options: const [
          UnderstandingOption(key: 'A', text: 'init()'),
          UnderstandingOption(key: 'B', text: 'service()'),
        ],
        correctKey: 'A',
      );
      final prompt = buildIncorrectAnswerRemediationPrompt(
        quiz,
        quiz.options[1],
      );
      final card = learningEventCardFor(prompt);
      expect(card?.title, 'Ôn lại câu vừa sai');
      expect(card?.question, 'Servlet khởi tạo bằng phương thức nào?');
    });

    test('finished work review prompt and its label become one card', () {
      final prompt = buildFinishedWorkReviewPrompt(draftText: 'x = 1');
      expect(learningEventCardFor(prompt)?.title, finishedWorkReviewLabel);
      expect(
        learningEventCardFor(finishedWorkReviewLabel)?.title,
        finishedWorkReviewLabel,
      );
      expect(
        learningEventCardFor('Giải thích lại: Servlet là gì?')?.question,
        'Servlet là gì?',
      );
    });

    test('ordinary questions stay chat bubbles', () {
      expect(
        learningEventCardFor('Bắt đầu bài 3: Viết Servlet đầu tiên'),
        isNull,
      );
      expect(learningEventCardFor('Ôn tập lại giúp em chương 2'), isNull);
    });
  });

  test('teaching strategy comes from the saved message with the same id', () {
    const strategy = TeachingStrategyInfo(
      code: 'CODE_ANALYSIS',
      name: 'Phân tích code',
      exploring: true,
    );
    const shown = [
      AiMessage(id: 'u1', content: 'JSP include?', isUser: true),
      AiMessage(id: 'a1', content: 'Trả lời', isUser: false),
    ];
    final next = adoptTeachingStrategies(
      current: shown,
      fetched: const [
        AiMessage(id: 'u1', content: 'JSP include?', isUser: true),
        AiMessage(
          id: 'a1',
          content: 'Trả lời',
          isUser: false,
          teachingStrategy: strategy,
        ),
      ],
    );
    expect(next.last.teachingStrategy?.name, 'Phân tích code');
    expect(next.last.content, 'Trả lời');
    expect(
      identical(adoptTeachingStrategies(current: shown, fetched: shown), shown),
      isTrue,
    );
  });
}
