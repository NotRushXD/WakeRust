import 'dart:convert';
import 'package:shared_preferences/shared_preferences.dart';

/// Short names the user teaches ("yt = youtube"). Stored on the phone until the user clears app data.
/// The Kotlin wake-word side reads the same key ("flutter.rust_aliases_v1").
class AliasStore {
  static const String _key = 'rust_aliases_v1';

  static const Map<String, String> defaults = {
    'yt': 'youtube',
    'insta': 'instagram',
    'ig': 'instagram',
    'fb': 'facebook',
    'wa': 'whatsapp',
    'whatsap': 'whatsapp',
    'watsapp': 'whatsapp',
    'tg': 'telegram',
    'gpay': 'google pay',
    'gmaps': 'google maps',
    'maps': 'google maps',
    'playstore': 'play store',
    'torch': 'flashlight',
  };

  static Map<String, String>? _cache;

  static Future<Map<String, String>> _load() async {
    if (_cache != null) return _cache!;
    final out = <String, String>{...defaults};
    try {
      final sp = await SharedPreferences.getInstance();
      final raw = sp.getString(_key);
      if (raw != null) {
        final m = jsonDecode(raw) as Map<String, dynamic>;
        m.forEach((k, v) => out[k.toString()] = v.toString());
      }
    } catch (_) {}
    _cache = out;
    return out;
  }

  static final RegExp _teach = RegExp(
    r'^(?:remember(?: that)?|yaad rakho(?: ki)?|note that)?\s*([a-z0-9][a-z0-9 ]{0,24}?)\s*'
    r'(?:=|->|means|mean|matlab|ka matlab hai|ka matlab|ko bolte hain|ko kehte hain|is short for|stands for|is same as|ko samjho)\s*'
    r'([a-z0-9][a-z0-9 ]{1,40})$',
    caseSensitive: false,
  );
  static final RegExp _question = RegExp(r'^(what|who|how|why|when|where|kya|kaun|kab|kaise|kyun|does|do|is|are)\b|\?', caseSensitive: false);

  /// If [text] teaches a short name, stores it and returns a confirmation; otherwise null.
  static Future<String?> tryLearn(String text) async {
    final t = text.trim().replaceAll(RegExp(r'[.!]+$'), '');
    if (t.isEmpty || _question.hasMatch(t)) return null;
    final m = _teach.firstMatch(t);
    if (m == null) return null;
    final left = m.group(1)!.trim().toLowerCase();
    final right = m.group(2)!.trim().toLowerCase();
    if (left.split(' ').length > 3 || right.split(' ').length > 4 || left == right) return null;
    final map = await _load();
    map[left] = right;
    try {
      final sp = await SharedPreferences.getInstance();
      final custom = <String, String>{};
      map.forEach((k, v) {
        if (defaults[k] != v) custom[k] = v;
      });
      await sp.setString(_key, jsonEncode(custom));
    } catch (_) {}
    return "Got it. '$left' now means '$right'. I will remember it.";
  }

  /// Replaces known short names (whole words) with what they mean.
  static Future<String> apply(String text) async {
    final map = await _load();
    var out = text;
    final keys = map.keys.toList()..sort((a, b) => b.length.compareTo(a.length));
    for (final k in keys) {
      final v = map[k]!;
      if (v.toLowerCase().split(' ').contains(k)) continue; // e.g. "maps" -> "google maps"
      out = out.replaceAllMapped(
        RegExp('\\b${RegExp.escape(k)}\\b', caseSensitive: false),
        (_) => v,
      );
    }
    return out;
  }
}
