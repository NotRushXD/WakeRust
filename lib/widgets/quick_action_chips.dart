import 'package:flutter/material.dart';
import '../theme/hud_theme.dart';

class QuickActionChips extends StatelessWidget {
  final Color accent;
  final int gmailUnread;
  final void Function(String command) onCommand;
  final void Function(String modal) onOpenModal;
  final VoidCallback onClearChat;

  const QuickActionChips({
    super.key,
    required this.accent,
    required this.gmailUnread,
    required this.onCommand,
    required this.onOpenModal,
    required this.onClearChat,
  });

  @override
  Widget build(BuildContext context) {
    final chips = <Widget>[
      _chip('Mail', Icons.mail_outline_rounded, () => onOpenModal('mail'), badge: gmailUnread),
      _chip('Calendar', Icons.calendar_today_rounded, () => onOpenModal('calendar')),
      _chip('Call Logs', Icons.call_rounded, () => onOpenModal('call_logs')),
      _chip('Check Email', Icons.mark_email_unread_outlined, () => onCommand('Check my email')),
      _chip('Record', Icons.fiber_manual_record_rounded, () => onCommand('Start recording')),
      _chip('Stop Rec', Icons.stop_circle_outlined, () => onCommand('Stop recording')),
      _chip('Apps', Icons.apps_rounded, () => onOpenModal('apps')),
      _chip('Flashlight', Icons.flashlight_on_rounded, () => onCommand('Toggle flashlight')),
      _chip('Phone Status', Icons.battery_charging_full_rounded, () => onCommand('What is my phone status?')),
      _chip('Off Alarm', Icons.alarm_off_rounded, () => onCommand('Turn off alarm')),
      _chip('Weather', Icons.wb_cloudy_outlined, () => onCommand('What is the weather right now?')),
      _chip('My Reminders', Icons.notifications_active_outlined, () => onCommand('What are my active reminders?')),
      _chip('My Notes', Icons.note_alt_outlined, () => onOpenModal('notes')),
      _chip('My Lists', Icons.checklist_rounded, () => onOpenModal('lists')),
      _chip('Joke', Icons.sentiment_very_satisfied_rounded, () => onCommand('Tell me a joke')),
      _chip('Flip Coin', Icons.monetization_on_outlined, () => onCommand('Flip a coin')),
      _chip('Clear Chat', Icons.delete_sweep_outlined, onClearChat),
    ];

    return SizedBox(
      height: 38,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 14),
        itemCount: chips.length,
        separatorBuilder: (_, __) => const SizedBox(width: 7),
        itemBuilder: (_, i) => chips[i],
      ),
    );
  }

  Widget _chip(String label, IconData icon, VoidCallback onTap, {int badge = 0}) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(18),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
        decoration: BoxDecoration(
          color: HudTheme.glass,
          borderRadius: BorderRadius.circular(18),
          border: Border.all(color: accent.withValues(alpha: 0.30)),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 14, color: accent),
            const SizedBox(width: 5),
            Text(
              label,
              style: const TextStyle(color: HudTheme.textMain, fontSize: 11.5, fontWeight: FontWeight.w600),
            ),
            if (badge > 0) ...[
              const SizedBox(width: 5),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
                decoration: BoxDecoration(
                  color: HudTheme.coralRed,
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Text(
                  '$badge',
                  style: const TextStyle(color: Colors.white, fontSize: 10, fontWeight: FontWeight.w800),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
