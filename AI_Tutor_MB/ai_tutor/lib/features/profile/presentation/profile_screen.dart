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
import '../../../shared/widgets/widgets.dart';
import '../../auth/application/auth_controller.dart';
import '../../escalation/application/escalation_controller.dart';
import '../application/profile_controller.dart';

/// Màn Hồ sơ — bố cục dạng danh sách cài đặt (thẻ người dùng + các nhóm),
/// màu nhấn lấy theo màn login (xanh FPT).
class ProfileScreen extends ConsumerWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context)!;
    final session = ref.watch(authControllerProvider).valueOrNull;
    final profileAsync = ref.watch(profileControllerProvider);
    final chatUnread = ref.watch(chatUnreadProvider).valueOrNull ?? 0;
    return Scaffold(
      backgroundColor: AppColors.card,
      body: profileAsync.when(
        loading: () => const LoadingSkeleton(itemCount: 5),
        error: (error, _) => ErrorState(
          message: describeError(error),
          onRetry: () => ref.invalidate(profileControllerProvider),
        ),
        data: (profile) {
          final displayName = profile.fullName.isNotEmpty
              ? profile.fullName
              : (session?.fullName ?? '—');
          final email = (profile.email ?? '').trim();
          final subtitle = email.isNotEmpty
              ? email
              : _studentCode(profile.userId, profile.email);

          return RefreshIndicator(
            color: AppColors.loginAccent,
            onRefresh: () => ref.refresh(profileControllerProvider.future),
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: EdgeInsets.fromLTRB(
                Insets.lg,
                MediaQuery.paddingOf(context).top + Insets.md,
                Insets.lg,
                Insets.xxxl,
              ),
              children: [
                _ProfileHeaderCard(
                  name: displayName,
                  subtitle: subtitle,
                  avatarUrl: profile.avatarUrl,
                  onTap: () => context.push(AppRoutes.editProfile),
                ),
                const Gap(Insets.xl),
                const _SectionLabel('Tài khoản'),
                _ProfileRow(
                  icon: LucideIcons.user,
                  title: 'Thông tin cá nhân',
                  subtitle: 'Tên, ảnh đại diện',
                  onTap: () => context.push(AppRoutes.editProfile),
                ),
                _ProfileRow(
                  icon: LucideIcons.lock,
                  title: l10n.changePasswordTitle,
                  subtitle: 'Cập nhật mật khẩu đăng nhập',
                  showDivider: false,
                  onTap: () => context.push(AppRoutes.changePassword),
                ),
                const Gap(Insets.lg),
                const _SectionLabel('Học tập'),
                _ProfileRow(
                  icon: LucideIcons.messagesSquare,
                  title: l10n.liveChatTitle,
                  subtitle: 'Hỏi đáp trực tiếp với giảng viên',
                  badgeCount: chatUnread,
                  showDivider: false,
                  onTap: () => context.push(AppRoutes.escalationHistory),
                ),
                const Gap(Insets.lg),
                const _SectionLabel('Hoạt động'),
                _ProfileRow(
                  icon: LucideIcons.bell,
                  title: l10n.notificationsTitle,
                  subtitle: 'Xem các thông báo mới của bạn',
                  onTap: () => context.push(AppRoutes.notifications),
                ),
                _ProfileRow(
                  icon: LucideIcons.circleHelp,
                  title: l10n.profileHelpFeedback,
                  subtitle: 'Gửi góp ý hoặc báo lỗi',
                  showDivider: false,
                  onTap: () {
                    ScaffoldMessenger.of(context).showSnackBar(
                      SnackBar(content: Text(l10n.profileHelpComingSoon)),
                    );
                  },
                ),
                const Gap(Insets.lg),
                const _SectionLabel('Phiên đăng nhập'),
                _ProfileRow(
                  icon: LucideIcons.logOut,
                  title: l10n.logout,
                  isDestructive: true,
                  showDivider: false,
                  onTap: () async {
                    await ref.read(authControllerProvider.notifier).logout();
                    if (context.mounted) context.go(AppRoutes.login);
                  },
                ),
                const Gap(Insets.xxl),
                const _AppFooter(),
              ],
            ),
          );
        },
      ),
    );
  }

  String _studentCode(String userId, String? email) {
    if (email != null && email.contains('@')) {
      final local = email.split('@').first.toUpperCase();
      if (local.length >= 4) return local;
    }
    if (userId.length >= 8) return userId.substring(0, 8).toUpperCase();
    return userId.toUpperCase();
  }
}

/// Chữ cái đầu của họ và tên cuối, vd. "Võ Hoàng Đan" → "VĐ".
String profileInitials(String name) {
  final parts = name
      .trim()
      .split(RegExp(r'\s+'))
      .where((p) => p.isNotEmpty && p != '—')
      .toList();
  if (parts.isEmpty) return '?';
  if (parts.length == 1) return parts.first.characters.first.toUpperCase();
  return (parts.first.characters.first + parts.last.characters.first)
      .toUpperCase();
}

class _ProfileHeaderCard extends StatelessWidget {
  const _ProfileHeaderCard({
    required this.name,
    required this.subtitle,
    required this.avatarUrl,
    required this.onTap,
  });

  final String name;
  final String subtitle;
  final String? avatarUrl;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final url = (avatarUrl ?? '').trim();
    final initials = Text(
      profileInitials(name),
      style: textTheme.titleMedium?.copyWith(
        color: Colors.white,
        fontWeight: FontWeight.w800,
      ),
    );

    return Material(
      color: AppColors.card,
      borderRadius: BorderRadius.circular(Radii.xl),
      elevation: 0,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(Radii.xl),
        child: Ink(
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(Radii.xl),
            border: Border.all(color: AppColors.borderHairline),
            boxShadow: const [
              BoxShadow(
                color: Color(0x140066B3),
                blurRadius: 18,
                offset: Offset(0, 6),
              ),
            ],
          ),
          padding: const EdgeInsets.all(Insets.lg),
          child: Row(
            children: [
              ExcludeSemantics(
                child: Container(
                  width: 56,
                  height: 56,
                  alignment: Alignment.center,
                  decoration: const BoxDecoration(
                    color: AppColors.loginAccent,
                    shape: BoxShape.circle,
                  ),
                  clipBehavior: Clip.antiAlias,
                  child: url.isEmpty
                      ? initials
                      : Image.network(
                          url,
                          width: 56,
                          height: 56,
                          fit: BoxFit.cover,
                          errorBuilder: (_, __, ___) => initials,
                        ),
                ),
              ),
              const Gap(Insets.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.w800,
                        color: AppColors.textPrimary,
                      ),
                    ),
                    const Gap(2),
                    Text(
                      subtitle,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                    const Gap(Insets.xs),
                    Text(
                      'Chỉnh sửa hồ sơ',
                      style: textTheme.bodySmall?.copyWith(
                        color: AppColors.loginAccent,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(
                LucideIcons.chevronRight,
                size: 20,
                color: AppColors.textTertiary,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _SectionLabel extends StatelessWidget {
  const _SectionLabel(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: Insets.xs),
      child: Semantics(
        header: true,
        child: Text(
          text.toUpperCase(),
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w800,
            letterSpacing: 0.8,
          ),
        ),
      ),
    );
  }
}

class _ProfileRow extends StatelessWidget {
  const _ProfileRow({
    required this.icon,
    required this.title,
    required this.onTap,
    this.subtitle,
    this.badgeCount,
    this.isDestructive = false,
    this.showDivider = true,
  });

  final IconData icon;
  final String title;
  final String? subtitle;
  final VoidCallback onTap;
  final int? badgeCount;
  final bool isDestructive;
  final bool showDivider;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final titleColor = isDestructive ? AppColors.error : AppColors.textPrimary;
    final iconColor = isDestructive ? AppColors.error : AppColors.textPrimary;
    final badge = badgeCount ?? 0;

    return Column(
      children: [
        InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(Radii.md),
          child: ConstrainedBox(
            constraints: const BoxConstraints(minHeight: 56),
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: Insets.md),
              child: Row(
                children: [
                  SizedBox(
                    width: 32,
                    child: Icon(icon, size: 22, color: iconColor),
                  ),
                  const Gap(Insets.md),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          title,
                          style: textTheme.bodyLarge?.copyWith(
                            color: titleColor,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        if (subtitle != null) ...[
                          const Gap(2),
                          Text(
                            subtitle!,
                            style: textTheme.bodySmall?.copyWith(
                              color: AppColors.textSecondary,
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                  if (badge > 0) ...[
                    Semantics(
                      label: '$badge mới',
                      excludeSemantics: true,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: Insets.sm,
                          vertical: 2,
                        ),
                        constraints: const BoxConstraints(minWidth: 22),
                        decoration: BoxDecoration(
                          color: AppColors.error,
                          borderRadius: BorderRadius.circular(Radii.full),
                        ),
                        child: Text(
                          badge > 99 ? '99+' : '$badge',
                          textAlign: TextAlign.center,
                          style: textTheme.bodySmall?.copyWith(
                            color: AppColors.onOrange,
                            fontSize: 11,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                    ),
                    const Gap(Insets.sm),
                  ],
                  if (!isDestructive)
                    const Icon(
                      LucideIcons.chevronRight,
                      size: 20,
                      color: AppColors.textTertiary,
                    ),
                ],
              ),
            ),
          ),
        ),
        if (showDivider)
          const Divider(
            height: 1,
            thickness: 1,
            indent: 32 + Insets.md,
            color: AppColors.borderHairline,
          ),
      ],
    );
  }
}

class _AppFooter extends StatelessWidget {
  const _AppFooter();

  @override
  Widget build(BuildContext context) {
    final style = Theme.of(
      context,
    ).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary);
    return Column(
      children: [
        Text('AI Tutor', style: style?.copyWith(fontWeight: FontWeight.w600)),
        const Gap(2),
        Text('FPT Education', style: style),
      ],
    );
  }
}
