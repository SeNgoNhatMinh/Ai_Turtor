import 'package:flutter/material.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:gap/gap.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../core/theme/app_colors.dart';
import '../../core/theme/app_tokens.dart';
import '../../core/utils/ai_chat_content.dart';
import '../../core/utils/code_mentor_mode.dart';
import '../../features/ai_tutor/data/guided_practice.dart';
import '../models/answer_status.dart';
import '../models/rag_source_evidence.dart';
import '../models/rag_visual_evidence.dart';
import 'ai_markdown_body.dart';
import 'ai_markdown_reveal.dart';
import 'ai_suggestion_json.dart';
import 'rag_source_evidence_panel.dart';
import 'rag_visual_evidence_strip.dart';

String groundingTypeLabel(String? groundingType, {bool hasSources = false}) {
  final resolved = (groundingType ?? '').trim().toUpperCase();
  final type = resolved.isNotEmpty
      ? resolved
      : (hasSources ? 'COURSE_MATERIAL' : 'NONE');
  switch (type) {
    case 'SENIOR_APPROVED_KNOWLEDGE':
      return 'Dựa trên kiến thức bổ sung của môn học';
    case 'COURSE_MATERIAL_WITH_APPROVED_KNOWLEDGE':
      return 'Dựa trên tài liệu môn học và kiến thức bổ sung';
    case 'COURSE_MATERIAL_WITH_TEACHING_NOTE':
      return 'Dựa trên tài liệu môn học (có ghi chú giảng dạy)';
    case 'GOLD_QA_TEACHING_NOTE':
      return 'Dựa trên ghi chú giảng dạy (thiếu đoạn giáo trình khớp)';
    case 'COURSE_MATERIAL':
      return 'Dựa trên tài liệu môn học';
    default:
      return 'AI tự phân tích bằng kiến thức chung';
  }
}

bool reportsInsufficientCourseMaterial(String content) {
  final text = content.toLowerCase().replaceAll(RegExp(r'\s+'), ' ').trim();
  final mentionsMaterial =
      text.contains('tài liệu') ||
      text.contains('tai lieu') ||
      text.contains('material');
  final saysInsufficient =
      text.contains('không đủ') ||
      text.contains('khong du') ||
      text.contains('không đề cập') ||
      text.contains('khong de cap') ||
      text.contains('not enough') ||
      text.contains('does not mention') ||
      text.contains('insufficient');
  return mentionsMaterial && saysInsufficient;
}

class ChatBubble extends StatelessWidget {
  const ChatBubble({
    super.key,
    required this.isUser,
    required this.content,
    this.mode,
    this.confidence,
    this.groundingType,
    this.answerStatus,
    this.sources = const [],
    this.sourceEvidence = const [],
    this.visualEvidence = const [],
    this.escalated = false,
    this.trailing,
    this.useMarkdown = true,
    this.pinned = false,
    this.pinnedLabel,
    this.onStudyTipTap,
    this.afterContent,
    this.betweenContent,
    this.codeSnippet,
    this.revealMarkdown = false,
    this.onRevealComplete,
    this.onDownloadSource,
    this.showSourceReferences = true,
    this.answerAction,
    this.guidedPracticeBuilder,
  });

  final bool isUser;
  final String content;
  final String? mode;
  final double? confidence;
  final String? groundingType;

  /// Decides whether the material backs the answer; null (older messages) falls back to the text.
  final AnswerStatus? answerStatus;
  final List<String> sources;
  final List<RagSourceEvidence> sourceEvidence;
  final List<RagVisualEvidence> visualEvidence;
  final bool escalated;
  final Widget? trailing;
  final bool useMarkdown;
  final bool pinned;
  final String? pinnedLabel;
  final ValueChanged<String>? onStudyTipTap;
  final String? afterContent;
  final Widget? betweenContent;
  final String? codeSnippet;
  final bool revealMarkdown;
  final VoidCallback? onRevealComplete;
  final void Function(String materialId, String title)? onDownloadSource;
  final bool showSourceReferences;
  final Widget? answerAction;

  /// Renders the "Bài tập có hướng dẫn" section as an interactive card.
  final Widget Function(GuidedPractice practice)? guidedPracticeBuilder;

  @override
  Widget build(BuildContext context) {
    final materialSupport = answerHasMaterialSupport(answerStatus);
    final insufficientMaterial = materialSupport == null
        ? reportsInsufficientCourseMaterial(content)
        : !materialSupport;
    final visibleSourceEvidence = insufficientMaterial
        ? const <RagSourceEvidence>[]
        : filterShortSourceEvidence(sourceEvidence);
    final visibleSources = insufficientMaterial || !showSourceReferences
        ? const <String>[]
        : sources;
    final visibleLegacyVisuals = insufficientMaterial
        ? const <RagVisualEvidence>[]
        : visibleSourceEvidence.isNotEmpty
        ? const <RagVisualEvidence>[]
        : visualEvidence;
    final hasMaterialEvidence =
        !insufficientMaterial &&
        (visibleSourceEvidence.isNotEmpty ||
            sources.isNotEmpty ||
            (groundingType ?? '').trim().isNotEmpty);
    final radius = BorderRadius.circular(22);

    final decoration = isUser
        ? BoxDecoration(color: AppColors.primary, borderRadius: radius)
        : const BoxDecoration();

    return Align(
          alignment: isUser ? Alignment.centerRight : Alignment.centerLeft,
          child: ConstrainedBox(
            constraints: BoxConstraints(
              maxWidth: isUser
                  ? MediaQuery.sizeOf(context).width * 0.78
                  : double.infinity,
            ),
            child: Container(
              margin: EdgeInsets.symmetric(
                vertical: isUser ? Insets.xs : Insets.sm,
              ),
              padding: isUser
                  ? const EdgeInsets.symmetric(
                      horizontal: Insets.lg,
                      vertical: 10,
                    )
                  : const EdgeInsets.only(top: 2, bottom: Insets.xs),
              decoration: decoration,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  if (pinned && !isUser)
                    Padding(
                      padding: const EdgeInsets.only(bottom: Insets.xs),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          const Icon(
                            LucideIcons.pin,
                            size: 12,
                            color: AppColors.primary,
                          ),
                          const Gap(Insets.xs),
                          Text(
                            pinnedLabel ?? 'Đã ghim',
                            style: Theme.of(context).textTheme.bodySmall
                                ?.copyWith(
                                  color: AppColors.primary,
                                  fontWeight: FontWeight.w600,
                                  fontSize: 11,
                                ),
                          ),
                        ],
                      ),
                    ),
                  if (!isUser && isCodeMentorMode(mode)) ...[
                    _CodeModeBanner(label: codeModeLabel),
                    const Gap(Insets.sm),
                  ],
                  if (isUser && (codeSnippet ?? '').trim().isNotEmpty) ...[
                    _UserCodePreview(code: codeSnippet!.trim()),
                    if (content.trim().isNotEmpty) const Gap(Insets.sm),
                  ],
                  if (!isUser && useMarkdown) ...[
                    if (content.trim().isNotEmpty)
                      revealMarkdown
                          ? AiMarkdownReveal(
                              data: rewriteSuggestionJson(content),
                              enabled: true,
                              onStudyTipTap: onStudyTipTap,
                              onComplete: onRevealComplete,
                              answerAction: answerAction,
                              guidedPracticeBuilder: guidedPracticeBuilder,
                            )
                          : AiMarkdownBody(
                              data: prepareAiChatMarkdown(
                                rewriteSuggestionJson(content),
                              ),
                              onStudyTipTap: onStudyTipTap,
                              answerAction: answerAction,
                              guidedPracticeBuilder: guidedPracticeBuilder,
                            ),
                    if (betweenContent != null) betweenContent!,
                    if ((afterContent ?? '').trim().isNotEmpty)
                      AiMarkdownBody(
                        data: prepareAiChatMarkdown(
                          rewriteSuggestionJson(afterContent!),
                        ),
                        onStudyTipTap: onStudyTipTap,
                        guidedPracticeBuilder: guidedPracticeBuilder,
                      ),
                  ] else
                    Text(
                      isUser
                          ? content
                          : sanitizeAiChatContent(
                              rewriteSuggestionJson(content),
                            ),
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        color: isUser
                            ? AppColors.onOrange
                            : AppColors.textPrimary,
                      ),
                    ),
                  // One quiet line after a lesson the grounding check shortened.
                  if (!isUser && answerStatus == AnswerStatus.partial)
                    Padding(
                      padding: const EdgeInsets.only(top: Insets.sm),
                      child: Text(
                        partialAnswerNotice,
                        style: Theme.of(context).textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                          height: 1.4,
                        ),
                      ),
                    ),
                  if (!isUser &&
                      !insufficientMaterial &&
                      hasMaterialEvidence) ...[
                    _GroundingRow(
                      label: groundingTypeLabel(
                        groundingType,
                        hasSources:
                            visibleSourceEvidence.isNotEmpty ||
                            sources.isNotEmpty,
                      ),
                    ),
                    if (confidence != null)
                      _AiMetaRow(confidence: confidence, showDivider: false),
                  ],
                  if (!isUser && visibleSourceEvidence.isNotEmpty)
                    RagSourceEvidencePanel(
                      items: visibleSourceEvidence,
                      onDownloadSource: onDownloadSource,
                    ),
                  if (!isUser &&
                      visibleSourceEvidence.isEmpty &&
                      visibleSources.isNotEmpty)
                    _SourceChipRow(sources: visibleSources),
                  if (!isUser && visibleLegacyVisuals.isNotEmpty)
                    RagVisualEvidenceStrip(items: visibleLegacyVisuals),
                  if (!isUser && isCodeMentorMode(mode)) ...[
                    const Gap(Insets.sm),
                    Text(
                      codeModeDisclaimer,
                      style: Theme.of(context).textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.35,
                      ),
                    ),
                  ],
                  if (trailing != null) ...[const Gap(Insets.sm), trailing!],
                ],
              ),
            ),
          ),
        )
        .animate()
        .fadeIn(duration: Motion.base)
        .slideY(begin: 0.15, end: 0, curve: Curves.easeOutCubic);
  }
}

class _CodeModeBanner extends StatelessWidget {
  const _CodeModeBanner({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        const Icon(LucideIcons.code, size: 14, color: AppColors.primaryTint),
        const Gap(Insets.xs),
        Text(
          label,
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            fontWeight: FontWeight.w700,
            color: AppColors.primaryTint,
          ),
        ),
      ],
    );
  }
}

class _UserCodePreview extends StatelessWidget {
  const _UserCodePreview({required this.code});

  final String code;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(Insets.sm),
      decoration: BoxDecoration(
        color: AppColors.primaryDark,
        borderRadius: BorderRadius.circular(Radii.sm),
      ),
      child: Text(
        code,
        style: Theme.of(context).textTheme.bodySmall?.copyWith(
          fontFamily: 'monospace',
          height: 1.4,
          color: AppColors.onOrange,
        ),
      ),
    );
  }
}

class _SourceChipRow extends StatelessWidget {
  const _SourceChipRow({required this.sources});

  final List<String> sources;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Divider(height: 1, thickness: 1, color: AppColors.borderHairline),
        const Gap(Insets.sm),
        Text(
          'Nguồn tham khảo',
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const Gap(Insets.sm),
        Wrap(
          spacing: Insets.xs,
          runSpacing: Insets.xs,
          children: sources
              .map(
                (s) => Chip(
                  visualDensity: VisualDensity.compact,
                  label: Text(s, style: Theme.of(context).textTheme.labelSmall),
                  avatar: const Icon(LucideIcons.bookOpen, size: 14),
                ),
              )
              .toList(),
        ),
      ],
    );
  }
}

class _GroundingRow extends StatelessWidget {
  const _GroundingRow({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Divider(height: 1, thickness: 1, color: AppColors.borderHairline),
        const Gap(Insets.sm),
        Text(
          label,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
            height: 1.35,
          ),
        ),
        const Gap(Insets.xs),
      ],
    );
  }
}

class _AiMetaRow extends StatelessWidget {
  const _AiMetaRow({required this.confidence, this.showDivider = true});

  final double? confidence;
  final bool showDivider;

  @override
  Widget build(BuildContext context) {
    final pct = confidence != null ? (confidence! * 100).round() : null;
    if (pct == null) return const SizedBox.shrink();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (showDivider) ...[
          const Divider(
            height: 1,
            thickness: 1,
            color: AppColors.borderHairline,
          ),
          const Gap(Insets.sm),
        ],
        Row(
          children: [
            Icon(LucideIcons.checkCircle2, size: 14, color: AppColors.success),
            const Gap(Insets.xs),
            Text(
              'Độ khớp của nguồn với câu hỏi: $pct%',
              style: GoogleFonts.spaceGrotesk(
                fontSize: 12,
                fontWeight: FontWeight.w600,
                color: AppColors.success,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class TypingDots extends StatelessWidget {
  const TypingDots({super.key});

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (var i = 0; i < 3; i++)
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 2),
            child:
                const CircleAvatar(
                      radius: 3,
                      backgroundColor: AppColors.textTertiary,
                    )
                    .animate(onPlay: (c) => c.repeat(reverse: true))
                    .fadeIn(duration: 700.ms, delay: (i * 160).ms),
          ),
      ],
    );
  }
}
