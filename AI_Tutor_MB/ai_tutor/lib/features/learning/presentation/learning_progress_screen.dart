import 'package:flutter/material.dart';
import 'package:gap/gap.dart';
import 'package:go_router/go_router.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../core/network/exceptions.dart';
import '../../../core/router/routes.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_radius.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../l10n/app_localizations.dart';
import '../../../shared/models/course.dart';
import '../../../shared/widgets/widgets.dart';
import '../../courses/application/courses_controller.dart';
import '../application/learning_progress_controller.dart';
import 'widgets/overview_stats_section.dart';

class LearningProgressScreen extends HookConsumerWidget {
  const LearningProgressScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context)!;
    final courses = ref.watch(coursesControllerProvider);
    final selected = ref.watch(selectedCourseProvider);

    return courses.when(
      loading: () => const Scaffold(body: LoadingSkeleton(itemCount: 4)),
      error: (error, _) => Scaffold(
        body: ErrorState(
          message: describeError(error),
          onRetry: () => ref.invalidate(coursesControllerProvider),
        ),
      ),
      data: (items) {
        final unique = _uniqueCourses(items);
        if (unique.isEmpty) {
          return Scaffold(
            body: EmptyState(
              title: l10n.emptyCoursesTitle,
              message: l10n.emptyCoursesMessage,
              ctaLabel: l10n.refresh,
              onCta: () => ref.invalidate(coursesControllerProvider),
            ),
          );
        }

        final active = _resolveActiveCourse(unique, selected);
        if (selected == null || selected.selectionKey != active.selectionKey) {
          WidgetsBinding.instance.addPostFrameCallback((_) {
            ref.read(selectedCourseProvider.notifier).state = active;
          });
        }

        final progress = ref.watch(learningProgressProvider(active.id));

        return Scaffold(
          backgroundColor: Colors.transparent,
          appBar: FptAppBar(
            title: 'Tiến độ học tập',
            // Là tab chính thì không có nút back; mở từ màn khác thì có.
            automaticallyImplyLeading: false,
            leading: context.canPop()
                ? IconButton(
                    tooltip: MaterialLocalizations.of(
                      context,
                    ).backButtonTooltip,
                    icon: const Icon(LucideIcons.arrowLeft),
                    onPressed: () => context.pop(),
                  )
                : null,
          ),
          body: progress.when(
            loading: () => const LoadingSkeleton(itemCount: 5),
            error: (error, _) => ErrorState(
              message: describeError(error),
              onRetry: () =>
                  ref.invalidate(learningProgressProvider(active.id)),
            ),
            data: (data) {
              return RefreshIndicator(
                color: AppColors.loginAccent,
                onRefresh: () {
                  ref.invalidate(studentOverviewStatsProvider);
                  return ref.refresh(
                    learningProgressProvider(active.id).future,
                  );
                },
                child: Column(
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                        Insets.screenH,
                        Insets.md,
                        Insets.screenH,
                        Insets.sm,
                      ),
                      child: _CoursePicker(
                        courses: unique,
                        value: active,
                        onChanged: (course) {
                          ref.read(selectedCourseProvider.notifier).state =
                              course;
                        },
                      ),
                    ),
                    Expanded(
                      child: _OverviewTab(course: active, data: data),
                    ),
                  ],
                ),
              );
            },
          ),
        );
      },
    );
  }

  List<Course> _uniqueCourses(List<Course> courses) {
    final unique = <Course>[];
    final seen = <String>{};
    for (final course in courses) {
      if (seen.add(course.selectionKey)) unique.add(course);
    }
    return unique;
  }

  Course _resolveActiveCourse(List<Course> courses, Course? selected) {
    if (selected != null &&
        courses.any((c) => c.selectionKey == selected.selectionKey)) {
      return courses.firstWhere((c) => c.selectionKey == selected.selectionKey);
    }
    return courses.first;
  }
}

class _OverviewTab extends ConsumerWidget {
  const _OverviewTab({required this.course, required this.data});

  final Course course;
  final LearningProgressData data;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final overview = ref.watch(studentOverviewStatsProvider);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        Insets.screenH,
        Insets.lg,
        Insets.screenH,
        Insets.xxxl,
      ),
      children: [
        OverviewStatsSection(
          stats: overview,
          onRetry: () => ref.invalidate(studentOverviewStatsProvider),
        ),
        if (data.dashboard.upcomingAssignments.isNotEmpty) ...[
          const Gap(Insets.lg),
          const PlugProSectionHeader(title: 'Việc cần làm tiếp theo'),
          const Gap(Insets.sm),
          ...data.dashboard.upcomingAssignments
              .take(4)
              .map(
                (title) => Padding(
                  padding: const EdgeInsets.only(bottom: Insets.sm),
                  child: PlugProCard(
                    onTap: () => context.push(AppRoutes.studentMaterials),
                    child: Row(
                      children: [
                        const Icon(
                          LucideIcons.clipboardList,
                          size: 18,
                          color: AppColors.fptOrange,
                        ),
                        const Gap(Insets.md),
                        Expanded(child: Text(title)),
                      ],
                    ),
                  ),
                ),
              ),
        ],
      ],
    );
  }
}

class _CoursePicker extends StatelessWidget {
  const _CoursePicker({
    required this.courses,
    required this.value,
    required this.onChanged,
  });

  final List<Course> courses;
  final Course value;
  final ValueChanged<Course> onChanged;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: Insets.lg),
      decoration: BoxDecoration(
        color: AppColors.card,
        borderRadius: BorderRadius.circular(Radii.lg),
        border: Border.all(color: AppColors.loginFieldBorder),
      ),
      child: DropdownButtonHideUnderline(
        child: DropdownButton<Course>(
          value: value,
          isExpanded: true,
          items: courses
              .map(
                (course) => DropdownMenuItem(
                  value: course,
                  child: Text(
                    course.name.isNotEmpty
                        ? '${course.code} — ${course.name}'
                        : course.code,
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
              )
              .toList(),
          onChanged: (course) {
            if (course != null) onChanged(course);
          },
        ),
      ),
    );
  }
}
