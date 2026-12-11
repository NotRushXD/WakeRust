class NoteItem {
  final int? id;
  final String title;
  final String body;
  final int updatedMs;

  const NoteItem({
    this.id,
    required this.title,
    required this.body,
    required this.updatedMs,
  });

  Map<String, dynamic> toMap() => {
        if (id != null) 'id': id,
        'title': title,
        'body': body,
        'updated_ms': updatedMs,
      };

  factory NoteItem.fromMap(Map<String, dynamic> m) => NoteItem(
        id: (m['id'] as num?)?.toInt(),
        title: (m['title'] ?? '').toString(),
        body: (m['body'] ?? '').toString(),
        updatedMs: (m['updated_ms'] as num?)?.toInt() ?? 0,
      );
}
