import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class CallLogsModal extends StatefulWidget {
  final AssistantController controller;
  const CallLogsModal({super.key, required this.controller});

  @override
  State<CallLogsModal> createState() => _CallLogsModalState();
}

class _CallLogsModalState extends State<CallLogsModal> {
  String _filter = 'all';
  List<Map<String, dynamic>> _logs = [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    _logs = await widget.controller.native.getCallLogs(limit: 40, filter: _filter);
    if (mounted) setState(() => _loading = false);
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    final fmt = DateFormat('dd MMM, hh:mm a');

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
              Icon(Icons.call_rounded, color: accent),
              const SizedBox(width: 8),
              Expanded(child: Text('CALL LOGS & MISSED CALLS', style: TextStyle(color: accent, fontWeight: FontWeight.w900))),
              IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
            ],
          ),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: ['all', 'missed', 'not_connected', 'incoming', 'outgoing'].map((f) {
                final sel = _filter == f;
                return Padding(
                  padding: const EdgeInsets.only(right: 6),
                  child: ChoiceChip(
                    label: Text(f.replaceAll('_', ' ').toUpperCase(), style: const TextStyle(fontSize: 11)),
                    selected: sel,
                    selectedColor: accent.withValues(alpha: 0.28),
                    onSelected: (_) {
                      _filter = f;
                      _load();
                    },
                  ),
                );
              }).toList(),
            ),
          ),
          const SizedBox(height: 8),
          SizedBox(
            height: 300,
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : _logs.isEmpty
                    ? const Center(child: Text('No matching call logs found.', style: TextStyle(color: HudTheme.textDim)))
                    : ListView.builder(
                        itemCount: _logs.length,
                        itemBuilder: (_, i) {
                          final row = _logs[i];
                          final type = row['type'].toString();
                          final isAlert = type == 'missed' || type == 'not_connected' || type == 'rejected';
                          final dt = DateTime.fromMillisecondsSinceEpoch((row['dateMs'] as num).toInt());
                          return ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            leading: Icon(
                              type == 'missed'
                                  ? Icons.call_missed_rounded
                                  : (type == 'not_connected'
                                      ? Icons.phone_disabled_rounded
                                      : (type == 'outgoing' ? Icons.call_made_rounded : Icons.call_received_rounded)),
                              color: isAlert ? HudTheme.coralRed : accent,
                            ),
                            title: Text(row['name'].toString(), style: const TextStyle(fontWeight: FontWeight.w700)),
                            subtitle: Text('${type.replaceAll('_', ' ').toUpperCase()} • ${fmt.format(dt)}',
                                style: const TextStyle(color: HudTheme.textDim, fontSize: 11)),
                            trailing: IconButton(
                              icon: const Icon(Icons.call_rounded, color: HudTheme.emerald),
                              onPressed: () {
                                widget.controller.native.callNumber(row['number'].toString());
                                Navigator.pop(context);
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
