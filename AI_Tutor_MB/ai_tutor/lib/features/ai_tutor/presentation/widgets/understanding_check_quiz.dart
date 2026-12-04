import 'dart:async';

import 'package:flutter/material.dart';
import 'package:gap/gap.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_tokens.dart';
import '../../../../core/theme/app_typography.dart';
import '../../../../shared/widgets/markdown_code_block.dart';
import '../../data/understanding_check.dart';

/// One piece of quiz text: prose, or a fenced code block.
class QuizTextSegment {
  const QuizTextSegment.prose(this.text) : isCode = false, language = '';
  const QuizTextSegment.code(this.text, {this.language = ''}) : isCode = true;

  final String text;
  final bool isCode;
  final String language;
}

final _quizFence = RegExp(
  r'(```|~~~)([a-zA-Z0-9_+#.-]*)[ \t]*\n?([\s\S]*?)\s*\1',
);

/// Splits quiz question/option text the way the web shows it: plain text, so
/// code such as `<html>`, `*p`, `__init__` or `List<T>` keeps every
/// character. Only fenced code becomes a code block. Quiz text parsed from an
/// answer has its whitespace collapsed, so a fence may sit inline with prose.
List<QuizTextSegment> splitQuizTextSegments(String value) {
  final text = value.trim();
  if (text.isEmpty) return const [];
  final segments = <QuizTextSegment>[];
  var cursor = 0;
  for (final match in _quizFence.allMatches(text)) {
    var language = match[2] ?? '';
    var code = match[3] ?? '';
    // A collapsed fence "```def f(): ..." has no language: the first word is
    // code. A language tag is followed by a space or a line break.
    final fenceEnd = match.start + match[1]!.length + language.length;
    if (language.isNotEmpty &&
        (fenceEnd >= text.length || !RegExp(r'\s').hasMatch(text[fenceEnd]))) {
      code = '$language$code';
      language = '';
    }
    code = code.trim();
    final prose = text.substring(cursor, match.start).trim();
    if (prose.isNotEmpty) segments.add(QuizTextSegment.prose(prose));
    if (code.isNotEmpty) {
      segments.add(QuizTextSegment.code(code, language: language));
    }
    cursor = match.end;
  }
  final tail = text.substring(cursor).trim();
  if (tail.isNotEmpty) segments.add(QuizTextSegment.prose(tail));
  return segments;
}

/// Quiz text without Markdown parsing: prose as plain text (inline `code` in
/// monospace) and fenced code as [MarkdownCodeBlock].
class QuizText extends StatelessWidget {
  const QuizText(this.text, {super.key, this.style});

  final String text;
  final TextStyle? style;

  static final _inlineCode = RegExp(r'`([^`\n]+)`');

  InlineSpan _prose(String value, TextStyle? base) {
    final spans = <InlineSpan>[];
    var cursor = 0;
    for (final match in _inlineCode.allMatches(value)) {
      if (match.start > cursor) {
        spans.add(TextSpan(text: value.substring(cursor, match.start)));
      }
      spans.add(
        TextSpan(
          text: match[1],
          style: codeStyle().copyWith(
            fontSize: (base?.fontSize ?? 14) * 0.95,
            height: base?.height,
            color: const Color(0xFFB54708),
            backgroundColor: const Color(0xFFF7F7F5),
          ),
        ),
      );
      cursor = match.end;
    }
    if (cursor < value.length) {
      spans.add(TextSpan(text: value.substring(cursor)));
    }
    return TextSpan(style: base, children: spans);
  }

  @override
  Widget build(BuildContext context) {
    final segments = splitQuizTextSegments(text);
    if (segments.isEmpty) return const SizedBox.shrink();
    if (segments.length == 1 && !segments.first.isCode) {
      return Text.rich(_prose(segments.first.text, style));
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var index = 0; index < segments.length; index++) ...[
          if (index > 0) const Gap(Insets.xs),
          if (segments[index].isCode)
            MarkdownCodeBlock(
              code: segments[index].text,
              language: segments[index].language.isEmpty
                  ? null
                  : segments[index].language,
            )
          else
            Text.rich(_prose(segments[index].text, style)),
        ],
      ],
    );
  }
}

class UnderstandingCheckQuiz extends StatefulWidget {
  const UnderstandingCheckQuiz({
    super.key,
    required this.quiz,
    this.enabled = true,
    this.lockedKey = '',
    this.localLockedKey = '',
    this.restoredGrade,
    this.onLockAnswer,
    this.revealGrade = true,
  });

  final UnderstandingQuiz quiz;
  final bool enabled;
  final String lockedKey;
  final String localLockedKey;
  final UnderstandingCheckGrade? restoredGrade;

  /// Web `revealGrade`: right/wrong shows only once every quiz item is
  /// answered and the guided exercise (if any) is saved.
  final bool revealGrade;
  final FutureOr<UnderstandingCheckGrade?> Function(
    String key,
    UnderstandingCheckAttempt attempt,
  )?
  onLockAnswer;

  @override
  State<UnderstandingCheckQuiz> createState() => _UnderstandingCheckQuizState();
}

class _UnderstandingCheckQuizState extends State<UnderstandingCheckQuiz> {
  late String _localKey;
  var _checkingMissingKey = false;
  UnderstandingCheckGrade? _grade;

  @override
  void initState() {
    super.initState();
    _localKey = widget.localLockedKey.trim().toUpperCase();
  }

  @override
  void didUpdateWidget(covariant UnderstandingCheckQuiz oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.localLockedKey != oldWidget.localLockedKey &&
        widget.localLockedKey.trim().isNotEmpty) {
      _localKey = widget.localLockedKey.trim().toUpperCase();
    }
  }

  String get _selectedKey {
    final fromStudent = widget.lockedKey.trim().toUpperCase();
    if (fromStudent.isNotEmpty) return fromStudent;
    return _localKey;
  }

  Future<void> _lockAnswer(String key) async {
    if (!widget.enabled || _selectedKey.isNotEmpty) return;
    final nextKey = key.trim().toUpperCase();
    final selected = widget.quiz.optionFor(nextKey);
    if (selected == null) return;
    setState(() {
      _localKey = nextKey;
      if (widget.quiz.correctKey.isEmpty) _checkingMissingKey = true;
    });
    final result = await widget.onLockAnswer?.call(
      nextKey,
      UnderstandingCheckAttempt(
        quiz: widget.quiz,
        selected: selected,
        isCorrect:
            widget.quiz.correctKey.isNotEmpty &&
            nextKey == widget.quiz.correctKey,
      ),
    );
    if (!mounted) return;
    setState(() {
      _grade = result;
      _checkingMissingKey = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    final quiz = widget.quiz;
    if (quiz.question.trim().isEmpty || quiz.options.length < 2) {
      return const SizedBox.shrink();
    }

    final selectedKey = _selectedKey;
    final locked = selectedKey.isNotEmpty;
    final selected = quiz.optionFor(selectedKey);
    final effectiveGrade = _grade ?? widget.restoredGrade;
    final correctKey = effectiveGrade?.correctKey.isNotEmpty == true
        ? effectiveGrade!.correctKey
        : quiz.correctKey;
    final explanation = effectiveGrade?.explanation.isNotEmpty == true
        ? effectiveGrade!.explanation
        : quiz.explanation;
    final hasKey = correctKey.isNotEmpty;
    final isCorrect =
        effectiveGrade?.correct ?? (hasKey && selectedKey == correctKey);
    final correctOption = quiz.optionFor(correctKey);
    final reveal = widget.revealGrade;
    final hint = !widget.enabled && !locked
        ? 'Đã hết lượt đặt câu hỏi hôm nay. Bạn vẫn có thể xem lại nội dung quiz.'
        : locked && !reveal
        ? 'Đã lưu lựa chọn. Đúng/sai hiện khi bạn làm xong cả quiz và bài tập có hướng dẫn.'
        : locked
        ? 'Đã khóa đáp án. Đúng/sai hiện trên câu này. AI Tutor giảng lại concept và chỗ sai ở tin nhắn tiếp theo.'
        : 'Chọn một lần. Đúng/sai hiện khi bạn làm xong cả phần, và không đổi được sau khi chọn.';

    return Semantics(
      label: 'Kiểm tra hiểu',
      container: true,
      child: Container(
        width: double.infinity,
        margin: const EdgeInsets.only(top: Insets.sm),
        padding: const EdgeInsets.all(Insets.md),
        decoration: BoxDecoration(
          color: AppColors.primaryWash,
          borderRadius: BorderRadius.circular(Radii.md),
          border: Border.all(color: AppColors.borderHairline),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Icon(
                  LucideIcons.circleHelp,
                  size: 16,
                  color: AppColors.primaryTint,
                ),
                const Gap(Insets.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Kiểm tra hiểu',
                        style: Theme.of(context).textTheme.labelLarge?.copyWith(
                          fontWeight: FontWeight.w700,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      const Gap(2),
                      Text(
                        hint,
                        style: Theme.of(context).textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                          height: 1.35,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            const Gap(Insets.sm),
            // Web `.understanding-check__question`: plain text sized like the
            // options, not the answer's Markdown prose style.
            QuizText(
              quiz.question,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w600,
                height: 1.5,
              ),
            ),
            const Gap(Insets.sm),
            for (final option in quiz.options)
              Padding(
                padding: const EdgeInsets.only(bottom: Insets.xs),
                child: _OptionButton(
                  option: option,
                  selected: selectedKey == option.key,
                  showGrade: locked && hasKey && reveal,
                  isCorrectChoice: option.key == correctKey,
                  locked: locked,
                  enabled: widget.enabled,
                  onTap: () => _lockAnswer(option.key),
                ),
              ),
            if (selected != null && !reveal) ...[
              const Gap(Insets.xs),
              Container(
                width: double.infinity,
                padding: const EdgeInsets.all(Insets.sm),
                decoration: BoxDecoration(
                  color: AppColors.card,
                  borderRadius: BorderRadius.circular(Radii.sm),
                  border: Border.all(color: AppColors.borderHairline),
                ),
                child: Text(
                  'Đã lưu lựa chọn ${selected.key}. Đúng/sai hiện khi bạn làm '
                  'xong cả quiz và bài tập có hướng dẫn.',
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                    height: 1.4,
                  ),
                ),
              ),
            ],
            if (selected != null && reveal) ...[
              const Gap(Insets.xs),
              _ResultCard(
                hasKey: hasKey,
                isCorrect: isCorrect,
                selected: selected,
                correctKey: correctKey,
                correctText:
                    effectiveGrade?.correctOptionText.isNotEmpty == true
                    ? effectiveGrade!.correctOptionText
                    : correctOption?.text,
                explanation: explanation,
                checkingMissingKey: _checkingMissingKey,
                onAskAgain:
                    widget.enabled && !hasKey && widget.onLockAnswer != null
                    ? () {
                        setState(() => _checkingMissingKey = true);
                        unawaited(
                          Future.sync(
                            () => widget.onLockAnswer!(
                              selected.key,
                              UnderstandingCheckAttempt(
                                quiz: quiz,
                                selected: selected,
                                isCorrect: false,
                              ),
                            ),
                          ),
                        );
                      }
                    : null,
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _OptionButton extends StatelessWidget {
  const _OptionButton({
    required this.option,
    required this.selected,
    required this.showGrade,
    required this.isCorrectChoice,
    required this.locked,
    required this.enabled,
    required this.onTap,
  });

  final UnderstandingOption option;
  final bool selected;
  final bool showGrade;
  final bool isCorrectChoice;
  final bool locked;
  final bool enabled;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final Color border;
    final Color fill;
    if (showGrade && isCorrectChoice) {
      border = AppColors.success;
      fill = AppColors.successBg;
    } else if (showGrade && selected && !isCorrectChoice) {
      border = AppColors.error;
      fill = AppColors.errorBg;
    } else if (selected) {
      border = AppColors.primaryTint;
      fill = AppColors.card;
    } else {
      border = AppColors.borderHairline;
      fill = AppColors.card;
    }

    return Opacity(
      opacity: enabled || locked ? 1 : 0.56,
      child: Material(
        color: fill,
        borderRadius: BorderRadius.circular(Radii.sm),
        child: InkWell(
          onTap: locked || !enabled ? null : onTap,
          borderRadius: BorderRadius.circular(Radii.sm),
          child: DecoratedBox(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(Radii.sm),
              border: Border.all(color: border),
            ),
            child: Padding(
              padding: const EdgeInsets.symmetric(
                horizontal: Insets.sm,
                vertical: Insets.sm,
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    width: 22,
                    height: 22,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: AppColors.primaryWash,
                      borderRadius: BorderRadius.circular(Radii.sm),
                    ),
                    child: Text(
                      option.key,
                      style: Theme.of(context).textTheme.labelMedium?.copyWith(
                        fontWeight: FontWeight.w800,
                        color: AppColors.primary,
                      ),
                    ),
                  ),
                  const Gap(Insets.sm),
                  Expanded(
                    child: QuizText(
                      option.text,
                      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                        color: AppColors.textPrimary,
                        height: 1.45,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _ResultCard extends StatelessWidget {
  const _ResultCard({
    required this.hasKey,
    required this.isCorrect,
    required this.selected,
    required this.correctKey,
    required this.correctText,
    required this.explanation,
    required this.checkingMissingKey,
    this.onAskAgain,
  });

  final bool hasKey;
  final bool isCorrect;
  final UnderstandingOption selected;
  final String correctKey;
  final String? correctText;
  final String explanation;
  final bool checkingMissingKey;
  final VoidCallback? onAskAgain;

  @override
  Widget build(BuildContext context) {
    final fill = !hasKey
        ? AppColors.raised
        : isCorrect
        ? AppColors.successBg
        : AppColors.errorBg;
    final title = !hasKey
        ? 'Bạn chọn ${selected.key}.'
        : isCorrect
        ? 'Đúng rồi.'
        : 'Chưa đúng.';
    final body = !hasKey
        ? 'AI Tutor đang kiểm tra đáp án và sẽ giảng lại ngay bên dưới.'
        : isCorrect
        ? 'Bạn chọn ${selected.key}: ${selected.text}'
        : 'Bạn chọn ${selected.key}. Đáp án đúng là $correctKey${correctText == null || correctText!.isEmpty ? '' : ': $correctText'}.';

    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(Insets.sm),
      decoration: BoxDecoration(
        color: fill,
        borderRadius: BorderRadius.circular(Radii.sm),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              fontWeight: FontWeight.w800,
              color: AppColors.textPrimary,
            ),
          ),
          const Gap(4),
          Text(
            body,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: AppColors.textSecondary,
              height: 1.35,
            ),
          ),
          if (hasKey && explanation.trim().isNotEmpty) ...[
            const Gap(4),
            Text(
              explanation,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                color: AppColors.textPrimary,
                height: 1.35,
              ),
            ),
          ],
          if (!hasKey && onAskAgain != null) ...[
            const Gap(Insets.sm),
            TextButton(
              onPressed: checkingMissingKey ? null : onAskAgain,
              child: Text(
                checkingMissingKey ? 'Đang kiểm tra…' : 'Kiểm tra đáp án',
              ),
            ),
          ],
        ],
      ),
    );
  }
}
