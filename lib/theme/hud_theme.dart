import 'package:flutter/material.dart';

class HudTheme {
  static const Color bgDeep = Color(0xFF070B12);
  static const Color bgMid = Color(0xFF0E1525);
  static const Color glass = Color(0xB8101828);
  static const Color glassSolid = Color(0xFF101828);
  static const Color glassBorder = Color(0x1FFFFFFF);
  static const Color textMain = Color(0xFFF3F6FC);
  static const Color textDim = Color(0xFF8A96B2);

  static const Color cyan = Color(0xFF2CF5FF);
  static const Color blue = Color(0xFF38BDF8);
  static const Color coralRed = Color(0xFFFF4666);
  static const Color pink = Color(0xFFE845A8);
  static const Color purple = Color(0xFFA855F7);
  static const Color emerald = Color(0xFF22C55E);
  static const Color amber = Color(0xFFF59E0B);

  static ThemeData build(Color accentColor) {
    return ThemeData(
      brightness: Brightness.dark,
      scaffoldBackgroundColor: bgDeep,
      primaryColor: accentColor,
      colorScheme: ColorScheme.dark(
        primary: accentColor,
        secondary: cyan,
        surface: bgMid,
        error: coralRed,
      ),
      fontFamily: 'Roboto',
      appBarTheme: const AppBarTheme(
        backgroundColor: Color(0xE60B111E),
        elevation: 0,
        foregroundColor: textMain,
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected) ? accentColor : textDim,
        ),
        trackColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? accentColor.withValues(alpha: 0.35)
              : Colors.white12,
        ),
      ),
      sliderTheme: SliderThemeData(
        activeTrackColor: accentColor,
        thumbColor: accentColor,
        inactiveTrackColor: Colors.white12,
      ),
    );
  }
}
