import 'package:flutter/material.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:flutter_hooks/flutter_hooks.dart';
import 'package:gap/gap.dart';
import 'package:go_router/go_router.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../core/network/exceptions.dart';
import '../../../core/router/routes.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_motion.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../l10n/app_localizations.dart';
import '../../../shared/models/course.dart';
import '../../../shared/widgets/widgets.dart';
import '../../auth/application/auth_controller.dart';
import '../../courses/application/courses_controller.dart';
import '../../learning/application/learning_progress_controller.dart';
import '../../notifications/application/notifications_controller.dart';
import '../../profile/presentation/profile_screen.dart' show profileInitials;
import '../application/home_controller.dart';
import 'widgets/plan_a_home_blocks.dart';

/// Số môn hiện sẵn trên Trang chủ trước khi bấm "Xem thêm".
const _collapsedCourseCount = 6;

class StudentHomeScreen extends HookConsumerWidget {
  const StudentHomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context)!;
    final home = ref.watch(homeControllerProvider);
    final notificationCount = ref.watch(notificationCountProvider);
    final overviewStats = ref.watch(studentOverviewStatsProvider).valueOrNull;

    final searchController = useTextEditingController();
    final searchFocusNode = useFocusNode();
    final searchQuery = useState('');
    final showAllCourses = useState(false);
    final scrollController = useScrollController();
    final reduceMotion = MediaQuery.disableAnimationsOf(context);
    final motionDuration = reduceMotion ? Duration.zero : Motion.base;

    // Quay lại tab: hiện ngay dữ liệu đã có, rồi làm mới ngầm (không skeleton).
    useEffect(() {
      if (ref.read(homeControllerProvider).hasValue) {
        Future.microtask(() {
          if (!context.mounted) return;
          ref.invalidate(homeControllerProvider);
          ref.invalidate(studentOverviewStatsProvider);
        });
      }
      return null;
    }, const []);

    useListenable(searchController);
    useEffect(() {
      void listener() => searchQuery.value = searchController.text;
      searchController.addListener(listener);
      return () => searchController.removeListener(listener);
    }, [searchController]);

    List<Course> filterCourses(List<Course> courses) {
      final q = searchQuery.value.trim().toLowerCase();
      final enrolled = courses.where((c) => c.status != 'COMPLETED').toList();
      if (q.isEmpty) return enrolled;
      return enrolled
          .where(
            (c) =>
                c.code.toLowerCase().contains(q) ||
                c.name.toLowerCase().contains(q) ||
                (c.className?.toLowerCase().contains(q) ?? false),
          )
          .toList();
    }

    void onCourseCardTap(Course course) {
      ref.read(selectedCourseProvider.notifier).state = course;
      context.go(AppRoutes.studentTutor);
    }

    return home.when(
      loading: () => const LoadingSkeleton(itemCount: 4),
      error: (error, _) => ErrorState(
        message: describeError(error),
        onRetry: () => ref.invalidate(homeControllerProvider),
      ),
      data: (data) {
        final filteredCourses = filterCourses(data.courses);
        final enrolledCourses = data.courses
            .where((course) => course.status != 'COMPLETED')
            .toList();
        final selectedCourse = ref.watch(selectedCourseProvider);
        final activeCourse =
            selectedCourse != null && enrolledCourses.contains(selectedCourse)
            ? selectedCourse
            : (enrolledCourses.isEmpty ? null : enrolledCourses.first);
        final session = ref.read(authControllerProvider).valueOrNull;
        // Môn đang học / vừa mở lên đầu; mặc định chỉ hiện 6 môn.
        final orderedCourses = [
          if (activeCourse != null && filteredCourses.contains(activeCourse))
            activeCourse,
          ...filteredCourses.where((course) => course != activeCourse),
        ];
        final isSearching = searchQuery.value.trim().isNotEmpty;
        final canCollapse =
            !isSearching && orderedCourses.length > _collapsedCourseCount;
        final visibleCourses = canCollapse && !showAllCourses.value
            ? orderedCourses.take(_collapsedCourseCount).toList()
            : orderedCourses;
        return RefreshIndicator(
          color: AppColors.fptOrange,
          onRefresh: () {
            ref.invalidate(studentOverviewStatsProvider);
            return ref.refresh(homeControllerProvider.future);
          },
          child: CustomScrollView(
            controller: scrollController,
            physics: const AlwaysScrollableScrollPhysics(
              parent: BouncingScrollPhysics(),
            ),
            slivers: [
              SliverToBoxAdapter(
                child:
                    Column(
                          children: [
                            PlanAHomeHero(
                              action: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  _HeroBell(
                                    count: notificationCount,
                                    onTap: () =>
                                        context.push(AppRoutes.notifications),
                                  ),
                                  const Gap(Insets.sm),
                                  _HeroAccountAvatar(
                                    fullName: session?.fullName ?? '',
                                    avatarUrl: session?.avatarUrl,
                                    onTap: () =>
                                        context.go(AppRoutes.studentProfile),
                                  ),
                                ],
                              ),
                            ),
                          ],
                        )
                        .animate()
                        .fadeIn(duration: motionDuration)
                        .slideY(
                          begin: 0.03,
                          end: 0,
                          curve: Curves.easeOutCubic,
                        ),
              ),
              const SliverToBoxAdapter(child: Gap(Insets.md)),
              SliverToBoxAdapter(
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: Insets.screenH,
                  ),
                  child: PlanASearchField(
                    hint: 'Tìm theo tên môn, mã môn hoặc lớp',
                    controller: searchController,
                    focusNode: searchFocusNode,
                  ),
                ),
              ),
              const SliverToBoxAdapter(child: Gap(Insets.lg)),
              SliverToBoxAdapter(
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: Insets.screenH,
                  ),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.baseline,
                    textBaseline: TextBaseline.alphabetic,
                    children: [
                      Expanded(
                        child: Semantics(
                          header: true,
                          child: Text(
                            'Môn học của tôi',
                            style: Theme.of(context).textTheme.titleMedium
                                ?.copyWith(
                                  color: AppColors.textPrimary,
                                  fontWeight: FontWeight.w800,
                                ),
                          ),
                        ),
                      ),
                      const Gap(Insets.sm),
                      Text(
                        '${enrolledCourses.length} môn đang tham gia',
                        style: Theme.of(context).textTheme.bodySmall?.copyWith(
                          color: AppColors.loginAccent,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              const SliverToBoxAdapter(child: Gap(Insets.md)),
              if (filteredCourses.isEmpty)
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: Insets.screenH,
                    ),
                    child: EmptyState(
                      title: l10n.emptyCoursesTitle,
                      message: searchQuery.value.trim().isNotEmpty
                          ? 'Không tìm thấy môn phù hợp với từ khóa.'
                          : l10n.emptyCoursesMessage,
                      ctaLabel: l10n.refresh,
                      onCta: () => ref.invalidate(homeControllerProvider),
                    ),
                  ),
                )
              else
                SliverPadding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: Insets.screenH,
                  ),
                  // Hàng 2 môn; mỗi hàng cao theo tên môn dài nhất để tên
                  // xuống dòng đầy đủ, hai thẻ trong hàng luôn bằng nhau.
                  sliver: SliverList.separated(
                    itemCount: (visibleCourses.length + 1) ~/ 2,
                    separatorBuilder: (_, __) => const Gap(Insets.md),
                    itemBuilder: (context, row) {
                      Widget cell(int index) {
                        if (index >= visibleCourses.length) {
                          return const SizedBox.shrink();
                        }
                        final course = visibleCourses[index];
                        return PlanACourseCard(
                          course: course,
                          index: index,
                          selected: course == activeCourse,
                          streakDays: overviewStats?.streakForCourse(course.id),
                          onTap: () => onCourseCardTap(course),
                        );
                      }

                      return IntrinsicHeight(
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Expanded(child: cell(row * 2)),
                                const Gap(Insets.md),
                                Expanded(child: cell(row * 2 + 1)),
                              ],
                            ),
                          )
                          .animate(
                            delay: reduceMotion
                                ? Duration.zero
                                : (60 * row).clamp(0, 200).ms,
                          )
                          .fadeIn(duration: motionDuration)
                          .slideY(
                            begin: 0.06,
                            end: 0,
                            curve: Curves.easeOutCubic,
                          );
                    },
                  ),
                ),
              if (canCollapse)
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.only(top: Insets.sm),
                    child: Center(
                      child: TextButton.icon(
                        onPressed: () =>
                            showAllCourses.value = !showAllCourses.value,
                        style: TextButton.styleFrom(
                          foregroundColor: AppColors.textPrimary,
                          minimumSize: const Size(48, 48),
                        ),
                        iconAlignment: IconAlignment.end,
                        icon: Icon(
                          showAllCourses.value
                              ? LucideIcons.chevronUp
                              : LucideIcons.chevronDown,
                          size: 18,
                        ),
                        label: Text(
                          showAllCourses.value ? 'Thu gọn' : 'Xem thêm',
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                      ),
                    ),
                  ),
                ),
              const SliverToBoxAdapter(child: Gap(Insets.xxxl)),
            ],
          ),
        );
      },
    );
  }
}

class _HeroBell extends StatelessWidget {
  const _HeroBell({required this.count, required this.onTap});

  final int count;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return IconButton(
      onPressed: onTap,
      tooltip: count > 0 ? '$count thông báo chưa đọc' : 'Thông báo',
      padding: EdgeInsets.zero,
      constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
      visualDensity: VisualDensity.compact,
      style: IconButton.styleFrom(
        backgroundColor: AppColors.card,
        highlightColor: Colors.black12,
        elevation: 0,
      ),
      icon: Stack(
        clipBehavior: Clip.none,
        alignment: Alignment.center,
        children: [
          const Icon(LucideIcons.bell, size: 24, color: AppColors.primary),
          if (count > 0)
            Positioned(
              right: -7,
              top: -7,
              child: Container(
                constraints: const BoxConstraints(minWidth: 19, minHeight: 19),
                padding: const EdgeInsets.symmetric(horizontal: 4),
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  color: AppColors.accentDark,
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Text(
                  count > 99 ? '99+' : '$count',
                  style: Theme.of(context).textTheme.labelSmall?.copyWith(
                    color: Colors.white,
                    fontWeight: FontWeight.w700,
                    fontSize: 11,
                    height: 1,
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

/// Avatar tài khoản đang đăng nhập (chữ viết tắt hoặc ảnh), chạm để mở Hồ sơ.
class _HeroAccountAvatar extends StatelessWidget {
  const _HeroAccountAvatar({
    required this.fullName,
    required this.avatarUrl,
    required this.onTap,
  });

  final String fullName;
  final String? avatarUrl;
  final VoidCallback onTap;

  static const _size = 48.0;

  @override
  Widget build(BuildContext context) {
    final url = (avatarUrl ?? '').trim();
    final initials = Text(
      profileInitials(fullName),
      style: Theme.of(context).textTheme.titleSmall?.copyWith(
        color: Colors.white,
        fontWeight: FontWeight.w800,
      ),
    );
    final label = fullName.trim().isEmpty
        ? 'Tài khoản'
        : 'Tài khoản: ${fullName.trim()}';

    return Tooltip(
      message: label,
      child: Semantics(
        button: true,
        label: label,
        excludeSemantics: true,
        child: Material(
          color: AppColors.loginAccent,
          shape: const CircleBorder(),
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: onTap,
            child: SizedBox(
              width: _size,
              height: _size,
              child: url.isEmpty
                  ? Center(child: initials)
                  : Image.network(
                      url,
                      fit: BoxFit.cover,
                      errorBuilder: (_, __, ___) => Center(child: initials),
                    ),
            ),
          ),
        ),
      ),
    );
  }
}
