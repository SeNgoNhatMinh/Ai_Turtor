import 'package:flutter/material.dart';
import 'package:gap/gap.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../../core/network/exceptions.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../shared/models/student_overview_stats.dart';
import '../../../../shared/widgets/widgets.dart';

/// Phần số liệu giống trang Tổng quan trên web: chuỗi học 7 ngày,
/// 4 thẻ số và biểu đồ hoạt động học tập.
class OverviewStatsSection extends StatelessWidget {
  const OverviewStatsSection({
    super.key,
    required this.stats,
    required this.onRetry,
  });

  final AsyncValue<StudentOverviewStats> stats;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    if (stats.hasError && !stats.hasValue) {
      return PlugProCard(
        child: Row(
          children: [
            const Icon(LucideIcons.cloudOff, color: AppColors.error, size: 20),
            const Gap(Insets.md),
            Expanded(
              child: Text(
                'Không tải được số liệu: ${describeError(stats.error!)}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ),
            TextButton(onPressed: onRetry, child: const Text('Thử lại')),
          ],
        ),
      );
    }

    final data = stats.valueOrNull;
    final ready = data != null;
    final summary = data?.summary ?? const OverviewSummary();
    final week = (data?.week.isNotEmpty ?? false) ? data!.week : _fallbackWeek();

    String count(int value) => ready ? '$value' : '—';
    final average = summary.averageQuizPercent;
    final averageText = !ready
        ? '—'
        : average == null
        ? 'Chưa có'
        : '${average.round()}%';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _StreakCard(summary: summary, week: week, ready: ready),
        const Gap(Insets.md),
        Row(
          children: [
            Expanded(
              child: _MetricCard(
                icon: LucideIcons.messageCircle,
                value: count(summary.askCount),
                label: 'Phiên hỏi AI',
                color: AppColors.fptBlue,
                background: AppColors.infoBg,
              ),
            ),
            const Gap(Insets.md),
            Expanded(
              child: _MetricCard(
                icon: LucideIcons.clipboardCheck,
                value: count(summary.quizAttemptCount),
                label: 'Lượt làm quiz',
                color: AppColors.accentStrong,
                background: AppColors.accentWash,
              ),
            ),
          ],
        ),
        const Gap(Insets.md),
        Row(
          children: [
            Expanded(
              child: _MetricCard(
                icon: LucideIcons.gauge,
                value: averageText,
                label: 'Điểm quiz trung bình',
                color: AppColors.success,
                background: AppColors.successBg,
              ),
            ),
            const Gap(Insets.md),
            Expanded(
              child: _MetricCard(
                icon: LucideIcons.graduationCap,
                value: count(summary.activeCourseCount),
                label: 'Môn đã hoạt động',
                color: AppColors.purple,
                background: AppColors.purpleBg,
              ),
            ),
          ],
        ),
        const Gap(Insets.md),
        _WeeklyActivityChart(week: week, ready: ready),
      ],
    );
  }
}

const _weekdayLabels = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

List<OverviewDay> _fallbackWeek() {
  final today = DateTime.now();
  return List.generate(7, (index) {
    final date = today.subtract(Duration(days: 6 - index));
    return OverviewDay(
      date: date.toIso8601String().substring(0, 10),
      label: _weekdayLabels[date.weekday - 1],
    );
  });
}

class _StreakCard extends StatelessWidget {
  const _StreakCard({
    required this.summary,
    required this.week,
    required this.ready,
  });

  final OverviewSummary summary;
  final List<OverviewDay> week;
  final bool ready;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final streak = summary.streakDays;
    final title = !ready
        ? 'Đang tải chuỗi học'
        : streak > 0
        ? 'Chuỗi $streak ngày'
        : 'Chưa có chuỗi học';

    return PlugProCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      style: textTheme.bodyMedium?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const Gap(Insets.xs),
                    Text(
                      ready ? '${summary.studyDayCount} ngày học' : '— ngày học',
                      style: textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ],
                ),
              ),
              Semantics(
                label: 'Chuỗi học ${ready ? streak : 0} ngày',
                excludeSemantics: true,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: Insets.md,
                    vertical: Insets.sm,
                  ),
                  decoration: BoxDecoration(
                    color: AppColors.accentWash,
                    borderRadius: BorderRadius.circular(Radii.full),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(
                        LucideIcons.flame,
                        size: 16,
                        color: AppColors.accentStrong,
                      ),
                      const Gap(Insets.xs),
                      Text(
                        ready ? '$streak' : '—',
                        style: textTheme.labelLarge?.copyWith(
                          color: AppColors.accentStrong,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
          const Gap(Insets.lg),
          Row(
            children: [
              for (final day in week)
                Expanded(
                  child: Semantics(
                    label:
                        '${day.label}: ${day.active ? 'có học' : 'không học'}',
                    excludeSemantics: true,
                    child: Column(
                      children: [
                        Text(
                          day.label,
                          style: textTheme.bodySmall?.copyWith(
                            fontWeight: FontWeight.w700,
                            color: day.active
                                ? AppColors.accentStrong
                                : AppColors.textSecondary,
                          ),
                        ),
                        const Gap(Insets.sm),
                        Container(
                          width: 28,
                          height: 28,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            color: day.active
                                ? AppColors.fptOrange
                                : AppColors.raised,
                            border: day.active
                                ? null
                                : Border.all(color: AppColors.borderHairline),
                          ),
                          child: day.active
                              ? const Icon(
                                  LucideIcons.check,
                                  size: 14,
                                  color: Colors.white,
                                )
                              : null,
                        ),
                      ],
                    ),
                  ),
                ),
            ],
          ),
        ],
      ),
    );
  }
}

class _MetricCard extends StatelessWidget {
  const _MetricCard({
    required this.icon,
    required this.value,
    required this.label,
    required this.color,
    required this.background,
  });

  final IconData icon;
  final String value;
  final String label;
  final Color color;
  final Color background;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Semantics(
      label: '$label: $value',
      excludeSemantics: true,
      child: PlugProCard(
        padding: const EdgeInsets.all(Insets.md),
        child: Row(
          children: [
            Container(
              width: 40,
              height: 40,
              decoration: BoxDecoration(
                color: background,
                borderRadius: BorderRadius.circular(Radii.md),
              ),
              child: Icon(icon, size: 20, color: color),
            ),
            const Gap(Insets.md),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    value,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.titleLarge?.copyWith(
                      fontWeight: FontWeight.w800,
                      height: 1.1,
                    ),
                  ),
                  const Gap(2),
                  Text(
                    label,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                      fontWeight: FontWeight.w600,
                      height: 1.25,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _WeeklyActivityChart extends StatelessWidget {
  const _WeeklyActivityChart({required this.week, required this.ready});

  final List<OverviewDay> week;
  final bool ready;

  static const _plotHeight = 130.0;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    var maxValue = 1;
    for (final day in week) {
      if (day.questionCount > maxValue) maxValue = day.questionCount;
      if (day.quizQuestionCount > maxValue) maxValue = day.quizQuestionCount;
    }
    final hasActivity = week.any((day) => day.activityCount > 0);

    double barHeight(int value) {
      if (value <= 0) return 0;
      final ratio = (value / maxValue).clamp(0.08, 1.0);
      return _plotHeight * ratio;
    }

    return PlugProCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                LucideIcons.chartColumn,
                size: 14,
                color: AppColors.textSecondary,
              ),
              const Gap(Insets.xs),
              Text(
                '7 ngày gần nhất',
                style: textTheme.bodySmall?.copyWith(
                  color: AppColors.textSecondary,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ],
          ),
          const Gap(Insets.xs),
          Semantics(
            header: true,
            child: Text(
              'Hoạt động học tập',
              style: textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.w800,
                color: AppColors.textPrimary,
              ),
            ),
          ),
          const Gap(Insets.sm),
          const Row(
            children: [
              _LegendDot(color: AppColors.fptBlue, label: 'Câu hỏi AI'),
              Gap(Insets.lg),
              _LegendDot(color: AppColors.fptOrange, label: 'Câu quiz'),
            ],
          ),
          const Gap(Insets.lg),
          SizedBox(
            height: _plotHeight,
            child: Stack(
              children: [
                Row(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    for (final day in week)
                      Expanded(
                        child: Semantics(
                          label:
                              '${day.label}: ${day.questionCount} câu hỏi AI, '
                              '${day.quizQuestionCount} câu quiz',
                          excludeSemantics: true,
                          child: Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            crossAxisAlignment: CrossAxisAlignment.end,
                            children: [
                              _Bar(
                                height: barHeight(day.questionCount),
                                color: AppColors.fptBlue,
                              ),
                              const Gap(3),
                              _Bar(
                                height: barHeight(day.quizQuestionCount),
                                color: AppColors.fptOrange,
                              ),
                            ],
                          ),
                        ),
                      ),
                  ],
                ),
                if (ready && !hasActivity)
                  Center(
                    child: Text(
                      'Chưa có hoạt động trong 7 ngày gần đây.',
                      textAlign: TextAlign.center,
                      style: textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                  ),
              ],
            ),
          ),
          const Divider(height: Insets.lg),
          ExcludeSemantics(
            child: Row(
              children: [
                for (final day in week)
                  Expanded(
                    child: Text(
                      day.label,
                      textAlign: TextAlign.center,
                      style: textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Bar extends StatelessWidget {
  const _Bar({required this.height, required this.color});

  final double height;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return AnimatedContainer(
      duration: MediaQuery.disableAnimationsOf(context)
          ? Duration.zero
          : const Duration(milliseconds: 300),
      curve: Curves.easeOutCubic,
      width: 10,
      height: height,
      decoration: BoxDecoration(
        color: color,
        borderRadius: const BorderRadius.vertical(top: Radius.circular(5)),
      ),
    );
  }
}

class _LegendDot extends StatelessWidget {
  const _LegendDot({required this.color, required this.label});

  final Color color;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 10,
          height: 10,
          decoration: BoxDecoration(color: color, shape: BoxShape.circle),
        ),
        const Gap(Insets.xs),
        Text(
          label,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
      ],
    );
  }
}
