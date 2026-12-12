import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/chat_message.dart';
import '../models/persona.dart';
import 'language_detector.dart';

/// Direct on-device Gemini API client using the user's own FREE Gemini API key.
/// Zero servers, zero tracking, zero payment.
class GeminiService {
  Future<String> ask({
    required String apiKey,
    required String model,
    required PersonaProfile persona,
    required String userText,
    List<int>? imageBytes,
    String imageMime = 'image/jpeg',
    required String languageMode,
    required List<ChatMessage> history,
    required List<String> memories,
    String? locationLabel,
  }) async {
    if (apiKey.trim().isEmpty) {
      return '${persona.userTitle}, please add your free Gemini API key in Settings (see How To Setup Guide) so I can answer open-ended AI questions. All local phone commands like calls, alarms, apps, weather, notes, and calendar already work offline!';
    }

    final detected = LanguageDetector.detect(userText, configuredMode: languageMode);
    final langInstr = LanguageDetector.promptInstructionFor(detected, languageMode);
    final memBlock = memories.isEmpty ? '' : '\nUser facts remembered locally:\n- ${memories.take(40).join('\n- ')}';
    final locBlock = (locationLabel != null && locationLabel.isNotEmpty) ? '\nUser city: $locationLabel.' : '';

    final systemPrompt = '${persona.systemPrompt}\n$langInstr$locBlock$memBlock\n'
        'Current local date/time: ${DateTime.now().toLocal()}. '
        'IMPORTANT: In this chat you can only talk. You CANNOT open apps, play songs, call, set alarms or do anything on the phone; '
        'those are handled by a separate system before you. NEVER say or imply you are opening, playing, searching, setting or doing something. '
        'If the user seems to want a phone action, say briefly that you could not do it and ask them to say it simply, e.g. \"open YouTube and search <song>\". '
        'You are a capable general-purpose assistant: answer any question (facts, maths, advice, coding, writing, translation, explanations) directly and correctly. '
        'ALWAYS answer the user\'s LATEST message on its own merits; earlier turns are only context. Never repeat an earlier reply, never deflect, '
        'and never talk about your code, architecture or systems unless the user clearly asks about them (then answer briefly and honestly, without refusing). '
        'Greetings and small talk get a short friendly reply in your persona. Ignore the speaking style of earlier replies written by a different persona. '
        'LONG-TERM MEMORY: the facts listed above are things the user told you; always use them (names, nicknames, shortcuts, preferences, corrections). '
        'When the user tells you something worth remembering permanently (their name, a nickname or shortcut like "yt = youtube", a preference, a correction, a personal fact), '
        'answer normally and add ONE extra last line exactly like [[REMEMBER: short fact in third person]]. Never add it for ordinary questions or small talk. '
        'Be helpful and natural; keep it short unless the user asks for a paragraph or long answer. '
        'You can read images, summarize them and solve riddles in them. '
        'You support only English, Hindi and Hinglish. If the user writes in or asks for any other language, '
        'reply only, in your persona style: "Sorry, but I didn\'t understand this language yet".';

    // Last 12 turns (NOT the first ones), without the message being answered, strictly alternating roles.
    final contents = <Map<String, dynamic>>[];
    var recent = history.where((m) => m.role != 'system' && m.text.trim().isNotEmpty).toList();
    if (recent.isNotEmpty && recent.last.role == 'user' && recent.last.text.trim() == userText.trim()) {
      recent = recent.sublist(0, recent.length - 1);
    }
    if (recent.length > 12) recent = recent.sublist(recent.length - 12);
    for (final m in recent) {
      final role = m.role == 'user' ? 'user' : 'model';
      final text = m.text.length > 600 ? m.text.substring(0, 600) : m.text;
      if (contents.isNotEmpty && contents.last['role'] == role) {
        (contents.last['parts'] as List).first['text'] = '${(contents.last['parts'] as List).first['text']}\n$text';
      } else {
        contents.add({'role': role, 'parts': [{'text': text}]});
      }
    }
    while (contents.isNotEmpty && contents.first['role'] != 'user') {
      contents.removeAt(0);
    }
    if (contents.isNotEmpty && contents.last['role'] == 'user') {
      contents.removeLast(); // the new user turn is appended below
    }
    contents.add({
      'role': 'user',
      'parts': [
        {'text': userText},
        if (imageBytes != null) {'inlineData': {'mimeType': imageMime, 'data': base64Encode(imageBytes)}},
      ],
    });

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
                  {'text': systemPrompt}
                ],
              },
              'contents': contents,
              'generationConfig': {
                'temperature': 0.7,
                'maxOutputTokens': 1024,
              },
            }),
          )
          .timeout(const Duration(seconds: 25));

      if (resp.statusCode == 200) {
        final data = jsonDecode(resp.body) as Map<String, dynamic>;
        final candidates = data['candidates'] as List?;
        if (candidates != null && candidates.isNotEmpty) {
          final parts = candidates[0]['content']?['parts'] as List?;
          if (parts != null && parts.isNotEmpty) {
            return parts.map((p) => p['text']?.toString() ?? '').join().trim();
          }
        }
        return '${persona.userTitle}, I received an empty response. Try asking again.';
      } else {
        final err = jsonDecode(resp.body);
        final msg = err['error']?['message']?.toString() ?? 'HTTP ${resp.statusCode}';
        return '${persona.userTitle}, Gemini API returned an error: $msg';
      }
    } catch (e) {
      return '${persona.userTitle}, I could not reach Gemini right now. Check your internet connection or API key.';
    }
  }
}
