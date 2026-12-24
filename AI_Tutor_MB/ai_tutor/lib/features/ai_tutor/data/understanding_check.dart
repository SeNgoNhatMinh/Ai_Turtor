class UnderstandingOption {
  const UnderstandingOption({required this.key, required this.text});

  final String key;
  final String text;
}

class UnderstandingQuiz {
  const UnderstandingQuiz({
    required this.question,
    required this.options,
    this.correctKey = '',
    this.explanation = '',
  });

  final String question;
  final List<UnderstandingOption> options;
  final String correctKey;
  final String explanation;

  UnderstandingOption? optionFor(String key) {
    final needle = key.trim().toUpperCase();
    for (final option in options) {
      if (option.key == needle) return option;
    }
    return null;
  }
}

Map<String, dynamic> understandingQuizToJson(UnderstandingQuiz quiz) {
  return {
    'question': quiz.question,
    'options': [
      for (final option in quiz.options)
        {'key': option.key, 'text': option.text},
    ],
    if (quiz.correctKey.isNotEmpty) 'correctKey': quiz.correctKey,
    if (quiz.explanation.isNotEmpty) 'explanation': quiz.explanation,
  };
}

class UnderstandingCheckExtract {
  const UnderstandingCheckExtract({
    required this.before,
    required this.after,
    this.quizzes = const [],
  });

  final String before;
  final String after;
  final List<UnderstandingQuiz> quizzes;

  UnderstandingQuiz? get quiz => quizzes.firstOrNull;
}

class UnderstandingCheckAttempt {
  const UnderstandingCheckAttempt({
    required this.quiz,
    required this.selected,
    required this.isCorrect,
  });

  final UnderstandingQuiz quiz;
  final UnderstandingOption selected;
  final bool isCorrect;
}

class UnderstandingCheckGrade {
  const UnderstandingCheckGrade({
    required this.quizIndex,
    required this.selectedKey,
    this.correct,
    this.correctKey = '',
    this.correctOptionText = '',
    this.explanation = '',
    this.messageId = '',
    this.attemptId = '',
  });

  final int quizIndex;
  final String selectedKey;
  final bool? correct;
  final String correctKey;
  final String correctOptionText;
  final String explanation;
  final String messageId;
  final String attemptId;

  factory UnderstandingCheckGrade.fromJson(Map<String, dynamic> json) {
    return UnderstandingCheckGrade(
      quizIndex: (json['quizIndex'] as num?)?.toInt() ?? 0,
      selectedKey: (json['selectedKey'] ?? '').toString().trim().toUpperCase(),
      correct: json['correct'] is bool ? json['correct'] as bool : null,
      correctKey: (json['correctKey'] ?? '').toString().trim().toUpperCase(),
      correctOptionText: (json['correctOptionText'] ?? '').toString().trim(),
      explanation: (json['explanation'] ?? '').toString().trim(),
      messageId: (json['messageId'] ?? '').toString().trim(),
      attemptId: (json['attemptId'] ?? '').toString().trim(),
    );
  }
}

class UnderstandingRemediationAttempt {
  const UnderstandingRemediationAttempt({
    required this.quizIndex,
    required this.quiz,
    required this.selected,
    required this.grade,
  });

  final int quizIndex;
  final UnderstandingQuiz quiz;
  final UnderstandingOption selected;
  final UnderstandingCheckGrade grade;
}

UnderstandingCheckExtract resolveUnderstandingCheck({
  required String markdown,
  dynamic structured,
  Iterable<dynamic> attempts = const [],
}) {
  final extracted = extractUnderstandingCheck(markdown);
  final quizzes = [...extracted.quizzes];
  final structuredQuiz = normalizeStructuredUnderstandingQuiz(structured);
  if (structuredQuiz != null) {
    if (quizzes.isEmpty) {
      quizzes.add(structuredQuiz);
    } else {
      quizzes[0] = structuredQuiz;
    }
  }
  for (final raw in attempts) {
    if (raw is! Map) continue;
    final index = (raw['quizIndex'] as num?)?.toInt() ?? 0;
    final quiz = normalizeStructuredUnderstandingQuiz(raw['check']);
    if (quiz == null || index < 0) continue;
    while (quizzes.length <= index) {
      quizzes.add(quiz);
    }
    quizzes[index] = quiz;
  }
  return UnderstandingCheckExtract(
    before: extracted.before,
    after: extracted.after,
    quizzes: quizzes,
  );
}

// Same as web `CHECK_HEADING`: the heading may lose its "#" when markdown is
// stripped, may be bold, and may be "Quiz tự luyện".
final _checkHeading = RegExp(
  r'^(?:#{1,6}[ \t]*)?(?:\*\*|__)?[ \t]*(?:\d+\.[ \t]*)?(?:ki[eể]m tra hi[eể]u(?:[ \t]+b[aà]i)?|understanding check|quiz tự luyện|câu(?:[ \t]+hỏi)?[ \t]+trắc nghiệm mới(?:[ \t]*\((?:(?:được|đã)[ \t]+)?paraphrase\))?|câu hỏi ôn tập)[ \t]*[:：]?[ \t]*(?:\*\*|__)?[ \t]*$',
  caseSensitive: false,
  multiLine: true,
);
final _optionMark = RegExp(r'(?:^|\s)(?:\(([A-Da-d])\)|([A-Da-d])\.)\s+');
// Models often emit "Đáp án đúng:* C" when bold markers are half-stripped.
final _canonicalAnswer = RegExp(
  r'(?:^|\s)(?<!chọn\s)(?<!choose\s)(?<!pick\s)(?:đáp án|dap an|(?:the\s+)?(?:correct\s+)?answer)(?:\s+đúng)?\s*(?:là|is|:|：|-)?\s*\**\s*([A-Da-d])\b[^\n]*',
  caseSensitive: false,
);
final _revealedAnswer = RegExp(
  r'(?:^|\s)\s*[-*+]?\s*chọn đáp án đúng\s*[:：-]\s*\**\s*(?:\n\s*[-*+]?\s*)?([A-Da-d])\s*[.)]?\s*[^\n]*',
  caseSensitive: false,
);
final _answerPromptMarker = RegExp(
  r'(?:^|\s)\s*[-*+]?\s*chọn đáp án đúng\s*[:：-]\s*(?:[-*+]\s*)?',
  caseSensitive: false,
);
final _leakedAnswer = RegExp(
  r'nếu bạn chọn(?:\s+đáp án)?\s+([A-Da-d])\b',
  caseSensitive: false,
);
final _chooseAnswer = RegExp(
  r'(?:chọn|choose|pick)\s+(?:đáp án\s+)?([A-Da-d])\b',
  caseSensitive: false,
);
final _loneKey = RegExp(r'(?:^|\n)[\t ]*([A-Da-d])[\t ]*[.)]?[\t ]*(?:\n|$)');
final _lineOption = RegExp(
  r'^\s*(?:[-*+]\s+)?(?:\(([A-Da-d])\)|([A-Da-d])[.)])\s+(.+?)\s*$',
);
final _explainMarker = RegExp(
  r'(?:^|\s)(?:giải thích|giai thich|explanation|lý do|ly do)\s*[:：]\s*\**\s*',
  caseSensitive: false,
);
// "Câu hỏi:", "Câu hỏi trắc nghiệm:", "Question:" and the Worker-2 "Q1." form.
final _questionPrefix = RegExp(
  r'^(?:(?:\*{0,2}Q\d+\.?\*{0,2})|(?:câu hỏi(?:\s+trắc nghiệm)?|cau hoi(?:\s+trac nghiem)?|question))\s*[:：.*]?\s*',
  caseSensitive: false,
  multiLine: true,
);
final _quizItemQ = RegExp(
  r'^\s*\*{0,2}Q\d+\.?\*{0,2}(?:\s+|\s*$)',
  caseSensitive: false,
  multiLine: true,
);
final _quizItemCau = RegExp(
  r'^\s*(?:câu(?:\s+hỏi)?\s+)?\d+\s*[:.：]',
  caseSensitive: false,
  multiLine: true,
);
final _quizItemNum = RegExp(r'^\s*\d+\.\s', multiLine: true);

List<String> _splitAt(String text, Iterable<RegExpMatch> matches) {
  final starts = matches.map((match) => match.start).toList();
  if (starts.isEmpty || starts.first != 0) starts.insert(0, 0);
  final chunks = <String>[];
  for (var index = 0; index < starts.length; index++) {
    final end = index + 1 < starts.length ? starts[index + 1] : text.length;
    final chunk = text.substring(starts[index], end).trim();
    if (chunk.isNotEmpty) chunks.add(chunk);
  }
  return chunks;
}

/// Splits one "Kiểm tra hiểu" section that holds several questions
/// (Q1./Q2., "Câu 1:"/"Câu 2:", or "1."/"2.") — port of web `splitQuizItems`.
List<String> splitQuizItems(String sectionBody) {
  final text = sectionBody
      .replaceFirst(
        RegExp(r'^\s*câu hỏi trắc nghiệm\s*[*:.：-]?\s*', caseSensitive: false),
        '',
      )
      .trim();
  if (text.isEmpty) return const [];

  if (RegExp(r'\*{0,2}Q\d+\.?\*{0,2}', caseSensitive: false).hasMatch(text)) {
    return _splitAt(text, _quizItemQ.allMatches(text));
  }
  final cau = _quizItemCau.allMatches(text).toList();
  if (cau.isNotEmpty) {
    final chunks = _splitAt(text, cau);
    if (chunks.length > 1) return chunks;
  }
  final numbered = _quizItemNum.allMatches(text).toList();
  if (numbered.length >= 2) {
    final chunks = _splitAt(text, numbered);
    if (chunks.length > 1) return chunks;
  }
  return [text];
}

/// Repairs answers stored with literal "\n" instead of real newlines.
String normalizeQuizNewlines(String markdown) {
  // Only a single-line payload is an escaped one; a real multi-line answer
  // may legitimately contain "\n" inside code.
  if (!markdown.contains(r'\n') || markdown.contains('\n')) return markdown;
  if (RegExp(
        r'\n\s*#{1,6}\s*(?:kiểm tra hiểu|quiz tự luyện)',
        caseSensitive: false,
      ).hasMatch(markdown) ||
      RegExp(r'\n\s*Q\d+\.', caseSensitive: false).hasMatch(markdown)) {
    return markdown;
  }
  return markdown
      .replaceAll(r'\r\n', '\n')
      .replaceAll(r'\n', '\n')
      .replaceAll(r'\t', '\t');
}

final _headingBreak = RegExp(r'(?:^|\n)#{1,6}\s+\S');

int javaStringHash(String value) {
  var hash = 0;
  for (final unit in value.codeUnits) {
    hash = (hash * 31 + unit).toSigned(32);
  }
  return hash;
}

({List<UnderstandingOption> options, String correctKey})
shuffleCorrectAnswerPosition(
  String question,
  List<UnderstandingOption> options,
  String correctKey,
) {
  if (correctKey.isEmpty || options.length < 2) {
    return (options: options, correctKey: correctKey);
  }
  final correctOption = options.where((o) => o.key == correctKey).firstOrNull;
  if (correctOption == null) {
    return (options: options, correctKey: '');
  }
  final seedInput =
      '$question\u001f${options.map((o) => '${o.key}\u001e${o.text}').join('\u001f')}';
  final targetIndex =
      ((javaStringHash(seedInput) % options.length) + options.length) %
      options.length;
  final reordered = options.where((o) => o.key != correctKey).toList();
  reordered.insert(targetIndex, correctOption);
  var shuffledCorrectKey = '';
  final relabeled = <UnderstandingOption>[];
  for (var index = 0; index < reordered.length; index++) {
    final key = String.fromCharCode(65 + index);
    if (reordered[index].key == correctKey) shuffledCorrectKey = key;
    relabeled.add(UnderstandingOption(key: key, text: reordered[index].text));
  }
  return (options: relabeled, correctKey: shuffledCorrectKey);
}

String stripMarkdownWrappers(String value) {
  var text = value;
  text = text.replaceAllMapped(
    RegExp(r'(`+)([^\n]*?)\1'),
    (match) => match[2] ?? '',
  );
  text = text.replaceAllMapped(
    RegExp(r'(\*\*|__)(?=\S)(.*?\S?)\1'),
    (match) => match[2] ?? '',
  );
  text = text.replaceAllMapped(
    RegExp(r'(?<!\*)\*(?=\S)([^*\n]*?\S)\*(?!\*)'),
    (match) => match[1] ?? '',
  );
  text = text.replaceAllMapped(
    RegExp(r'(?<!_)_(?=\S)([^_\n]*?\S)_(?!_)'),
    (match) => match[1] ?? '',
  );
  return text;
}

String stripDecorations(String value) {
  return stripMarkdownWrappers(value)
      .replaceAll(RegExp(r'^\s*[-*+]\s+', multiLine: true), '')
      .replaceAll(RegExp(r'\s+-{2,}\s*$'), '')
      .replaceAll(RegExp(r'^\s*-{3,}\s*$', multiLine: true), '')
      .replaceAll(RegExp(r'\s+'), ' ')
      .trim();
}

({String questionText, List<UnderstandingOption> options})? parseLineOptions(
  String value,
) {
  final lines = value.split(RegExp(r'\r?\n'));
  final options = <UnderstandingOption>[];
  final questionLines = <String>[];
  UnderstandingOption? current;

  for (final line in lines) {
    final optionMatch = _lineOption.firstMatch(line);
    if (optionMatch != null) {
      current = UnderstandingOption(
        key: (optionMatch[1] ?? optionMatch[2] ?? '').toUpperCase(),
        text: optionMatch[3] ?? '',
      );
      options.add(current);
      continue;
    }
    if (current != null) {
      if (line.trim().isNotEmpty) {
        current = UnderstandingOption(
          key: current.key,
          text: '${current.text}\n${line.trim()}',
        );
        options[options.length - 1] = current;
      }
      continue;
    }
    questionLines.add(line);
  }

  if (options.length < 2) return null;
  return (questionText: questionLines.join('\n'), options: options);
}

int nextSectionBreak(String text) {
  final heading = _headingBreak.firstMatch(text);
  return heading?.start ?? -1;
}

UnderstandingQuiz? normalizeStructuredUnderstandingQuiz(dynamic value) {
  if (value is! Map) return null;
  final map = Map<String, dynamic>.from(value);
  final question = map['question']?.toString().trim() ?? '';
  final seenKeys = <String>{};
  final options = <UnderstandingOption>[];
  final rawOptions = map['options'];
  if (rawOptions is List) {
    for (final entry in rawOptions) {
      if (entry is! Map) continue;
      final option = Map<String, dynamic>.from(entry);
      final key = option['key']?.toString().trim().toUpperCase() ?? '';
      final text = option['text']?.toString().trim() ?? '';
      if (!RegExp(r'^[A-D]$').hasMatch(key) ||
          text.isEmpty ||
          seenKeys.contains(key)) {
        continue;
      }
      seenKeys.add(key);
      options.add(UnderstandingOption(key: key, text: text));
    }
  }
  if (question.isEmpty || options.length < 2) return null;
  final requestedKey = map['correctKey']?.toString().trim().toUpperCase() ?? '';
  final correctKey = options.any((o) => o.key == requestedKey)
      ? requestedKey
      : '';
  return UnderstandingQuiz(
    question: question,
    options: options,
    correctKey: correctKey,
    explanation: map['explanation']?.toString().trim() ?? '',
  );
}

UnderstandingQuiz? parseUnderstandingQuiz(String sectionBody) {
  var raw = stripMarkdownWrappers(sectionBody).trim();
  if (raw.isEmpty) return null;

  final canonicalMatch = _canonicalAnswer.firstMatch(raw);
  final revealedAnswerMatch = _revealedAnswer.firstMatch(raw);
  final leakedMatch = _leakedAnswer.firstMatch(raw);
  final chooseMatch = _chooseAnswer.firstMatch(raw);
  final loneMatch = _loneKey.firstMatch(raw);
  final answerMatch =
      canonicalMatch ??
      revealedAnswerMatch ??
      leakedMatch ??
      chooseMatch ??
      loneMatch;
  final answerPromptMatch = _answerPromptMarker.firstMatch(raw);
  int? answerPromptIndex;
  if (answerPromptMatch != null) {
    final before = raw.substring(0, answerPromptMatch.start);
    if (_optionMark.allMatches(before).length >= 2) {
      answerPromptIndex = answerPromptMatch.start;
    }
  }
  final explainMarkers = _explainMarker.allMatches(raw).toList();
  final firstExplain = explainMarkers.isEmpty ? null : explainMarkers.first;
  final explanationEndCandidates = <int>[
    ...explainMarkers.skip(1).map((item) => item.start),
    if (canonicalMatch != null) canonicalMatch.start,
    if (revealedAnswerMatch != null) revealedAnswerMatch.start,
    raw.length,
  ].where((index) => firstExplain == null || index > firstExplain.start);
  final explanationEnd = explanationEndCandidates.isEmpty
      ? raw.length
      : explanationEndCandidates.reduce((a, b) => a < b ? a : b);
  final parsedExplanation = firstExplain == null
      ? ''
      : raw.substring(
          firstExplain.start + firstExplain[0]!.length,
          explanationEnd,
        );

  final metadataIndexes = <int>[
    if (canonicalMatch != null) canonicalMatch.start,
    if (revealedAnswerMatch != null) revealedAnswerMatch.start,
    if (answerPromptIndex != null) answerPromptIndex,
    ...explainMarkers.map((item) => item.start),
  ];
  var working = raw;
  if (metadataIndexes.isNotEmpty) {
    final cut = metadataIndexes.reduce((a, b) => a < b ? a : b);
    working = working
        .substring(0, cut)
        .replaceFirst(RegExp(r'(?:^|\n)\s*[-+]\s*$'), '');
  } else if (leakedMatch == null && chooseMatch == null && loneMatch != null) {
    working =
        '${working.substring(0, loneMatch.start)}\n${working.substring(loneMatch.end)}';
  }
  working = working.replaceFirst(_questionPrefix, '').trim();

  final lineParsed = parseLineOptions(working);
  final marks = <({String key, int start, int textStart})>[];
  if (lineParsed == null) {
    for (final match in _optionMark.allMatches(working)) {
      final key = (match[1] ?? match[2] ?? '').toUpperCase();
      marks.add((
        key: key,
        start: match.start,
        textStart: match.start + match[0]!.length,
      ));
    }
    if (marks.length < 2) return null;
  }

  final question = stripDecorations(
    lineParsed != null
        ? lineParsed.questionText
        : working.substring(0, marks.first.start),
  ).replaceFirst(RegExp(r'[?\s]+$'), '');
  if (question.isEmpty) return null;

  final rawOptions =
      lineParsed?.options ??
      [
        for (var index = 0; index < marks.length; index++)
          UnderstandingOption(
            key: marks[index].key,
            text: working.substring(
              marks[index].textStart,
              index + 1 < marks.length
                  ? marks[index + 1].start
                  : working.length,
            ),
          ),
      ];
  final options = <UnderstandingOption>[];
  for (final item in rawOptions) {
    final text = stripDecorations(
      item.text,
    ).replaceFirst(RegExp(r'[;|]+$'), '');
    if (text.isNotEmpty) {
      options.add(UnderstandingOption(key: item.key, text: text));
    }
  }
  if (options.length < 2) return null;

  var correctKey = answerMatch == null
      ? ''
      : (answerMatch[1] ?? '').toUpperCase();
  var explanation = stripDecorations(
    parsedExplanation
        .replaceAll(_canonicalAnswer, ' ')
        .replaceAll(_revealedAnswer, ' ')
        .replaceAll(_explainMarker, ' '),
  );
  final last = options.last;
  final leaked = RegExp(
    r'^(.{12,}?[.!?])\s+(Nếu bạn chọn(?:\s+đáp án)?\s+[A-D]\b[\s\S]+)$',
    caseSensitive: false,
  ).firstMatch(last.text);
  if (leaked != null) {
    options[options.length - 1] = UnderstandingOption(
      key: last.key,
      text: stripDecorations(leaked[1] ?? ''),
    );
    final leakedKey = _leakedAnswer.firstMatch(leaked[2] ?? '');
    if (correctKey.isEmpty && leakedKey != null) {
      correctKey = (leakedKey[1] ?? '').toUpperCase();
    }
    if (explanation.isEmpty) explanation = stripDecorations(leaked[2] ?? '');
  }

  final shuffled = shuffleCorrectAnswerPosition(question, options, correctKey);
  return UnderstandingQuiz(
    question: '$question?',
    options: shuffled.options,
    correctKey: shuffled.correctKey,
    explanation: explanation,
  );
}

/// Parses every question in one section; falls back to the whole section.
List<UnderstandingQuiz> parseUnderstandingSection(String sectionBody) {
  final items = splitQuizItems(sectionBody);
  final quizzes = <UnderstandingQuiz>[];
  if (items.length > 1) {
    for (final item in items) {
      final quiz = parseUnderstandingQuiz(item);
      if (quiz != null) quizzes.add(quiz);
    }
  }
  if (quizzes.isEmpty) {
    final single = parseUnderstandingQuiz(sectionBody);
    if (single != null) quizzes.add(single);
  }
  return quizzes;
}

UnderstandingCheckExtract extractUnderstandingCheck(String markdown) {
  final text = normalizeQuizNewlines(markdown);
  final firstHeading = _checkHeading.firstMatch(text);
  if (firstHeading == null) {
    return UnderstandingCheckExtract(before: text, after: '');
  }

  final quizzes = <UnderstandingQuiz>[];
  var headingEnd = firstHeading.end;
  var after = '';
  while (true) {
    final rest = text.substring(headingEnd);
    final breakAt = nextSectionBreak(rest);
    final sectionBody = (breakAt < 0 ? rest : rest.substring(0, breakAt))
        .trim();
    final parsed = parseUnderstandingSection(sectionBody);
    if (parsed.isEmpty) break;
    quizzes.addAll(parsed);
    if (breakAt < 0) break;

    final absoluteBreak = headingEnd + breakAt;
    final remaining = text.substring(absoluteBreak);
    final nextCheck = _checkHeading.firstMatch(remaining);
    final prefix = nextCheck == null
        ? remaining
        : remaining.substring(0, nextCheck.start);
    final separatorOnly = prefix.replaceAll(RegExp(r'[-*_\s]'), '').isEmpty;
    if (nextCheck != null && separatorOnly) {
      headingEnd = absoluteBreak + nextCheck.end;
      continue;
    }
    after = remaining.replaceFirst(RegExp(r'^\s*-{3,}\s*'), '').trim();
    break;
  }
  if (quizzes.isEmpty) {
    return UnderstandingCheckExtract(before: text, after: '');
  }
  return UnderstandingCheckExtract(
    before: text.substring(0, firstHeading.start).trimRight(),
    after: after,
    quizzes: quizzes,
  );
}

String buildUnderstandingCheckPrompt(
  UnderstandingQuiz quiz,
  UnderstandingOption selected,
) {
  final question = quiz.question.trim();
  final choice = selected.key.trim();
  if (question.isEmpty || choice.isEmpty) return '';
  final options = quiz.options
      .map((item) => '${item.key}. ${item.text}')
      .join('\n');
  return [
    'Đây là câu kiểm tra hiểu trong bài đang học, không phải chủ đề mới.',
    'Câu hỏi: $question',
    'Lựa chọn:',
    options,
    'Học sinh chọn: $choice. ${selected.text}',
    'Hãy chấm: nói rõ Đúng hay Chưa đúng, nêu đáp án đúng, và giải thích ngắn theo tài liệu. Không mở lộ trình bài mới.',
  ].join('\n');
}

String buildIncorrectAnswerRemediationPrompt(
  UnderstandingQuiz quiz,
  UnderstandingOption selected,
) {
  final question = quiz.question.trim();
  final selectedKey = selected.key.trim().toUpperCase();
  final correctKey = quiz.correctKey.trim().toUpperCase();
  if (question.isEmpty ||
      selectedKey.isEmpty ||
      correctKey.isEmpty ||
      selectedKey == correctKey) {
    return '';
  }
  return [
    'Ôn lại sau câu trả lời chưa đúng.',
    'Câu hỏi trọng tâm: $question',
  ].join('\n');
}

String buildIncorrectAnswersRemediationPrompt(
  Iterable<UnderstandingRemediationAttempt> attempts,
) {
  final incorrect = attempts.toList()
    ..sort((left, right) => left.quizIndex.compareTo(right.quizIndex));
  if (incorrect.isEmpty) return '';

  final sections = <String>[];
  for (final attempt in incorrect) {
    final quiz = attempt.quiz;
    final selected = attempt.selected;
    final correctKey = attempt.grade.correctKey.isNotEmpty
        ? attempt.grade.correctKey
        : quiz.correctKey;
    final correctOption = quiz.optionFor(correctKey);
    final options = quiz.options
        .map((option) => '${option.key}. ${option.text}')
        .join('\n');
    sections.add(
      [
        'Câu ${attempt.quizIndex + 1}: ${quiz.question.trim()}',
        if (options.isNotEmpty) 'Các lựa chọn:\n$options',
        'Em đã chọn: ${selected.key}. ${selected.text.trim()}',
        if (correctKey.isNotEmpty)
          'Đáp án đúng: $correctKey. '
              '${attempt.grade.correctOptionText.isNotEmpty ? attempt.grade.correctOptionText : correctOption?.text ?? ''}'
        else
          'Đáp án đúng chưa được xác định; hãy xác định từ tài liệu trước khi giảng.',
        if (attempt.grade.explanation.isNotEmpty)
          'Lý do trong bài: ${attempt.grade.explanation}'
        else if (quiz.explanation.isNotEmpty)
          'Lý do trong bài: ${quiz.explanation}',
      ].join('\n'),
    );
  }

  return [
    'Ôn lại sau câu trả lời chưa đúng.',
    'Học sinh đã hoàn thành quiz và có ${incorrect.length} câu trả lời chưa đúng:',
    ...sections,
    'Với từng câu, hãy chẩn đoán vì sao lựa chọn sai và học sinh đang hiểu nhầm gì, rồi giảng lại kiến thức bằng Giải thích khái niệm và Minh họa trực quan.',
    'Không chuyển sang chủ đề mới và không lặp lại cùng một ý giữa các phần giảng.',
    'Phần câu trắc nghiệm kiểm tra lại sẽ do worker quiz tạo riêng: một câu dễ hơn, paraphrase hoàn toàn, để học sinh tự chọn trước khi hiện đáp án.',
  ].join('\n');
}

/// Label shown for the hidden grading turn (web `FINISHED_WORK_REVIEW_LABEL`).
const finishedWorkReviewLabel = 'Ôn tập lại';

/// Web `isFinishedWorkReviewQuestion`.
bool isFinishedWorkReviewQuestion(String text) {
  return RegExp(
    r'^(?:Code Mentor[^:]{0,30}:\s*)?Học sinh đã nộp cả bài tập có hướng dẫn và quiz\.',
    caseSensitive: false,
  ).hasMatch(text.trim());
}

final _reviewGradeHeading = RegExp(
  r'^#{1,6}\s*(?:\d+\.\s*)?chỗ điền\s*$',
  caseSensitive: false,
  multiLine: true,
);
final _reviewVerdict = RegExp(
  r'^\s*[-*]?\s*chỗ\s+\d+\s*[:.\-]\s*(đúng|chưa\s+đúng|chưa\s+điền)',
  caseSensitive: false,
  multiLine: true,
);
final _followUpQuizHeading = RegExp(
  r'^#{1,6}\s*(?:\d+\.\s*)?kiểm tra hiểu\s*$',
  caseSensitive: false,
  multiLine: true,
);

/// The graded "Ôn tập lại" reply where every blank is right and the backend
/// added no follow-up quiz (it adds one only while a mistake remains).
bool isAllCorrectWorkReviewAnswer(String answer) {
  if (!_reviewGradeHeading.hasMatch(answer)) return false;
  if (_followUpQuizHeading.hasMatch(answer)) return false;
  final verdicts = _reviewVerdict
      .allMatches(answer)
      .map((match) => match[1]!.toLowerCase().replaceAll(RegExp(r'\s+'), ' '))
      .toList();
  return verdicts.isNotEmpty && verdicts.every((verdict) => verdict == 'đúng');
}

/// The "Ôn tập lại" prompt itself records the quiz result the app locked:
/// every quiz answer was right only when it says so and lists no mistake.
bool isAllQuizCorrectWorkReviewPrompt(String prompt) {
  if (!isFinishedWorkReviewQuestion(prompt)) return false;
  return RegExp(
        r'^\s*Các câu trắc nghiệm đều đúng\.\s*$',
        multiLine: true,
      ).hasMatch(prompt) &&
      !prompt.contains('Câu trắc nghiệm chưa đúng:');
}

/// A student turn the app sent for them (quiz remediation or the finished
/// work review). Web shows it as a card, not as a chat bubble.
class LearningEventCardData {
  const LearningEventCardData({
    required this.title,
    this.question = '',
    this.status = '',
  });

  final String title;
  final String question;
  final String status;
}

final _remediationPromptPrefix = RegExp(
  r'^Ôn lại sau câu (?:trả lời chưa đúng|kiểm tra chưa có đáp án)\.',
  caseSensitive: false,
);
final _remediationQuestion = RegExp(
  r'^(?:Câu vừa làm|Câu hỏi trọng tâm|Câu 1):\s*(.+)$',
  caseSensitive: false,
  multiLine: true,
);
final _remediationDisplay = RegExp(
  r'^(?:Giải thích lại:\s*(.+)|Giảng lại \d+ câu chưa đúng trong quiz)$',
  caseSensitive: false,
  dotAll: true,
);

/// Port of web `getLearningEventCard`. Matches both the stored hidden prompt
/// (history) and the short label shown right after sending.
LearningEventCardData? learningEventCardFor(String userText) {
  final text = userText.trim();
  if (text.isEmpty) return null;
  if (text == finishedWorkReviewLabel || isFinishedWorkReviewQuestion(text)) {
    return const LearningEventCardData(title: finishedWorkReviewLabel);
  }
  if (_remediationPromptPrefix.hasMatch(text)) {
    return LearningEventCardData(
      title: 'Ôn lại câu vừa sai',
      question: _remediationQuestion.firstMatch(text)?[1]?.trim() ?? '',
      status: 'Lượt ôn tập',
    );
  }
  final display = _remediationDisplay.firstMatch(text);
  if (display != null) {
    return LearningEventCardData(
      title: 'Ôn lại câu vừa sai',
      question: display[1]?.trim() ?? '',
      status: 'Lượt ôn tập',
    );
  }
  return null;
}

/// Port of web `buildFinishedWorkReviewPrompt`: one hidden turn sent only after
/// BOTH the guided practice and the quiz are finished. It grades the filled
/// blanks and wrong quiz answers against the concept the student asked about.
String buildFinishedWorkReviewPrompt({
  required String draftText,
  Iterable<UnderstandingRemediationAttempt> incorrectAnswers = const [],
  String originalQuestion = '',
  bool quizPresent = true,
  bool quizRequiredButMissing = false,
  int blankCount = 0,
  String practiceSection = '',
  List<String> blankValues = const [],
}) {
  final draft = draftText.trim();
  if (draft.isEmpty) return '';
  final source = originalQuestion.trim();
  final conceptLine = RegExp(
    r'^\s*Concept học sinh đã hỏi:\s*(.+)$',
    multiLine: true,
    caseSensitive: false,
  ).firstMatch(source);
  final concept = conceptLine != null
      ? conceptLine[1]!.trim()
      : source.split(RegExp(r'\r?\n')).first.trim();
  final mistakes = incorrectAnswers.toList()
    ..sort((left, right) => left.quizIndex.compareTo(right.quizIndex));
  final mistakeLines = <String>[
    for (final attempt in mistakes)
      if (attempt.quiz.question.trim().isNotEmpty &&
          attempt.selected.key.trim().isNotEmpty)
        () {
          final correctKey =
              (attempt.grade.correctKey.isNotEmpty
                      ? attempt.grade.correctKey
                      : attempt.quiz.correctKey)
                  .trim()
                  .toUpperCase();
          final correctText = attempt.grade.correctOptionText.isNotEmpty
              ? attempt.grade.correctOptionText
              : attempt.quiz.optionFor(correctKey)?.text ?? '';
          return [
            '- Câu ${attempt.quizIndex + 1}: ${attempt.quiz.question.trim()}',
            '  Đã chọn: ${attempt.selected.key}. ${attempt.selected.text.trim()}',
            if (correctKey.isNotEmpty)
              '  Đáp án đúng: $correctKey. ${correctText.trim()}',
          ].join('\n');
        }(),
  ];
  final section = practiceSection.trim();
  return [
    quizPresent
        ? 'Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.'
        : 'Học sinh đã nộp bài tập có hướng dẫn. Hãy sửa bài.',
    if (concept.isNotEmpty) 'Concept học sinh đã hỏi: $concept',
    // The backend counts the blanks it must grade from this line; without it
    // the per-blank grading cannot be checked or repaired.
    if (blankCount > 0) 'Số chỗ cần chấm: $blankCount',
    if (section.isNotEmpty)
      'Đề bài tập gốc:\n${section.length > 2500 ? section.substring(0, 2500) : section}',
    if (blankValues.isNotEmpty)
      [
        'Giá trị từng chỗ đã điền:',
        for (var index = 0; index < blankValues.length; index++)
          '- Chỗ ${index + 1}: ${blankValues[index].length > 300 ? blankValues[index].substring(0, 300) : blankValues[index]}',
      ].join('\n'),
    'Bài tập có hướng dẫn đã điền:',
    draft,
    quizRequiredButMissing
        ? 'Quiz bắt buộc chưa tạo được đủ số câu ở bài trước; chưa được xác nhận hoàn thành. Hãy tạo thêm quiz đã kiểm chứng, bám bài giảng và tài liệu trước khi chuyển bài.'
        : !quizPresent
        ? 'Lượt này không có quiz để chấm.'
        : mistakeLines.isNotEmpty
        ? ['Câu trắc nghiệm chưa đúng:', ...mistakeLines].join('\n')
        : 'Các câu trắc nghiệm đều đúng.',
    'Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng. Chỗ sai thì viết lại đúng đoạn đó.',
    'Chỗ để trống hoặc điền chữ vô nghĩa (như "aaa", "abc", "...") là Chưa điền: chỉ gợi ý, không đưa đáp án.',
    'Với mỗi chỗ sai (bài tập và quiz), chỉ rõ sai ở đâu và hiểu nhầm gì so với concept học sinh đã hỏi.',
    'Sau đó giảng lại ngắn gọn đúng phần bị hiểu nhầm của concept đó. Không giảng lại nội dung các câu quiz, không tóm tắt lại chương trong tài liệu.',
    'Nếu tất cả đều đúng, chỉ xác nhận ngắn, không giảng lại.',
    'Nếu đoạn tài liệu không có một phương thức, vẫn chấm chỗ điền theo yêu cầu của bài và nói một câu là đoạn trích chưa nêu phương thức đó.',
    'Không từ chối cả bài. Không chép lại cả bài code. Không nhắc lại đề quiz hay các lựa chọn.',
    'Bắt đầu bằng phần chấm từng chỗ điền. Không mở chủ đề mới; bài tập và quiz vòng sau do hệ thống thêm theo định dạng.',
  ].join('\n\n');
}

String buildMissingAnswerKeyRemediationPrompt(
  UnderstandingQuiz quiz,
  UnderstandingOption selected,
) {
  final question = quiz.question.trim();
  final selectedKey = selected.key.trim().toUpperCase();
  final options = quiz.options
      .map((option) => '${option.key}. ${option.text.trim()}')
      .where((option) => option.length > 3)
      .join('\n');
  if (question.isEmpty || selectedKey.isEmpty || options.isEmpty) return '';
  return [
    'Ôn lại sau câu kiểm tra chưa có đáp án.',
    'Câu vừa làm: $question',
    'Các lựa chọn:',
    options,
    'Em đã chọn: $selectedKey. ${selected.text}',
    'Hãy dựa vào tài liệu môn học để xác định và chấm đáp án em đã chọn, rồi giảng lại kiến thức này bằng Giải thích khái niệm (Conceptual Explanation) và Minh họa trực quan (Visual Representation).',
    'Sau đó cho em làm lại một câu trắc nghiệm dễ hơn về cùng kiến thức nhưng được paraphrase. Câu mới phải có các lựa chọn A, B, C và kết thúc bằng đúng hai dòng: Đáp án: <A hoặc B hoặc C>; Giải thích: <một câu ngắn>.',
  ].join('\n');
}

String understandingCheckStorageKey(String messageId, {int quizIndex = 0}) {
  final suffix = quizIndex <= 0 ? '' : ':$quizIndex';
  return 'understanding-check:student:${messageId.trim()}$suffix';
}
