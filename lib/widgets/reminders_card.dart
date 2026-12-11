import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../models/alarm_item.dart';
import '../theme/hud_theme.dart';

/// "VOICE REMINDERS & ALARMS - X ACTIVE" card below the Core.
class RemindersCard extends StatelessWidget {
  final Color accent;
  final List<AlarmItem> alarms;
  final VoidCallback onAddTap;
  final void Function(int id) onDelete;

  const RemindersCard({
    super.key,
    required this.accent,
    required this.alarms,
    required this.onAddTap,
    required this.onDelete,
  });

  @override
  Widget build(BuildContext context) {
    final fmt = DateFormat('hh:mm a, EEE');
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: HudTheme.glass,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: accent.withValues(alpha: 0.35)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.alarm_on_rounded, color: accent, size: 17),
              const SizedBox(width: 7),
              Expanded(
                child: Text(
                  'VOICE REMINDERS & ALARMS – ${alarms.length} ACTIVE',
                  style: TextStyle(
                    color: accent,
                    fontSize: 11.5,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.0,
                  ),
                ),
              ),
              InkWell(
                onTap: onAddTap,
                borderRadius: BorderRadius.circular(8),
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                  decoration: BoxDecoration(
                    color: accent.withValues(alpha: 0.16),
                    borderRadius: BorderRadius.circular(8),
                  ),
                  child: Text(
                    '+ ADD',
                    style: TextStyle(color: accent, fontSize: 10.5, fontWeight: FontWeight.w800),
                  ),
                ),
              ),
            ],
          ),
          if (alarms.isEmpty)
            const Padding(
              padding: EdgeInsets.only(top: 5),
              child: Text(
                'Say "Remind me to go washroom at 5 PM" to set a loud speaking alarm.',
                style: TextStyle(color: HudTheme.textDim, fontSize: 11.5),
              ),
            )
          else
            Padding(
              padding: const EdgeInsets.only(top: 6),
              child: Column(
                children: alarms.take(3).map((a) {
                  return Padding(
                    padding: const EdgeInsets.symmetric(vertical: 2),
                    child: Row(
                      children: [
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                          decoration: BoxDecoration(
                            color: accent.withValues(alpha: 0.14),
                            borderRadius: BorderRadius.circular(6),
                          ),
                          child: Text(
                            fmt.format(a.triggerTime),
                            style: TextStyle(color: accent, fontSize: 10.5, fontWeight: FontWeight.w700),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            a.title,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(color: HudTheme.textMain, fontSize: 12),
                          ),
                        ),
                        InkWell(
                          onTap: () => onDelete(a.id),
                          child: const Icon(Icons.close_rounded, size: 16, color: HudTheme.coralRed),
                        ),
                      ],
                    ),
                  );
                }).toList(),
              ),
            ),
        ],
      ),
    );
  }
}
