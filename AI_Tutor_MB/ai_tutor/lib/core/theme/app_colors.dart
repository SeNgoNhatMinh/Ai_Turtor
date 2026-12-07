import 'package:flutter/material.dart';

/// EduNova-inspired brand tokens — KHÔNG hard-code hex ngoài file này.
abstract final class AppColors {
  // Official FPT wordmark (F blue · P orange · T green)
  static const fptBlue = Color(0xFF0066B3);
  static const fptOrange = Color(0xFFF37021);
  static const fptGreen = Color(0xFF32A935);

  // Primary (navy)
  static const primary = Color(0xFF0D1B3D);
  static const primaryPressed = Color(0xFF0A152E);
  static const primaryDark = Color(0xFF070F24);
  static const primaryTint = Color(0xFF1E3A8A);
  static const primaryWash = Color(0xFFE8EEF7);

  /// Navy header login (khớp mockup ~#001C44).
  static const loginNavy = Color(0xFF001C44);

  // Login — nền xanh dương nhạt, chữ/ô nhập/nút xanh FPT đậm (cùng tông).
  static const loginBgTop = Color(0xFFD6E7F8);
  static const loginBgBottom = Color(0xFFEEF5FC);

  /// Tiêu đề, nhãn, viền focus, nút — 5.9:1 với trắng.
  static const loginAccent = fptBlue;
  static const loginAccentPressed = Color(0xFF00548F);
  static const loginFieldBorder = Color(0xFF5B97D1);

  // Accent (FPT orange — CTA)
  static const accent = fptOrange;
  static const accentPressed = Color(0xFFE05F12);
  static const accentDark = Color(0xFFCC5410);
  static const accentWash = Color(0xFFFFF1E8);

  /// Cam đậm cho nền nút có chữ trắng và chữ cam trên nền sáng — đạt 4.5:1
  /// (cam thương hiệu #F37021 với chữ trắng chỉ 2.9:1).
  static const accentStrong = Color(0xFFC2410C);
  static const accentStrongPressed = Color(0xFF9A3412);

  // Secondary aliases (giữ tên cũ cho tương thích)
  static const leafGreen = Color(0xFF15803D); // 5.0:1 trên trắng
  static const peacockBlue = primaryTint;

  // Surfaces
  static const canvas = Color(0xFFF8FAFC);
  static const card = Color(0xFFFFFFFF);
  static const raised = Color(0xFFF1F5F9);
  static const sunken = Color(0xFFE2E8F0);
  static const inverse = Color(0xFF0D1B3D);

  // Student workspace bridge — mirrors the web student's light palette.
  static const studentCanvas = Color(0xFFF4F7FC);
  static const studentSurface = Color(0xFFFFFFFF);
  static const studentBorder = Color(0xFFE1E9F3);
  static const studentText = Color(0xFF10243E);
  static const studentMuted = Color(0xFF6B7D91);
  static const studentBlue = Color(0xFF0A56A0);

  // Borders
  static const borderHairline = Color(0xFFE5E7EB);
  static const borderStrong = Color(0xFFCBD5E1);

  // Text
  static const textPrimary = Color(0xFF0F172A);
  static const textSecondary = Color(0xFF475569); // 7.6:1 trên trắng
  static const textTertiary = Color(0xFF64748B); // 4.8:1 trên trắng (cũ #94A3B8 = 2.6:1)
  static const textDisabled = Color(0xFFCBD5E1);
  static const onOrange = Color(0xFFFFFFFF);

  /// Gợi ý keyword dưới khung chat — khớp web `#9a3412`.
  static const composerKeywordTip = Color(0xFF9A3412);

  /// Disclaimer composer — khớp web `#777`.
  static const composerMeta = Color(0xFF777777);

  /// Chip "Bài tiếp theo" — khớp web `.ai-answer-study-tip--lesson`.
  static const nextLessonChipFill = Color(0xFFEEF2FF);
  static const nextLessonChipBorder = Color(0xFFC7D2FE);
  static const nextLessonChipText = Color(0xFF1E293B);

  /// Link học chuyên sâu — khớp web `.ai-answer-study-tip`.
  static const studyTipLink = Color(0xFFB94F12);

  // Semantic
  static const success = Color(0xFF15803D); // 5.0:1 trên trắng (fptGreen = 3.1:1)
  static const successBg = Color(0xFFDCFCE7);
  static const warning = Color(0xFFA16207); // 4.9:1 trên trắng (cũ #EAB308 = 1.9:1)
  static const warningBg = Color(0xFFFEF9C3);
  static const error = Color(0xFFDC2626);
  static const errorBg = Color(0xFFFEE2E2);
  static const info = Color(0xFF2563EB);
  static const infoBg = Color(0xFFDBEAFE);

  /// Thẻ thống kê tím (môn đã hoạt động) — 5.7:1 trên trắng.
  static const purple = Color(0xFF7C3AED);
  static const purpleBg = Color(0xFFEDE9FE);

  // Neutral
  static const warm100 = Color(0xFFF1F5F9);
  static const warm300 = Color(0xFFCBD5E1);
  static const warm500 = Color(0xFF64748B);
  static const warm700 = Color(0xFF334155);

  static const scrim = Color(0xA60D1B3D);
  static const focusRing = Color(0xFF1E3A8A);

  // Splash / auth illustration
  static const splashSky = Color(0xFF60A5FA);
  static const splashGold = accent;
  static const splashHillGreen = Color(0xFF22C55E); // trang trí, giữ màu cũ
  static const splashWaveLight = Color(0xFF3B82F6);
  static const splashWaveDark = primaryTint;
  static const splashNavy = primary;
  static const authScreenBg = Color(0xFFF8FAFC);

  static const brandGradient = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [primary, primaryTint],
  );

  // Home — nền sáng, hero navy
  static const homeBgTop = Color(0xFFF8FAFC);
  static const homeBgBottom = Color(0xFFFFFFFF);
  static const homeOrangeBright = Color(0xFF93C5FD);
  static const homeOrangeMid = primaryTint;
  static const homeOrangeDeep = primary;
  static const homeOrangeWash = borderHairline;
  static const homeHeroGradient = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [fptBlue, primary],
  );
  static const homeScreenGradient = LinearGradient(
    begin: Alignment.topCenter,
    end: Alignment.bottomCenter,
    colors: [homeBgTop, homeBgBottom],
    stops: [0.0, 1.0],
  );

  // Bottom navigation
  static const navActive = primary;
  static const navInactive = textTertiary;
  static const navBarBg = card;
}
