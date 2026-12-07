import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../../../core/constants/app_assets.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';

/// Header login — chỉ Cóc lớn (không logo FPT).
class LoginSplashHeader extends StatelessWidget {
  const LoginSplashHeader({
    super.key,
    required this.height,
    this.avatarSize = cocSize,
    this.light = false,
  });

  final double height;

  /// Đường kính ảnh Cóc; mặc định [cocSize].
  final double avatarSize;

  /// true: nền xanh dương nhạt (màn login); false: nền navy (màn đăng ký).
  final bool light;

  /// Đường kính Cóc — nổi bật trên nền navy.
  static const cocSize = 128.0;

  @override
  Widget build(BuildContext context) {
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: light ? SystemUiOverlayStyle.dark : SystemUiOverlayStyle.light,
      child: SizedBox(
        height: height,
        width: double.infinity,
        child: Stack(
          fit: StackFit.expand,
          children: [
            if (light)
              const DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [AppColors.loginBgTop, AppColors.loginBgBottom],
                  ),
                ),
              )
            else
              const ColoredBox(color: AppColors.loginNavy),
            CustomPaint(
              painter: _LoginDotPatternPainter(
                color: light ? const Color(0x400066B3) : const Color(0x40B8D4F0),
              ),
            ),
            SafeArea(
              bottom: false,
              child: Center(
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: Insets.sm),
                  child: Container(
                    width: avatarSize,
                    height: avatarSize,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      border: Border.all(color: Colors.white, width: 3.5),
                      boxShadow: [
                        BoxShadow(
                          color: Colors.black.withValues(alpha: 0.28),
                          blurRadius: 18,
                          offset: const Offset(0, 6),
                        ),
                      ],
                    ),
                    child: ClipOval(
                      child: Image.asset(
                        AppAssets.cocFptEducation,
                        fit: BoxFit.cover,
                        filterQuality: FilterQuality.high,
                        gaplessPlayback: true,
                        errorBuilder: (_, __, ___) => Image.asset(
                          AppAssets.askCocButton,
                          fit: BoxFit.cover,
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

class _LoginDotPatternPainter extends CustomPainter {
  const _LoginDotPatternPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.fill;

    void cluster(double ox, double oy, int cols, int rows) {
      const step = 10.0;
      for (var r = 0; r < rows; r++) {
        for (var c = 0; c < cols; c++) {
          canvas.drawCircle(
            Offset(ox + c * step, oy + r * step),
            1.5,
            paint,
          );
        }
      }
    }

    cluster(size.width * 0.06, size.height * 0.18, 5, 4);
    cluster(size.width * 0.72, size.height * 0.42, 5, 4);
  }

  @override
  bool shouldRepaint(covariant _LoginDotPatternPainter oldDelegate) =>
      oldDelegate.color != color;
}
