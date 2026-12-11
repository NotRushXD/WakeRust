import 'package:flutter/material.dart';
import '../models/persona.dart';
import '../services/assistant_controller.dart';
import '../theme/hud_theme.dart';

/// 3 personality cards (Rust / Kite / Rio). Selected card shows a tick + glow.
/// Only one is active; switching updates the whole app theme color instantly and
/// swaps the native wake word engine.
class PersonalityCards extends StatelessWidget {
  final AssistantController controller;
  const PersonalityCards({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    final active = controller.persona;
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 0, 12, 0),
      child: Column(
        children: [
          Row(
            children: PersonaProfile.all.map((p) {
              final sel = p.id == active.id;
              return Expanded(
                child: GestureDetector(
                  onTap: sel ? null : () => controller.switchPersona(p.id),
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 250),
                    margin: const EdgeInsets.symmetric(horizontal: 4),
                    padding: const EdgeInsets.symmetric(vertical: 8, horizontal: 6),
                    decoration: BoxDecoration(
                      color: sel ? p.coreColor.withValues(alpha: 0.18) : HudTheme.bgMid,
                      borderRadius: BorderRadius.circular(14),
                      border: Border.all(
                        color: sel ? p.coreColor : HudTheme.glassBorder,
                        width: sel ? 2 : 1,
                      ),
                      boxShadow: sel
                          ? [BoxShadow(color: p.coreColor.withValues(alpha: 0.55), blurRadius: 16, spreadRadius: 1)]
                          : const [],
                    ),
                    child: Stack(
                      children: [
                        Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Container(
                              width: 34,
                              height: 34,
                              alignment: Alignment.center,
                              decoration: BoxDecoration(color: p.coreColor, shape: BoxShape.circle),
                              child: Text(
                                p.name[0],
                                style: const TextStyle(
                                    color: Colors.white, fontWeight: FontWeight.w900, fontSize: 18),
                              ),
                            ),
                            const SizedBox(height: 4),
                            Text(p.name,
                                style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 13)),
                            Text(p.wakePhrase,
                                style: const TextStyle(color: HudTheme.textDim, fontSize: 10)),
                          ],
                        ),
                        if (sel)
                          Positioned(
                            right: 0,
                            top: 0,
                            child: Icon(Icons.check_circle, size: 17, color: p.coreColor),
                          ),
                      ],
                    ),
                  ),
                ),
              );
            }).toList(),
          ),
          const SizedBox(height: 6),
          Text(
            controller.assistantStatusText,
            textAlign: TextAlign.center,
            style: TextStyle(
              color: active.coreColor,
              fontSize: 12,
              fontWeight: FontWeight.w700,
              letterSpacing: 0.4,
            ),
          ),
        ],
      ),
    );
  }
}
