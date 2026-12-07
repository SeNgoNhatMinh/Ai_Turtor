import 'package:flutter/material.dart';

import 'app_colors.dart';

/// Dark surface tokens — semantic names mirror [AppColors].
abstract final class AppColorsDark {
  static const canvas = Color(0xFF1A1613);
  static const card = Color(0xFF221D19);
  static const raised = Color(0xFF2A241F);
  static const sunken = Color(0xFF151210);
  static const inverse = Color(0xFFFBF8F5);

  /// Primary sáng cho nền tối — navy #0D1B3D trên canvas tối chỉ 1.06:1,
  /// màu này đạt 10:1.
  static const primary = Color(0xFF93C5FD);
  static const onPrimary = Color(0xFF0D1B3D);

  static const borderHairline = Color(0xFF3D3630);
  static const borderStrong = Color(0xFF524A42);

  static const textPrimary = Color(0xFFF5F1EC);
  static const textSecondary = Color(0xFFC9BFB3);
  static const textTertiary = Color(0xFF9A9086);
  static const textDisabled = Color(0xFF6B6157);

  static const successBg = Color(0xFF1E3D2B);
  static const warningBg = Color(0xFF3D3418);
  static const errorBg = Color(0xFF3D2220);
  static const infoBg = Color(0xFF1A2E42);
  static const primaryWash = Color(0xFF3D2A1E);

  static const warm100 = Color(0xFF2A241F);
  static const warm300 = Color(0xFF3D3630);
  static const warm500 = Color(0xFF6B6157);
  static const warm700 = Color(0xFFC9BFB3);

  static const scrim = Color(0xCC1A1613);
}
