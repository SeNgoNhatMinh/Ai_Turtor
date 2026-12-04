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

// Web `TeachingStrategyBadge.css`: amber while the strategy is still being
// applied, blue/green once it is proven for this student.
const _exploringBg = Color(0xFFFFFAF1);
const _exploringBorder = Color(0xFFF3D6A8);
const _exploringIcon = Color(0xFF9A5A04);
const _exploringText = Color(0xFF7C4A03);
const _provenBorder = Color(0xFFDBE7F7);

class _TeachingStrategySheet extends ConsumerWidget {
  const _TeachingStrategySheet({required this.strategy, required this.scope});

  final TeachingStrategyInfo strategy;
  final TeachingStrategyScope scope;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;
    final summary = ref.watch(teachingStrategySummaryProvider(scope));
    final totalChecks = summary.valueOrNull?.totalChecks ?? 0;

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
              const Gap(Insets.md),
              _CurrentStrategyCard(strategy: strategy),
              const Gap(Insets.md),
              Row(
                children: [
                  Expanded(
                    child: Text(
                      'KẾT QUẢ TỪNG CÁCH GIẢNG',
                      style: textTheme.labelMedium?.copyWith(
                        fontWeight: FontWeight.w700,
                        letterSpacing: 0.4,
                        color: AppColors.textPrimary,
                      ),
                    ),
                  ),
                  if (totalChecks > 0)
                    Text(
                      '$totalChecks lần kiểm tra',
                      style: textTheme.labelMedium?.copyWith(
                        fontWeight: FontWeight.w600,
                        color: AppColors.textSecondary,
                      ),
                    ),
                ],
              ),
              const Gap(Insets.sm),
              summary.when(
                loading: () => _Note('Đang tải…'),
                error: (_, __) => _Note('Chưa tải được số liệu.'),
                data: (data) => TeachingStrategyEvidenceList(
                  summary: data,
                  currentCode: strategy.code,
                ),
              ),
              const Divider(height: Insets.lg),
              _Note(
                'AI thử lần lượt nhiều cách giảng, xem sau mỗi cách bạn trả '
                'lời câu “Kiểm tra hiểu” đúng bao nhiêu, rồi ưu tiên cách '
                'giúp bạn hiểu bài nhất.',
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Web `.tsb-current`: the strategy used for this answer and why.
class _CurrentStrategyCard extends StatelessWidget {
  const _CurrentStrategyCard({required this.strategy});

  final TeachingStrategyInfo strategy;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final exploring = strategy.exploring;
    final tone = exploring ? _exploringIcon : AppColors.success;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(Insets.md),
      decoration: BoxDecoration(
        color: exploring ? _exploringBg : AppColors.successBg,
        borderRadius: BorderRadius.circular(Radii.md),
        border: Border.all(color: exploring ? _exploringBorder : _provenBorder),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 32,
            height: 32,
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: tone.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(Radii.sm),
            ),
            child: Icon(
              exploring ? LucideIcons.flaskConical : LucideIcons.target,
              size: 16,
              color: tone,
            ),
          ),
          const Gap(Insets.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Wrap(
                  spacing: Insets.sm,
                  runSpacing: 4,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    Text(
                      strategy.name,
                      style: textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.w700,
                        color: AppColors.textPrimary,
                      ),
                    ),
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: Insets.sm,
                        vertical: 2,
                      ),
                      decoration: BoxDecoration(
                        color: tone.withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(Radii.full),
                      ),
                      child: Text(
                        exploring ? 'Đang áp dụng' : 'Hợp với bạn',
                        style: textTheme.labelSmall?.copyWith(
                          fontWeight: FontWeight.w700,
                          color: exploring ? _exploringText : AppColors.success,
                        ),
                      ),
                    ),
                  ],
                ),
                if (strategy.reason.isNotEmpty) ...[
                  const Gap(4),
                  Text(
                    strategy.reason,
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                      height: 1.45,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Danh sách kết quả từng cách giảng (web `TeachingStrategyEvidence`).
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
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  crossAxisAlignment: CrossAxisAlignment.center,
                  children: [
                    Expanded(
                      child: Wrap(
                        spacing: 6,
                        runSpacing: 4,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Text(
                            row.name,
                            style: textTheme.labelLarge?.copyWith(
                              fontWeight: FontWeight.w600,
                              color: AppColors.textPrimary,
                            ),
                          ),
                          if (row.provenBest)
                            const _Tag('Hợp nhất', AppColors.successBg),
                          if (row.code == currentCode)
                            const _Tag('Câu này', AppColors.infoBg),
                        ],
                      ),
                    ),
                    const Gap(Insets.sm),
                    _EvidenceValue(row: row),
                  ],
                ),
                const Gap(6),
                _EvidenceBar(row: row),
              ],
            ),
          ),
      ],
    );
  }
}

/// Web `EvidenceValue`: result when checked, otherwise where it stands.
class _EvidenceValue extends StatelessWidget {
  const _EvidenceValue({required this.row});

  final TeachingStrategyEvidenceRow row;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final String title;
    final String? detail;
    final Color color;
    if (row.checks > 0) {
      title = '${row.successPercent ?? 0}%';
      detail = '${row.correct}/${row.checks} câu đúng';
      color = AppColors.textPrimary;
    } else if (row.uses > 0) {
      title = 'Chờ kiểm tra';
      detail = 'đã dùng ${row.uses} lần';
      color = _exploringText;
    } else {
      title = 'Chưa dùng';
      detail = null;
      color = AppColors.textSecondary;
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Text(
          title,
          style: textTheme.labelLarge?.copyWith(
            fontWeight: FontWeight.w700,
            color: color,
          ),
        ),
        if (detail != null)
          Text(
            detail,
            style: textTheme.labelSmall?.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
      ],
    );
  }
}

/// Web `.tsb-evidence__bar`: filled by success rate once checked, striped
/// amber while the strategy waits for its first check.
class _EvidenceBar extends StatelessWidget {
  const _EvidenceBar({required this.row});

  final TeachingStrategyEvidenceRow row;

  @override
  Widget build(BuildContext context) {
    const height = 6.0;
    if (row.checks == 0 && row.uses > 0) {
      return Container(
        height: height,
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(Radii.full),
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: const Alignment(-0.97, 1),
            tileMode: TileMode.repeated,
            colors: [
              _exploringBorder.withValues(alpha: 0.55),
              _exploringBorder.withValues(alpha: 0.55),
              _exploringBg,
              _exploringBg,
            ],
            stops: const [0, 0.5, 0.5, 1],
          ),
        ),
      );
    }
    final percent = row.checks > 0
        ? ((row.successPercent ?? 0).clamp(2, 100)) / 100
        : 0.0;
    return ClipRRect(
      borderRadius: BorderRadius.circular(Radii.full),
      child: LinearProgressIndicator(
        value: percent.toDouble(),
        minHeight: height,
        backgroundColor: AppColors.raised,
        color: row.provenBest ? AppColors.success : AppColors.info,
      ),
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
