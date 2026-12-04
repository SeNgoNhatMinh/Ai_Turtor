import 'package:flutter/material.dart';
import 'package:gap/gap.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../../core/network/network_providers.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_tokens.dart';
import '../../../../shared/models/teaching_strategy.dart';

typedef TeachingStrategyScope = ({String studentId, String courseId});

/// Kết quả từng cách giảng của sinh viên trong môn (cùng API với web).
final teachingStrategySummaryProvider = FutureProvider.autoDispose
    .family<TeachingStrategySummary, TeachingStrategyScope>((ref, scope) async {
      final dio = ref.watch(springDioProvider);
      final response = await dio.get<Map<String, dynamic>>(
        '/api/tutor/students/${Uri.encodeComponent(scope.studentId)}'
        '/courses/${Uri.encodeComponent(scope.courseId)}/teaching-strategies',
      );
      return TeachingStrategySummary.fromJson(response.data);
    });

/// Chip dưới câu trả lời AI: cách giảng đang dùng; bấm để xem kết quả từng cách.
class TeachingStrategyChip extends StatelessWidget {
  const TeachingStrategyChip({
    super.key,
    required this.strategy,
    required this.studentId,
    required this.courseId,
  });

  final TeachingStrategyInfo strategy;
  final String studentId;
  final String courseId;

  @override
  Widget build(BuildContext context) {
    final pending = strategy.isPending;
    final applying = strategy.exploring;
    final tone = pending
        ? AppColors.textSecondary
        : (applying ? AppColors.warning : AppColors.success);
    final background = pending
        ? AppColors.borderHairline
        : (applying ? AppColors.warningBg : AppColors.successBg);
    final textTheme = Theme.of(context).textTheme;

    return Align(
      alignment: Alignment.centerLeft,
      child: Material(
        color: background,
        borderRadius: BorderRadius.circular(Radii.full),
        child: InkWell(
          borderRadius: BorderRadius.circular(Radii.full),
          onTap: studentId.isEmpty || courseId.isEmpty
              ? null
              : () => showTeachingStrategySheet(
                  context,
                  strategy: strategy,
                  scope: (studentId: studentId, courseId: courseId),
                ),
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: Insets.md,
              vertical: 6,
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(
                  pending
                      ? LucideIcons.circleDashed
                      : (applying
                            ? LucideIcons.flaskConical
                            : LucideIcons.target),
                  size: 13,
                  color: AppColors.textPrimary,
                ),
                const Gap(6),
                Flexible(
                  child: Text.rich(
                    TextSpan(
                      text: 'Cách giảng: ',
                      children: [
                        TextSpan(
                          text: strategy.name,
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                      ],
                    ),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.labelMedium?.copyWith(
                      color: AppColors.textPrimary,
                    ),
                  ),
                ),
                const Gap(6),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 6,
                    vertical: 1,
                  ),
                  decoration: BoxDecoration(
                    color: tone.withValues(alpha: 0.18),
                    borderRadius: BorderRadius.circular(Radii.full),
                  ),
                  child: Text(
                    pending
                        ? 'chờ dữ liệu'
                        : (applying ? 'đang áp dụng' : 'hợp với bạn'),
                    style: textTheme.labelSmall?.copyWith(
                      color: AppColors.textPrimary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

Future<void> showTeachingStrategySheet(
  BuildContext context, {
  required TeachingStrategyInfo strategy,
  required TeachingStrategyScope scope,
}) {
  return showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    backgroundColor: AppColors.studentSurface,
    builder: (_) => _TeachingStrategySheet(strategy: strategy, scope: scope),
  );
}

class _TeachingStrategySheet extends ConsumerWidget {
  const _TeachingStrategySheet({required this.strategy, required this.scope});

  final TeachingStrategyInfo strategy;
  final TeachingStrategyScope scope;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;
    final summary = ref.watch(teachingStrategySummaryProvider(scope));

    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          Insets.screenH,
          0,
          Insets.screenH,
          Insets.lg,
        ),
        child: SingleChildScrollView(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'AI đang dạy bạn theo cách nào',
                style: textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              if (strategy.reason.isNotEmpty) ...[
                const Gap(Insets.sm),
                Text(
                  strategy.reason,
                  style: textTheme.bodyMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                    color: AppColors.textPrimary,
                  ),
                ),
              ],
              const Gap(Insets.sm),
              Text(
                'AI lần lượt áp dụng nhiều cách giảng khác nhau và đo xem sau '
                'mỗi cách bạn trả lời câu “Kiểm tra hiểu” đúng bao nhiêu, rồi '
                'ưu tiên cách giúp bạn hiểu bài nhất.',
                style: textTheme.bodySmall?.copyWith(
                  color: AppColors.textSecondary,
                  height: 1.4,
                ),
              ),
              const Gap(Insets.md),
              summary.when(
                loading: () => const Padding(
                  padding: EdgeInsets.symmetric(vertical: Insets.lg),
                  child: Center(child: CircularProgressIndicator()),
                ),
                error: (_, __) => _Note('Chưa tải được số liệu.'),
                data: (data) => TeachingStrategyEvidenceList(
                  summary: data,
                  currentCode: strategy.code,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Danh sách kết quả từng cách giảng (dùng chung cách ghi với web).
class TeachingStrategyEvidenceList extends StatelessWidget {
  const TeachingStrategyEvidenceList({
    super.key,
    required this.summary,
    this.currentCode = '',
  });

  final TeachingStrategySummary summary;
  final String currentCode;

  @override
  Widget build(BuildContext context) {
    final rows = summary.strategies;
    if (rows.isEmpty) {
      return _Note(
        'Chưa có dữ liệu. Hãy trả lời câu “Kiểm tra hiểu” sau mỗi bài giảng.',
      );
    }
    final textTheme = Theme.of(context).textTheme;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (summary.awaitingCheck) ...[
          _Note(
            'Trả lời câu “Kiểm tra hiểu” bên dưới câu trả lời để AI biết cách '
            'giảng này có hợp với bạn không.',
          ),
          const Gap(Insets.md),
        ],
        for (final row in rows)
          Padding(
            padding: const EdgeInsets.only(bottom: Insets.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Wrap(
                        spacing: 6,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(
                            row.name,
                            style: textTheme.labelLarge?.copyWith(
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                          if (row.best)
                            const _Tag('Hợp với bạn nhất', AppColors.successBg)
                          else if (row.code == currentCode)
                            const _Tag('Câu này', AppColors.infoBg),
                        ],
                      ),
                    ),
                    const Gap(Insets.sm),
                    Text(
                      row.valueLabel,
                      style: textTheme.labelMedium?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                  ],
                ),
                const Gap(6),
                ClipRRect(
                  borderRadius: BorderRadius.circular(Radii.full),
                  child: LinearProgressIndicator(
                    value: (row.successPercent ?? 0) / 100,
                    minHeight: 5,
                    backgroundColor: AppColors.raised,
                    color: row.best ? AppColors.success : AppColors.info,
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

class _Tag extends StatelessWidget {
  const _Tag(this.label, this.background);

  final String label;
  final Color background;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(Radii.full),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.labelSmall?.copyWith(
          color: AppColors.textPrimary,
          fontWeight: FontWeight.w600,
        ),
      ),
    );
  }
}

class _Note extends StatelessWidget {
  const _Note(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Text(
      text,
      style: Theme.of(context).textTheme.bodySmall?.copyWith(
        color: AppColors.textSecondary,
        height: 1.4,
      ),
    );
  }
}
