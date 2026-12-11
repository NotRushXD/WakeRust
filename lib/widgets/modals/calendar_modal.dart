import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class CalendarModal extends StatefulWidget {
  final AssistantController controller;
  const CalendarModal({super.key, required this.controller});

  @override
  State<CalendarModal> createState() => _CalendarModalState();
}

class _CalendarModalState extends State<CalendarModal> {
  final _titleCtrl = TextEditingController();
  DateTime _selectedDateTime = DateTime.now().add(const Duration(hours: 1));
  List<Map<String, dynamic>> _events = [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    final now = DateTime.now();
    final start = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
    final end = now.add(const Duration(days: 7)).millisecondsSinceEpoch;
    _events = await widget.controller.native.listCalendarEvents(start, end);
    if (mounted) setState(() => _loading = false);
  }

  @override
  void dispose() {
    _titleCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    final fmt = DateFormat('EEE, dd MMM • hh:mm a');

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: const BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              Icon(Icons.calendar_month_rounded, color: accent),
              const SizedBox(width: 8),
              Expanded(
                child: Text('DEVICE CALENDAR (NEXT 7 DAYS)', style: TextStyle(color: accent, fontWeight: FontWeight.w900)),
              ),
              IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
            ],
          ),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _titleCtrl,
                  decoration: InputDecoration(
                    hintText: 'New event title...',
                    filled: true,
                    fillColor: HudTheme.bgDeep,
                    contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              ElevatedButton(
                style: ElevatedButton.styleFrom(backgroundColor: accent, foregroundColor: Colors.black),
                onPressed: () async {
                  if (_titleCtrl.text.trim().isEmpty) return;
                  await widget.controller.native.addCalendarEvent(
                    title: _titleCtrl.text.trim(),
                    startMs: _selectedDateTime.millisecondsSinceEpoch,
                    endMs: _selectedDateTime.add(const Duration(hours: 1)).millisecondsSinceEpoch,
                  );
                  _titleCtrl.clear();
                  await _load();
                },
                child: const Text('ADD', style: TextStyle(fontWeight: FontWeight.w800)),
              ),
            ],
          ),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              icon: Icon(Icons.access_time_rounded, size: 16, color: accent),
              label: Text('Time: ${fmt.format(_selectedDateTime)}', style: TextStyle(color: accent, fontSize: 12)),
              onPressed: () async {
                final d = await showDatePicker(
                  context: context,
                  initialDate: _selectedDateTime,
                  firstDate: DateTime.now(),
                  lastDate: DateTime.now().add(const Duration(days: 365)),
                );
                if (d == null || !mounted) return;
                final t = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(_selectedDateTime));
                if (t == null) return;
                setState(() => _selectedDateTime = DateTime(d.year, d.month, d.day, t.hour, t.minute));
              },
            ),
          ),
          const SizedBox(height: 6),
          SizedBox(
            height: 260,
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : _events.isEmpty
                    ? const Center(child: Text('No events scheduled in the next 7 days.', style: TextStyle(color: HudTheme.textDim)))
                    : ListView.builder(
                        itemCount: _events.length,
                        itemBuilder: (_, i) {
                          final e = _events[i];
                          final dt = DateTime.fromMillisecondsSinceEpoch((e['startMs'] as num).toInt());
                          return ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            title: Text(e['title'].toString(), style: const TextStyle(fontWeight: FontWeight.w700)),
                            subtitle: Text(fmt.format(dt), style: const TextStyle(color: HudTheme.textDim, fontSize: 11.5)),
                            trailing: IconButton(
                              icon: const Icon(Icons.delete_outline, color: HudTheme.coralRed, size: 20),
                              onPressed: () async {
                                await widget.controller.native.deleteCalendarEvent((e['id'] as num).toInt());
                                await _load();
                              },
                            ),
                          );
                        },
                      ),
          ),
        ],
      ),
    );
  }
}
