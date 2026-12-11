class ChatMessage {
  final int? id;
  final String role; // 'user' or 'assistant' or 'system'
  final String text;
  final String personaName;
  final int timestampMs;

  const ChatMessage({
    this.id,
    required this.role,
    required this.text,
    required this.personaName,
    required this.timestampMs,
  });

  Map<String, dynamic> toMap() => {
        if (id != null) 'id': id,
        'role': role,
        'text': text,
        'persona_name': personaName,
        'timestamp_ms': timestampMs,
      };

  factory ChatMessage.fromMap(Map<String, dynamic> m) => ChatMessage(
        id: (m['id'] as num?)?.toInt(),
        role: (m['role'] ?? 'assistant').toString(),
        text: (m['text'] ?? '').toString(),
        personaName: (m['persona_name'] ?? 'Rust').toString(),
        timestampMs: (m['timestamp_ms'] as num?)?.toInt() ?? 0,
      );
}
