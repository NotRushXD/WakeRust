class AlarmItem {
  final int id;
  final String title;
  final String kind; // 'Alarm', 'Reminder', 'Timer'
  final int triggerAtMs;
  final bool active;

  const AlarmItem({
    required this.id,
    required this.title,
    required this.kind,
    required this.triggerAtMs,
    this.active = true,
  });

  DateTime get triggerTime => DateTime.fromMillisecondsSinceEpoch(triggerAtMs);

  Map<String, dynamic> toMap() => {
        'id': id,
        'title': title,
        'kind': kind,
        'trigger_at_ms': triggerAtMs,
        'active': active ? 1 : 0,
      };

  factory AlarmItem.fromMap(Map<String, dynamic> m) => AlarmItem(
        id: (m['id'] as num).toInt(),
        title: (m['title'] ?? 'Voice Alarm').toString(),
        kind: (m['kind'] ?? 'Alarm').toString(),
        triggerAtMs: ((m['trigger_at_ms'] ?? m['at']) as num).toInt(),
        active: m['active'] == null || m['active'] == 1 || m['active'] == true,
      );
}
