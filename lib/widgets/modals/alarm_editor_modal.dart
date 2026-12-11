import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class AlarmEditorModal extends StatefulWidget {
  final AssistantController controller;
  const AlarmEditorModal({super.key, required this.controller});

  @override
  State<AlarmEditorModal> createState() => _AlarmEditorModalState();
}

class _AlarmEditorModalState extends State<AlarmEditorModal> {
  final _titleCtrl = TextEditingController();
  TimeOfDay _time = TimeOfDay.fromDateTime(DateTime.now().add(const Duration(minutes: 5)));

  @override
  void dispose() {
    _titleCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    final now = DateTime.now();
    var target = DateTime(now.year, now.month, now.day, _time.hour, _time.minute);
    if (!target.isAfter(now)) target = target.add(const Duration(days: 1));

    return Container(
      padding: EdgeInsets.fromLTRB(16, 16, 16, MediaQuery.of(context).viewInsets.bottom + 16),
      decoration: const BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('SET LOUD VOICE ALARM / REMINDER', style: TextStyle(color: accent, fontWeight: FontWeight.w900)),
          const SizedBox(height: 10),
          TextField(
            controller: _titleCtrl,
            decoration: InputDecoration(
              hintText: 'e.g. Go washroom, Take medicine, Meeting...',
              filled: true,
              fillColor: HudTheme.bgDeep,
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            ),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Text('Alarm Time: ${DateFormat('hh:mm a, EEE').format(target)}',
                  style: const TextStyle(fontWeight: FontWeight.w700)),
              const Spacer(),
              TextButton(
                onPressed: () async {
                  final picked = await showTimePicker(context: context, initialTime: _time);
                  if (picked != null) setState(() => _time = picked);
                },
                child: Text('CHANGE TIME', style: TextStyle(color: accent, fontWeight: FontWeight.w800)),
              ),
            ],
          ),
          const SizedBox(height: 10),
          SizedBox(
            width: double.infinity,
            child: ElevatedButton(
              style: ElevatedButton.styleFrom(backgroundColor: accent, foregroundColor: Colors.black),
              onPressed: () async {
                final title = _titleCtrl.text.trim().isEmpty ? 'Voice Alarm' : _titleCtrl.text.trim();
                await widget.controller.addAlarmManual(title, target);
                if (mounted) Navigator.pop(context);
              },
              child: const Text('SET LOUD SPEAKING ALARM', style: TextStyle(fontWeight: FontWeight.w900)),
            ),
          ),
        ],
      ),
    );
  }
}
