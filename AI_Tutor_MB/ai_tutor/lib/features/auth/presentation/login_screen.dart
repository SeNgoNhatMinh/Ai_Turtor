import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:flutter_hooks/flutter_hooks.dart';
import 'package:gap/gap.dart';
import 'package:go_router/go_router.dart';
import 'package:hooks_riverpod/hooks_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

import '../../../core/network/exceptions.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_motion.dart';
import '../../../core/theme/app_radius.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/utils/validators.dart';
import '../../../l10n/app_localizations.dart';
import '../../../shared/widgets/widgets.dart';
import '../application/auth_controller.dart';
import 'widgets/auth_form_widgets.dart';
import 'widgets/login_splash_header.dart';

const loginSubmitCooldown = Duration(milliseconds: 900);

bool isLoginSubmitCoolingDown({
  required int lastSubmitAtMs,
  required int nowMs,
  Duration cooldown = loginSubmitCooldown,
}) {
  return nowMs - lastSubmitAtMs < cooldown.inMilliseconds;
}

class LoginScreen extends HookConsumerWidget {
  const LoginScreen({super.key});

  // Chữ trên màn login để tiếng Anh theo mockup; snackbar và lỗi vẫn theo l10n.
  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context)!;
    final emailController = useTextEditingController();
    final passwordController = useTextEditingController();
    final obscure = useState(true);
    final shake = useState(false);
    final lastSubmitAtMs = useRef(0);
    final auth = ref.watch(authControllerProvider);
    final screenH = MediaQuery.sizeOf(context).height;
    final topPad = MediaQuery.paddingOf(context).top;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final avatarSize = (screenH * 0.2).clamp(140.0, 190.0);
    // Header cao ~46% màn hình (giống mockup), Cóc nằm giữa phần nền.
    final headerH = (screenH * 0.46).clamp(topPad + avatarSize + 80, 480.0);
    final bottomInset = MediaQuery.viewInsetsOf(context).bottom;
    final textTheme = Theme.of(context).textTheme;

    ref.listen(authControllerProvider, (prev, next) {
      if (next.hasError) shake.value = true;
    });

    Future<void> submit() async {
      final now = DateTime.now().millisecondsSinceEpoch;
      if (auth.isLoading ||
          isLoginSubmitCoolingDown(
            lastSubmitAtMs: lastSubmitAtMs.value,
            nowMs: now,
          )) {
        return;
      }
      shake.value = false;
      final emailError = Validators.email(emailController.text);
      final passwordError = Validators.password(passwordController.text);
      if (emailError != null || passwordError != null) {
        shake.value = true;
        return;
      }
      lastSubmitAtMs.value = now;
      await ref
          .read(authControllerProvider.notifier)
          .login(emailController.text.trim(), passwordController.text);
    }

    const sheetRadius = 32.0;

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: const SystemUiOverlayStyle(
        statusBarColor: Colors.transparent,
        statusBarIconBrightness: Brightness.dark,
        statusBarBrightness: Brightness.light,
        systemNavigationBarColor: AppColors.card,
        systemNavigationBarIconBrightness: Brightness.dark,
        systemNavigationBarDividerColor: Colors.transparent,
      ),
      child: Scaffold(
        backgroundColor: AppColors.loginBgBottom,
        resizeToAvoidBottomInset: true,
        body: Stack(
          children: [
            Positioned(
              top: 0,
              left: 0,
              right: 0,
              child: LoginSplashHeader(
                height: headerH,
                avatarSize: avatarSize,
                light: true,
              ),
            ),
            // Khung trắng đè lên đáy header và phủ kín tới cuối màn hình.
            Positioned.fill(
              top: headerH - Insets.xxl,
              child: SizedBox.expand(
                child: DecoratedBox(
                  decoration: const BoxDecoration(
                    color: AppColors.card,
                    borderRadius: BorderRadius.vertical(
                      top: Radius.circular(sheetRadius),
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: Color(0x1F0066B3),
                        blurRadius: 24,
                        offset: Offset(0, -6),
                      ),
                    ],
                  ),
                  child: ClipRRect(
                    borderRadius: const BorderRadius.vertical(
                      top: Radius.circular(sheetRadius),
                    ),
                    child: Material(
                      color: AppColors.card,
                      child: SingleChildScrollView(
                        padding: EdgeInsets.fromLTRB(
                          Insets.xl,
                          Insets.sm + 2,
                          Insets.xl,
                          Insets.xl + Insets.xl + bottomPad + bottomInset,
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            const _SheetGrabber(),
                            const Gap(Insets.md),
                            Semantics(
                              header: true,
                              child: Text(
                                'Sign in',
                                textAlign: TextAlign.center,
                                style: textTheme.headlineMedium?.copyWith(
                                  fontSize: 28,
                                  fontWeight: FontWeight.w700,
                                  color: AppColors.loginAccent,
                                  letterSpacing: -0.3,
                                ),
                              ),
                            ),
                            const Gap(Insets.xl + Insets.xs),
                            Animate(
                              effects: shake.value
                                  ? [
                                      ShakeEffect(
                                        duration: Motion.base,
                                        hz: 3,
                                        curve: Curves.easeInOut,
                                      ),
                                    ]
                                  : const [],
                              child: AutofillGroup(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    _LoginOutlinedField(
                                      controller: emailController,
                                      label: 'Email',
                                      hint: 'Enter email',
                                      keyboardType: TextInputType.emailAddress,
                                      textInputAction: TextInputAction.next,
                                      autofillHints: const [
                                        AutofillHints.email,
                                        AutofillHints.username,
                                      ],
                                    ),
                                    const Gap(Insets.xl),
                                    _LoginOutlinedField(
                                      controller: passwordController,
                                      label: 'Password',
                                      hint: 'Enter password',
                                      obscureText: obscure.value,
                                      textInputAction: TextInputAction.done,
                                      autofillHints: const [
                                        AutofillHints.password,
                                      ],
                                      onSubmitted: (_) => submit(),
                                      suffixIcon: IconButton(
                                        tooltip: obscure.value
                                            ? 'Show password'
                                            : 'Hide password',
                                        icon: Icon(
                                          obscure.value
                                              ? LucideIcons.eye
                                              : LucideIcons.eyeOff,
                                          size: 20,
                                          color: AppColors.textTertiary,
                                        ),
                                        onPressed: () =>
                                            obscure.value = !obscure.value,
                                      ),
                                    ),
                                    if (auth.hasError) ...[
                                      const Gap(Insets.md),
                                      Text(
                                        describeAuthError(auth.error!),
                                        style: textTheme.bodySmall?.copyWith(
                                          color: AppColors.error,
                                          height: 1.4,
                                        ),
                                      ),
                                    ],
                                  ],
                                ),
                              ),
                            ),
                            Align(
                              alignment: Alignment.centerRight,
                              child: TextButton(
                                onPressed: () {
                                  ScaffoldMessenger.of(context).showSnackBar(
                                    SnackBar(
                                      content: Text(
                                        l10n.forgotPasswordComingSoon,
                                      ),
                                    ),
                                  );
                                },
                                style: TextButton.styleFrom(
                                  foregroundColor: AppColors.loginAccent,
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: Insets.xs,
                                  ),
                                ),
                                child: Text(
                                  'Forgot password?',
                                  style: textTheme.bodySmall?.copyWith(
                                    color: AppColors.loginAccent,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                            ),
                            const Gap(Insets.xs),
                            _LoginPrimaryButton(
                              label: 'Sign in',
                              loading: auth.isLoading,
                              onPressed: auth.isLoading ? null : submit,
                            ),
                            const Gap(Insets.xl + Insets.sm),
                            AuthOrDivider(label: 'Sign in with'),
                            const Gap(Insets.lg + Insets.xs),
                            Center(
                              child: GoogleCircleButton(
                                label: 'Sign in with Google',
                                onPressed: () {
                                  ScaffoldMessenger.of(context).showSnackBar(
                                    SnackBar(
                                      content: Text(
                                        l10n.googleSignInComingSoon,
                                      ),
                                    ),
                                  );
                                },
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Thanh nắm trang trí ở đầu sheet (giống bottom sheet iOS).
class _SheetGrabber extends StatelessWidget {
  const _SheetGrabber();

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Center(
        child: Container(
          width: 40,
          height: 5,
          decoration: BoxDecoration(
            color: AppColors.sunken,
            borderRadius: BorderRadius.circular(Radii.full),
          ),
        ),
      ),
    );
  }
}

/// Ô nhập viền xanh với nhãn nằm trên đường viền (floating label).
class _LoginOutlinedField extends StatelessWidget {
  const _LoginOutlinedField({
    required this.controller,
    required this.label,
    required this.hint,
    this.obscureText = false,
    this.keyboardType,
    this.textInputAction,
    this.autofillHints,
    this.onSubmitted,
    this.suffixIcon,
  });

  final TextEditingController controller;
  final String label;
  final String hint;
  final bool obscureText;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;
  final Iterable<String>? autofillHints;
  final ValueChanged<String>? onSubmitted;
  final Widget? suffixIcon;

  static OutlineInputBorder _border(Color color, double width) =>
      OutlineInputBorder(
        borderRadius: BorderRadius.circular(Radii.lg),
        borderSide: BorderSide(color: color, width: width),
      );

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return TextField(
      controller: controller,
      obscureText: obscureText,
      keyboardType: keyboardType,
      textInputAction: textInputAction,
      autofillHints: autofillHints,
      onSubmitted: onSubmitted,
      autocorrect: false,
      enableSuggestions: false,
      textCapitalization: TextCapitalization.none,
      style: textTheme.bodyMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w500,
      ),
      cursorColor: AppColors.loginAccent,
      decoration: InputDecoration(
        labelText: label,
        hintText: hint,
        floatingLabelBehavior: FloatingLabelBehavior.always,
        filled: true,
        fillColor: AppColors.card,
        isDense: true,
        contentPadding: const EdgeInsets.symmetric(
          horizontal: Insets.lg,
          vertical: Insets.md + 3,
        ),
        labelStyle: textTheme.bodySmall?.copyWith(
          color: AppColors.loginAccent,
          fontWeight: FontWeight.w500,
        ),
        floatingLabelStyle: textTheme.bodySmall?.copyWith(
          color: AppColors.loginAccent,
          fontWeight: FontWeight.w500,
        ),
        hintStyle: textTheme.bodyMedium?.copyWith(
          color: AppColors.textTertiary,
        ),
        suffixIcon: suffixIcon,
        border: _border(AppColors.loginFieldBorder, 1),
        enabledBorder: _border(AppColors.loginFieldBorder, 1),
        focusedBorder: _border(AppColors.loginAccent, 1.6),
      ),
    );
  }
}

/// Nút chính màu xanh, bo tròn lớn, có trạng thái loading.
class _LoginPrimaryButton extends StatelessWidget {
  const _LoginPrimaryButton({
    required this.label,
    required this.loading,
    this.onPressed,
  });

  final String label;
  final bool loading;
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 50,
      child: FilledButton(
        onPressed: onPressed,
        style: ButtonStyle(
          backgroundColor: WidgetStateProperty.resolveWith(
            (states) => states.contains(WidgetState.pressed)
                ? AppColors.loginAccentPressed
                : AppColors.loginAccent,
          ),
          foregroundColor: const WidgetStatePropertyAll(AppColors.onOrange),
          shape: WidgetStatePropertyAll(
            RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(Radii.lg),
            ),
          ),
          elevation: const WidgetStatePropertyAll(0),
        ),
        child: loading
            ? const SizedBox(
                width: 22,
                height: 22,
                child: CircularProgressIndicator(
                  strokeWidth: 2.4,
                  color: AppColors.onOrange,
                ),
              )
            : Text(
                label,
                style: Theme.of(context).textTheme.labelLarge?.copyWith(
                  color: AppColors.onOrange,
                  fontWeight: FontWeight.w600,
                  fontSize: 15,
                ),
              ),
      ),
    );
  }
}

class RegisterScreen extends HookConsumerWidget {
  const RegisterScreen({super.key});

  String _strengthLabel(AppLocalizations l10n, PasswordStrength strength) {
    final level = switch (strength) {
      PasswordStrength.weak => l10n.passwordStrengthWeak,
      PasswordStrength.fair => l10n.passwordStrengthFair,
      PasswordStrength.good => l10n.passwordStrengthGood,
      PasswordStrength.strong => l10n.passwordStrengthStrong,
      PasswordStrength.empty => '',
    };
    return l10n.passwordStrengthLabel(level);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context)!;
    final fullNameController = useTextEditingController();
    final emailController = useTextEditingController();
    final passwordController = useTextEditingController();
    final obscure = useState(true);
    final agreedTerms = useState(false);
    final password = useListenable(passwordController).text;
    final strength = evaluatePasswordStrength(password);
    final auth = ref.watch(authControllerProvider);
    final screenH = MediaQuery.sizeOf(context).height;
    final headerH = screenH * 0.28;
    final topPad = MediaQuery.paddingOf(context).top;

    Future<void> submit() async {
      if (!agreedTerms.value) {
        ScaffoldMessenger.of(
          context,
        ).showSnackBar(SnackBar(content: Text(l10n.termsRequired)));
        return;
      }
      final nameError = Validators.requiredField(
        fullNameController.text,
        label: 'họ tên',
      );
      final emailError = Validators.email(emailController.text);
      final passwordError = Validators.password(passwordController.text);
      if (nameError != null || emailError != null || passwordError != null) {
        return;
      }
      await ref
          .read(authControllerProvider.notifier)
          .register(
            email: emailController.text.trim(),
            password: passwordController.text,
            fullName: fullNameController.text.trim(),
          );
    }

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: const SystemUiOverlayStyle(
        statusBarColor: Colors.transparent,
        statusBarIconBrightness: Brightness.light,
        statusBarBrightness: Brightness.dark,
        systemNavigationBarColor: AppColors.card,
        systemNavigationBarIconBrightness: Brightness.dark,
      ),
      child: Scaffold(
        backgroundColor: AppColors.loginNavy,
        resizeToAvoidBottomInset: true,
        body: Column(
          children: [
            SizedBox(
              height: headerH,
              child: Stack(
                clipBehavior: Clip.hardEdge,
                children: [
                  LoginSplashHeader(height: headerH),
                  Positioned(
                    top: topPad,
                    left: 0,
                    child: PortalBackButton(onPressed: () => context.pop()),
                  ),
                ],
              ),
            ),
            Expanded(
              child: Transform.translate(
                offset: const Offset(0, -20),
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: AppColors.card,
                    borderRadius: const BorderRadius.vertical(
                      top: Radius.circular(28),
                    ),
                    border: Border.all(color: AppColors.borderHairline),
                    boxShadow: const [
                      BoxShadow(
                        color: Color(0x14000000),
                        blurRadius: 20,
                        offset: Offset(0, -4),
                      ),
                    ],
                  ),
                  child: SafeArea(
                    top: false,
                    child: SingleChildScrollView(
                      padding: const EdgeInsets.fromLTRB(
                        Insets.screenH,
                        Insets.lg,
                        Insets.screenH,
                        Insets.xxxl,
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            l10n.registerTitle,
                            style: Theme.of(context).textTheme.headlineMedium
                                ?.copyWith(
                                  fontWeight: FontWeight.w800,
                                  color: AppColors.textPrimary,
                                ),
                          ),
                          const Gap(Insets.sm),
                          Text(
                            l10n.registerTagline,
                            style: Theme.of(context).textTheme.bodyMedium
                                ?.copyWith(color: AppColors.textTertiary),
                          ),
                          const Gap(Insets.xl),
                          FptTextField(
                            controller: fullNameController,
                            label: l10n.fullNameLabel,
                            hint: 'Nguyễn Văn A',
                            textInputAction: TextInputAction.next,
                            prefixIcon: const Icon(
                              LucideIcons.user,
                              size: 20,
                              color: AppColors.textTertiary,
                            ),
                          ),
                          const Gap(Insets.lg),
                          FptTextField(
                            controller: emailController,
                            label: l10n.studentEmailLabel,
                            hint: l10n.emailHint,
                            keyboardType: TextInputType.emailAddress,
                            textInputAction: TextInputAction.next,
                            prefixIcon: const Icon(
                              LucideIcons.mail,
                              size: 20,
                              color: AppColors.textTertiary,
                            ),
                          ),
                          const Gap(Insets.lg),
                          FptTextField(
                            controller: passwordController,
                            label: l10n.passwordLabel,
                            obscureText: obscure.value,
                            textInputAction: TextInputAction.done,
                            onSubmitted: (_) => submit(),
                            prefixIcon: const Icon(
                              LucideIcons.lock,
                              size: 20,
                              color: AppColors.textTertiary,
                            ),
                            suffixIcon: IconButton(
                              tooltip: obscure.value ? 'Hiện mật khẩu' : 'Ẩn mật khẩu',
                              icon: Icon(
                                obscure.value
                                    ? LucideIcons.eye
                                    : LucideIcons.eyeOff,
                                size: 20,
                                color: AppColors.textTertiary,
                              ),
                              onPressed: () => obscure.value = !obscure.value,
                            ),
                          ),
                          if (auth.hasError) ...[
                            const Gap(Insets.md),
                            Text(
                              describeAuthError(auth.error!),
                              style: Theme.of(context).textTheme.bodySmall
                                  ?.copyWith(
                                    color: AppColors.error,
                                    height: 1.4,
                                  ),
                            ),
                          ],
                          const Gap(Insets.md),
                          PasswordStrengthIndicator(
                            strength: strength,
                            label: _strengthLabel(l10n, strength),
                          ),
                          const Gap(Insets.lg),
                          AuthCheckboxTile(
                            value: agreedTerms.value,
                            onChanged: (v) => agreedTerms.value = v ?? false,
                            child: Text.rich(
                              TextSpan(
                                text: l10n.termsAgreementPrefix,
                                style: Theme.of(context).textTheme.bodyMedium
                                    ?.copyWith(
                                      color: AppColors.textSecondary,
                                      height: 1.4,
                                    ),
                                children: [
                                  TextSpan(
                                    text: l10n.termsLink,
                                    style: const TextStyle(
                                      color: AppColors.peacockBlue,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                  TextSpan(text: l10n.termsAgreementMiddle),
                                  TextSpan(
                                    text: l10n.privacyLink,
                                    style: const TextStyle(
                                      color: AppColors.peacockBlue,
                                      fontWeight: FontWeight.w700,
                                    ),
                                  ),
                                  TextSpan(text: l10n.termsAgreementSuffix),
                                ],
                              ),
                            ),
                          ),
                          const Gap(Insets.xl),
                          FptButton(
                            label: l10n.registerButton,
                            onPressed: auth.isLoading ? null : submit,
                            loading: auth.isLoading,
                            expand: true,
                          ),
                          const Gap(Insets.xl),
                          Center(
                            child: TextButton(
                              onPressed: () => context.pop(),
                              child: Text.rich(
                                TextSpan(
                                  text: '${l10n.hasAccount} ',
                                  style: Theme.of(context).textTheme.bodyMedium
                                      ?.copyWith(
                                        color: AppColors.textSecondary,
                                      ),
                                  children: [
                                    TextSpan(
                                      text: l10n.loginTitle,
                                      style: Theme.of(context)
                                          .textTheme
                                          .bodyMedium
                                          ?.copyWith(
                                            color: AppColors.primary,
                                            fontWeight: FontWeight.w700,
                                          ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
