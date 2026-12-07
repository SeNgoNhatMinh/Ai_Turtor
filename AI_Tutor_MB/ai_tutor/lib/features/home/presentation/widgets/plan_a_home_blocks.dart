import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:gap/gap.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../shared/models/course.dart';
import '../../../../shared/widgets/fpt_logo.dart';

/// Header Trang chủ: ảnh Cóc FPT tràn viền làm nền, logo + thông báo +
/// tài khoản đặt trên vùng trời trắng phía trên ảnh.
class PlanAHomeHero extends StatelessWidget {
  const PlanAHomeHero({super.key, this.action});

  final Widget? action;

  static const _bannerAsset = 'assets/images/home_hero_banner.png';
  static const _bannerAspectRatio = 1609 / 977;

  /// Phần thanh header chồng lên vùng trắng ở mép trên của ảnh.
  static const _headerOverlap = Insets.lg;
  static const _headerHeight = 48.0;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final topPad = MediaQuery.paddingOf(context).top + Insets.sm;
    final brand = Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        const FptLogo(height: 30, semanticLabel: 'Biểu trưng FPT'),
        const Gap(Insets.sm),
        Text(
          'AI Tutor',
          style: textTheme.titleMedium?.copyWith(
            color: AppColors.splashNavy,
            fontWeight: FontWeight.w800,
            fontSize: 15,
          ),
        ),
      ],
    );

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.dark,
      child: ColoredBox(
        color: AppColors.homeBgBottom,
        child: Stack(
          children: [
            Padding(
              padding: EdgeInsets.only(
                top: topPad + _headerHeight - _headerOverlap,
              ),
              child: AspectRatio(
                aspectRatio: _bannerAspectRatio,
                child: Image.asset(
                  _bannerAsset,
                  width: double.infinity,
                  fit: BoxFit.cover,
                  excludeFromSemantics: true,
                ),
              ),
            ),
            Positioned(
              top: topPad,
              left: Insets.screenH,
              right: Insets.screenH,
              child: ConstrainedBox(
                constraints: const BoxConstraints(minHeight: _headerHeight),
                child: Row(
                  children: [
                    Expanded(
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          alignment: Alignment.centerLeft,
                          child: brand,
                        ),
                      ),
                    ),
                    const Gap(Insets.sm),
                    if (action != null) action!,
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Search trắng bo góc — mockup: "Bạn muốn học gì hôm nay?"
class PlanASearchField extends StatelessWidget {
  const PlanASearchField({
    super.key,
    required this.hint,
    required this.controller,
    this.focusNode,
  });

  final String hint;
  final TextEditingController controller;
  final FocusNode? focusNode;

  @override
  Widget build(BuildContext context) {
    OutlineInputBorder border(Color color, {double width = 1}) {
      return OutlineInputBorder(
        borderRadius: BorderRadius.circular(Radii.lg),
        borderSide: BorderSide(color: color, width: width),
      );
    }

    return Semantics(
      textField: true,
      label: hint,
      child: SizedBox(
        height: 48,
        child: TextField(
          controller: controller,
          focusNode: focusNode,
          textInputAction: TextInputAction.search,
          decoration: InputDecoration(
            hintText: hint,
            hintStyle: Theme.of(
              context,
            ).textTheme.bodyMedium?.copyWith(color: AppColors.textSecondary),
            prefixIcon: const Icon(
              LucideIcons.search,
              size: 20,
              color: AppColors.textSecondary,
            ),
            suffixIcon: controller.text.isEmpty
                ? null
                : IconButton(
                    tooltip: 'Xóa tìm kiếm',
                    onPressed: controller.clear,
                    icon: const Icon(LucideIcons.x, size: 18),
                  ),
            filled: true,
            fillColor: AppColors.card,
            border: border(AppColors.loginFieldBorder),
            enabledBorder: border(AppColors.loginFieldBorder),
            focusedBorder: border(AppColors.loginAccent, width: 1.6),
            contentPadding: const EdgeInsets.symmetric(
              horizontal: Insets.md,
              vertical: Insets.md,
            ),
          ),
          style: Theme.of(context).textTheme.bodyMedium,
        ),
      ),
    );
  }
}

/// Stats 2 cột + icon + divider dọc — giống mockup trái.
class PlanAIconStats extends StatelessWidget {
  const PlanAIconStats({
    super.key,
    required this.questionsAsked,
    required this.questionsLabel,
    required this.courseCount,
    required this.coursesLabel,
  });

  final int questionsAsked;
  final String questionsLabel;
  final int courseCount;
  final String coursesLabel;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: Insets.screenH),
      child: Container(
        padding: const EdgeInsets.symmetric(
          horizontal: Insets.lg,
          vertical: Insets.md,
        ),
        decoration: BoxDecoration(
          color: AppColors.card,
          borderRadius: BorderRadius.circular(Radii.lg),
          border: Border.all(color: AppColors.borderHairline),
        ),
        child: IntrinsicHeight(
          child: Row(
            children: [
              Expanded(
                child: _StatCell(
                  icon: LucideIcons.messageCircle,
                  value: questionsAsked,
                  label: questionsLabel,
                  theme: textTheme,
                ),
              ),
              const VerticalDivider(
                width: 24,
                thickness: 1,
                color: AppColors.borderHairline,
              ),
              Expanded(
                child: _StatCell(
                  icon: LucideIcons.bookOpen,
                  value: courseCount,
                  label: coursesLabel,
                  theme: textTheme,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _StatCell extends StatelessWidget {
  const _StatCell({
    required this.icon,
    required this.value,
    required this.label,
    required this.theme,
  });

  final IconData icon;
  final int value;
  final String label;
  final TextTheme theme;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Icon(icon, size: 22, color: AppColors.fptBlue),
        const Gap(Insets.sm),
        Expanded(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                '$value',
                style: theme.titleLarge?.copyWith(
                  color: AppColors.textPrimary,
                  fontWeight: FontWeight.w800,
                  height: 1,
                ),
              ),
              const Gap(2),
              Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: theme.bodySmall?.copyWith(
                  color: AppColors.textSecondary,
                  fontWeight: FontWeight.w500,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class PlanACourseCard extends StatefulWidget {
  const PlanACourseCard({
    super.key,
    required this.course,
    required this.index,
    required this.onTap,
    this.selected = false,
    this.streakDays,
  });

  final Course course;
  final int index;
  final VoidCallback onTap;
  final bool selected;

  /// Chuỗi ngày học của môn; null khi số liệu chưa tải xong.
  final int? streakDays;

  @override
  State<PlanACourseCard> createState() => _PlanACourseCardState();
}

class _PlanACourseCardState extends State<PlanACourseCard> {
  /// Di chuột vào hoặc focus bằng bàn phím → viền xanh như ô tìm kiếm.
  bool _hovered = false;
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    final course = widget.course;
    final selected = widget.selected;
    final streakDays = widget.streakDays;
    final highlighted = _hovered || _focused;
    final textTheme = Theme.of(context).textTheme;
    final title = course.name.isNotEmpty ? course.name : course.code;
    final code = course.code.trim().isNotEmpty ? course.code.trim() : title;
    final name = course.name.trim();

    return Semantics(
      button: true,
      selected: selected,
      label: [
        '${course.code}, $title',
        if (streakDays != null) 'chuỗi $streakDays ngày học',
      ].join(', '),
      hint: 'Mở AI Tutor cho môn học này',
      child: Material(
        color: AppColors.card,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(Radii.lg),
          side: BorderSide(
            color: highlighted
                ? AppColors.loginAccent
                : AppColors.loginFieldBorder,
            width: highlighted ? 1.6 : 1,
          ),
        ),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: widget.onTap,
          onHover: (value) => setState(() => _hovered = value),
          onFocusChange: (value) => setState(() => _focused = value),
          child: Padding(
            padding: const EdgeInsets.all(Insets.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        code,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: textTheme.titleSmall?.copyWith(
                          color: AppColors.loginNavy,
                          fontWeight: FontWeight.w800,
                        ),
                      ),
                    ),
                    const Gap(Insets.xs),
                    ExcludeSemantics(
                      child: _CourseStreakBadge(days: streakDays),
                    ),
                  ],
                ),
                if (name.isNotEmpty && name != code) ...[
                  const Gap(Insets.xs),
                  Text(
                    name,
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                      height: 1.35,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _CourseStreakBadge extends StatelessWidget {
  const _CourseStreakBadge({required this.days});

  final int? days;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: Insets.sm,
        vertical: Insets.xs,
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
            size: 14,
            color: AppColors.accentStrong,
          ),
          const Gap(2),
          Text(
            days == null ? '—' : '$days',
            style: Theme.of(context).textTheme.labelMedium?.copyWith(
              color: AppColors.accentStrong,
              fontWeight: FontWeight.w800,
            ),
          ),
        ],
      ),
    );
  }
}

class PlanAQuickAction {
  const PlanAQuickAction({
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.color,
    required this.onTap,
  });

  final String title;
  final String subtitle;
  final IconData icon;
  final Color color;
  final VoidCallback onTap;
}

/// Lối tắt student — đồng bộ web dashboard quick grid.
class PlanAQuickActions extends StatelessWidget {
  const PlanAQuickActions({
    super.key,
    required this.actions,
    this.title = 'Tiện ích học tập',
  });

  final List<PlanAQuickAction> actions;
  final String title;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: Insets.screenH),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              color: AppColors.primary,
              fontWeight: FontWeight.w700,
            ),
          ),
          const Gap(Insets.sm),
          LayoutBuilder(
            builder: (context, constraints) {
              final textScale = MediaQuery.textScalerOf(
                context,
              ).scale(1).clamp(1.0, 2.0);
              final itemHeight = 126 + ((textScale - 1) * 34);

              return GridView.builder(
                shrinkWrap: true,
                physics: const NeverScrollableScrollPhysics(),
                itemCount: actions.length,
                gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                  crossAxisCount: actions.length == 1 ? 1 : 2,
                  mainAxisExtent: itemHeight,
                  crossAxisSpacing: Insets.sm,
                  mainAxisSpacing: Insets.sm,
                ),
                itemBuilder: (context, index) {
                  final action = actions[index];
                  return Semantics(
                    button: true,
                    label: action.title,
                    hint: action.subtitle,
                    child: Material(
                      color: action.color.withValues(alpha: 0.08),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(Radii.lg),
                        side: const BorderSide(color: AppColors.borderHairline),
                      ),
                      clipBehavior: Clip.antiAlias,
                      child: InkWell(
                        onTap: action.onTap,
                        child: Padding(
                          padding: const EdgeInsets.all(Insets.md),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Container(
                                width: 42,
                                height: 42,
                                alignment: Alignment.center,
                                decoration: BoxDecoration(
                                  color: AppColors.card.withValues(alpha: 0.92),
                                  borderRadius: BorderRadius.circular(Radii.md),
                                ),
                                child: Icon(
                                  action.icon,
                                  color: action.color,
                                  size: 22,
                                ),
                              ),
                              const Gap(Insets.sm),
                              Text(
                                action.title,
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: Theme.of(context).textTheme.labelLarge
                                    ?.copyWith(
                                      color: AppColors.primary,
                                      fontWeight: FontWeight.w800,
                                    ),
                              ),
                              const Gap(Insets.xs),
                              Expanded(
                                child: Text(
                                  action.subtitle,
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                  style: Theme.of(context).textTheme.bodySmall
                                      ?.copyWith(
                                        color: AppColors.textSecondary,
                                        fontWeight: FontWeight.w500,
                                      ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  );
                },
              );
            },
          ),
        ],
      ),
    );
  }
}
