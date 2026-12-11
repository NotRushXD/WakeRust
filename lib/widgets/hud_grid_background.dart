import 'package:flutter/material.dart';
import '../theme/hud_theme.dart';

class HudGridBackground extends StatelessWidget {
  final Color accentColor;
  final Widget child;

  const HudGridBackground({
    super.key,
    required this.accentColor,
    required this.child,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: const BoxDecoration(
        gradient: RadialGradient(
          center: Alignment(0, -0.25),
          radius: 1.15,
          colors: [HudTheme.bgMid, HudTheme.bgDeep],
        ),
      ),
      child: CustomPaint(
        painter: _HudGridPainter(accentColor: accentColor),
        child: child,
      ),
    );
  }
}

class _HudGridPainter extends CustomPainter {
  final Color accentColor;
  _HudGridPainter({required this.accentColor});

  @override
  void paint(Canvas canvas, Size size) {
    final gridPaint = Paint()
      ..color = accentColor.withValues(alpha: 0.06)
      ..strokeWidth = 0.7;

    const step = 32.0;
    for (double x = 0; x < size.width; x += step) {
      canvas.drawLine(Offset(x, 0), Offset(x, size.height), gridPaint);
    }
    for (double y = 0; y < size.height; y += step) {
      canvas.drawLine(Offset(0, y), Offset(size.width, y), gridPaint);
    }

    // Subtle radial HUD glow behind center core
    final glowPaint = Paint()
      ..shader = RadialGradient(
        colors: [accentColor.withValues(alpha: 0.14), Colors.transparent],
      ).createShader(Rect.fromCircle(
        center: Offset(size.width / 2, size.height * 0.30),
        radius: size.width * 0.55,
      ));
    canvas.drawRect(Offset.zero & size, glowPaint);
  }

  @override
  bool shouldRepaint(covariant _HudGridPainter old) => old.accentColor != accentColor;
}
