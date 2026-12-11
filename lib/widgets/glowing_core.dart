import 'dart:math';
import 'package:flutter/material.dart';
import '../models/persona.dart';
import '../services/assistant_controller.dart';
import '../theme/hud_theme.dart';

/// Centerpiece glowing JARVIS ARC-REACTOR CORE.
/// Pulses dynamically when listening or speaking; color switches instantly per Persona.
class GlowingCore extends StatefulWidget {
  final PersonaProfile persona;
  final CoreState state;
  final String liveTranscript;
  final VoidCallback onTap;

  const GlowingCore({
    super.key,
    required this.persona,
    required this.state,
    required this.liveTranscript,
    required this.onTap,
  });

  @override
  State<GlowingCore> createState() => _GlowingCoreState();
}

class _GlowingCoreState extends State<GlowingCore> with TickerProviderStateMixin {
  late AnimationController _spinCtrl;
  late AnimationController _pulseCtrl;

  @override
  void initState() {
    super.initState();
    _spinCtrl = AnimationController(vsync: this, duration: const Duration(seconds: 12))..repeat();
    _pulseCtrl = AnimationController(vsync: this, duration: const Duration(milliseconds: 1400))..repeat(reverse: true);
  }

  @override
  void didUpdateWidget(covariant GlowingCore oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.state != widget.state) {
      final isActive = widget.state == CoreState.listening || widget.state == CoreState.speaking;
      _pulseCtrl.duration = Duration(milliseconds: isActive ? 450 : 1400);
      _pulseCtrl.repeat(reverse: true);
    }
  }

  @override
  void dispose() {
    _spinCtrl.dispose();
    _pulseCtrl.dispose();
    super.dispose();
  }

  String get _statusText {
    switch (widget.state) {
      case CoreState.listening:
        return widget.liveTranscript.isNotEmpty ? '"${widget.liveTranscript}"' : 'LISTENING... SPEAK NOW';
      case CoreState.thinking:
        return '${widget.persona.name.toUpperCase()} IS THINKING...';
      case CoreState.speaking:
        return '${widget.persona.name.toUpperCase()} SPEAKING... (TAP TO STOP)';
      case CoreState.idle:
        return 'TAP CORE TO SPEAK';
    }
  }

  @override
  Widget build(BuildContext context) {
    final c1 = widget.persona.coreColor;
    final c2 = widget.persona.coreSecondary;
    final isActive = widget.state == CoreState.listening || widget.state == CoreState.speaking;

    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        GestureDetector(
          onTap: widget.onTap,
          child: AnimatedBuilder(
            animation: Listenable.merge([_spinCtrl, _pulseCtrl]),
            builder: (context, _) {
              final pulse = isActive ? (0.94 + _pulseCtrl.value * 0.14) : (0.97 + _pulseCtrl.value * 0.05);
              return Transform.scale(
                scale: pulse,
                child: SizedBox(
                  width: 176,
                  height: 176,
                  child: CustomPaint(
                    painter: _CorePainter(
                      angle: _spinCtrl.value * 2 * pi,
                      pulse: _pulseCtrl.value,
                      primary: c1,
                      secondary: c2,
                      active: isActive,
                    ),
                    child: Center(
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(
                            widget.state == CoreState.listening
                                ? Icons.graphic_eq_rounded
                                : (widget.state == CoreState.speaking
                                    ? Icons.volume_up_rounded
                                    : Icons.mic_none_rounded),
                            color: Colors.white,
                            size: 32,
                          ),
                          const SizedBox(height: 2),
                          Text(
                            widget.persona.name.toUpperCase(),
                            style: const TextStyle(
                              color: Colors.white,
                              fontWeight: FontWeight.w900,
                              fontSize: 13,
                              letterSpacing: 2.2,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              );
            },
          ),
        ),
        const SizedBox(height: 10),
        AnimatedBuilder(
          animation: _pulseCtrl,
          builder: (_, __) => _buildEqualizer(c1, c2, isActive),
        ),
        const SizedBox(height: 8),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 5),
          decoration: BoxDecoration(
            color: c1.withValues(alpha: 0.14),
            borderRadius: BorderRadius.circular(16),
            border: Border.all(color: c1.withValues(alpha: 0.35)),
          ),
          child: Text(
            _statusText,
            textAlign: TextAlign.center,
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              color: c1,
              fontSize: 12,
              fontWeight: FontWeight.w800,
              letterSpacing: 1.5,
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildEqualizer(Color c1, Color c2, bool active) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: List.generate(9, (i) {
        final phase = sin((_pulseCtrl.value * pi) + (i * 0.65)).abs();
        final h = active ? (8.0 + phase * 14.0) : (6.0 + phase * 4.0);
        final barColor = i % 2 == 0 ? c1 : c2;
        return Container(
          width: 4,
          height: h,
          margin: const EdgeInsets.symmetric(horizontal: 3),
          decoration: BoxDecoration(
            color: barColor,
            borderRadius: BorderRadius.circular(3),
            boxShadow: [BoxShadow(color: barColor.withValues(alpha: 0.5), blurRadius: 4)],
          ),
        );
      }),
    );
  }
}

class _CorePainter extends CustomPainter {
  final double angle;
  final double pulse;
  final Color primary;
  final Color secondary;
  final bool active;

  _CorePainter({
    required this.angle,
    required this.pulse,
    required this.primary,
    required this.secondary,
    required this.active,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final r = size.width / 2;

    // Outer ambient glow
    final glow = Paint()
      ..shader = RadialGradient(
        colors: [
          primary.withValues(alpha: active ? 0.42 : 0.24),
          secondary.withValues(alpha: 0.08),
          Colors.transparent,
        ],
      ).createShader(Rect.fromCircle(center: center, radius: r));
    canvas.drawCircle(center, r, glow);

    // Outer dashed orbital ring (rotating clockwise)
    final outerArc = Paint()
      ..color = primary.withValues(alpha: 0.85)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 3.0
      ..strokeCap = StrokeCap.round;
    for (int i = 0; i < 4; i++) {
      canvas.drawArc(
        Rect.fromCircle(center: center, radius: r * 0.82),
        angle + i * (pi / 2),
        pi / 3.2,
        false,
        outerArc,
      );
    }

    // Counter-rotating inner ring
    final midArc = Paint()
      ..color = secondary.withValues(alpha: 0.7)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.0;
    for (int i = 0; i < 3; i++) {
      canvas.drawArc(
        Rect.fromCircle(center: center, radius: r * 0.66),
        -angle * 1.4 + i * (2 * pi / 3),
        pi / 2.2,
        false,
        midArc,
      );
    }

    // Core glowing orb
    final corePaint = Paint()
      ..shader = RadialGradient(
        colors: [
          Colors.white.withValues(alpha: 0.85),
          primary.withValues(alpha: 0.85),
          secondary.withValues(alpha: 0.55),
          HudTheme.bgMid,
        ],
        stops: const [0.0, 0.35, 0.72, 1.0],
      ).createShader(Rect.fromCircle(center: center, radius: r * 0.52));
    canvas.drawCircle(center, r * 0.52, corePaint);

    // Crisp core rim
    canvas.drawCircle(
      center,
      r * 0.52,
      Paint()
        ..color = primary
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.8,
    );
  }

  @override
  bool shouldRepaint(covariant _CorePainter old) => true;
}
