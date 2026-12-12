import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/chat_message.dart';

/// "Brain" layer: turns messy / roundabout / Hindi-Devanagari / Hinglish speech
/// into ONE simple English command that the existing CommandRouter already
/// understands. Only called when the normal router did not handle the text,
/// so normal commands cost zero extra API calls.
class IntentNormalizer {
  static final RegExp _allowed = RegExp(
    r'^(open|call|dial|search|play|remind me|set (an? )?(alarm|timer)|turn (on|off)|flashlight|torch|volume|mute|unmute|'
    r"what('| i)?s the weather|weather|check (my )?email|my calendar|events today|add |take a note|remember|tell me a joke|"
    r'battery|phone status|send (a )?(whatsapp|text|sms)|whatsapp|switch to|missed calls|call logs|redial|'
    r"what('| i)?s on my list|show my list|start recording|stop recording|silent mode|vibrate mode|normal mode|"
    r'flip a coin|roll a dice|random number|convert |split |next event|am i free|delete |daily briefing)',
    caseSensitive: false,
  );

  static const String _prompt = '''
You convert a voice-assistant user's message into ONE simple English command.
The user may speak English, Hindi (Devanagari) or Hinglish, may ramble, reorder words, or be indirect.
Output ONLY the command on a single line, or NONE if the message is just chat / a question / knowledge request.

Allowed command shapes (use exactly these forms):
open <app name in English>
call <contact name>
search <query> on youtube
play <query> on youtube
play <query> on spotify
search for <query>
remind me to <task> at <time>   (or "in 10 minutes")
set alarm for <time>
turn on flashlight / turn off flashlight
volume up / volume down / volume max / mute
what is the weather
check my email
my calendar
add <event> to my calendar at <time>
take a note <text>
add <item> to my shopping list / add <item> to my todo list
remember that <fact>
tell me a joke
battery status
send whatsapp to <name> saying <message>
send text to <name> saying <message>
switch to rust / switch to kite / switch to rio
missed calls
call logs
start recording / stop recording
silent mode / vibrate mode / normal mode

Rules:
- "open YouTube and play/search X" => play X on youtube (keep X exactly in the user's own script, do not translate song names).
- Convert Hindi app/contact names to English letters (e.g. "व्हाट्सएप" => WhatsApp). Keep contact names as the user said them.
- If the user refers to something earlier ("ek aur", "same again", "wahi"), use the recent chat to resolve it.
- Never invent actions. If unsure, output NONE.
''';

  static final RegExp _cue = RegExp(
    r'\b(open|launch|start|call|dial|phone|play|search|find|watch|remind|reminder|alarm|timer|set|turn|switch|volume|mute|flashlight|torch|'
    r'send|text|message|whatsapp|email|mail|note|remember|add|list|calendar|event|weather|battery|record|silent|vibrate|'
    r'kholo|khol|chalao|chala|lagao|laga|karo|kardo|kar do|bhejo|bhej|dhundo|sunao|dikhao|bata|jagao|yaad|band|chalu|ek aur|wahi)\b',
    caseSensitive: false,
  );

  static bool _looksLikeAction(String t) =>
      _cue.hasMatch(t) || RegExp(r'[\u0900-\u097F]').hasMatch(t) || t.split(' ').length > 6;

  Future<String?> normalize({
    required String apiKey,
    required String model,
    required String userText,
    required List<ChatMessage> recent,
  }) async {
    if (apiKey.trim().isEmpty) return null;
    final text = userText.trim();
    if (text.isEmpty || text.length > 300) return null;
    if (!_looksLikeAction(text)) return null; // plain chat: skip this extra call, answer directly (faster)

    final ctx = recent.where((m) => m.role != 'system').toList();
    final tail = ctx.length > 4 ? ctx.sublist(ctx.length - 4) : ctx;
    final ctxBlock = tail.isEmpty
        ? ''
        : 'Recent chat:\n${tail.map((m) => '${m.role == 'user' ? 'User' : 'Assistant'}: ${m.text.length > 120 ? m.text.substring(0, 120) : m.text}').join('\n')}\n\n';

    final uri = Uri.parse(
      'https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${Uri.encodeComponent(apiKey.trim())}',
    );
    try {
      final resp = await http
          .post(
            uri,
            headers: {'Content-Type': 'application/json'},
            body: jsonEncode({
              'systemInstruction': {
                'parts': [
                  {'text': _prompt}
                ]
              },
              'contents': [
                {
                  'role': 'user',
                  'parts': [
                    {'text': '${ctxBlock}User message: $text'}
                  ]
                }
              ],
              'generationConfig': {'temperature': 0, 'maxOutputTokens': 80},
            }),
          )
          .timeout(const Duration(seconds: 8));
      if (resp.statusCode != 200) return null;
      final data = jsonDecode(resp.body) as Map<String, dynamic>;
      final parts = (data['candidates'] as List?)?.first?['content']?['parts'] as List?;
      if (parts == null || parts.isEmpty) return null;
      var out = parts.map((p) => p['text']?.toString() ?? '').join().trim();
      out = out.split('\n').first.replaceAll(RegExp(r'^[`"\s]+|[`"\s]+$'), '').trim();
      if (out.isEmpty || out.toUpperCase() == 'NONE') return null;
      if (!_allowed.hasMatch(out)) return null; // safety allow-list: ignore anything unexpected
      return out;
    } catch (_) {
      return null;
    }
  }
}
