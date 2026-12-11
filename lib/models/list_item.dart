class ListEntry {
  final int? id;
  final String listType; // 'shopping' or 'todo'
  final String text;
  final bool done;
  final int createdMs;

  const ListEntry({
    this.id,
    required this.listType,
    required this.text,
    this.done = false,
    required this.createdMs,
  });

  Map<String, dynamic> toMap() => {
        if (id != null) 'id': id,
        'list_type': listType,
        'text': text,
        'done': done ? 1 : 0,
        'created_ms': createdMs,
      };

  factory ListEntry.fromMap(Map<String, dynamic> m) => ListEntry(
        id: (m['id'] as num?)?.toInt(),
        listType: (m['list_type'] ?? 'shopping').toString(),
        text: (m['text'] ?? '').toString(),
        done: m['done'] == 1 || m['done'] == true,
        createdMs: (m['created_ms'] as num?)?.toInt() ?? 0,
      );
}
