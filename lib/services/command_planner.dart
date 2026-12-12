/// Turns one spoken/typed sentence into an ordered list of simple commands.
///
///   "open youtube and search lofi"          -> ["search lofi on youtube"]
///   "open whatsapp and call ravi"           -> ["open whatsapp", "call ravi"]
///   "youtube pe lofi search karo"           -> ["search lofi on youtube"]
///   "search tom and jerry on youtube"       -> unchanged (the "and" is part of the title)
///
/// It only splits at "and / then / aur / phir" when what follows really starts a new command,
/// and never splits message-like commands (send, remind, note, shopping lists).
/// The same rules exist in Kotlin (CommandHandler.kt) for the wake word flow.
class CommandPlanner {
  CommandPlanner._();

  static const String _apps = r'(youtube|you tube|spotify)';
  static const String _tail = r'(?:\s+(?:karo|kar do|kardo|do))?';
  static const String _starters =
      r"(?:please\s+)?(?:open|launch|start|call|dial|phone|ring|search|play|find|watch|google|send|text|message|whatsapp|set|remind|turn|switch|add|take|check|show|tell|what|what's|whats|delete|remove|mute|unmute|volume|increase|decrease|raise|lower|flashlight|torch|go to|record|read|navigate|convert|flip a|roll a|remember|close|sleep|stop)\b";
  static const String _noSplit =
      r'^(?:please\s+)?(?:remind me|take a note|note that|remember|send|text|message|whatsapp|email|mail)\b|^(?:please\s+)?add\b.*\blist\b';
  static const String _conn = r'(?:,\s*)?\b(and then|and|then|aur phir|phir|aur|after that)\b\s+';

  static RegExp _r(String p) => RegExp(p, caseSensitive: false);
  static String _app(String s) => s.toLowerCase().replaceAll(' ', '');

  /// Rewrites the many ways of saying "search/play X on YouTube/Spotify" into one canonical form.
  static String canon(String input) {
    final t = input.trim().replaceAll(RegExp(r'\s+'), ' ');

    // "open youtube aur lofi search karo"
    var m = _r(r'^(?:please\s+)?(?:open|launch|start)\s+' + _apps +
            r'(?:\s+app)?\s*,?\s*(?:and|aur|then)?\s*(.+?)\s+(?:search|play|chalao|chala|lagao|dhundo|sunao|dikhao)' + _tail + r'$')
        .firstMatch(t);
    if (m != null && !_r(r'^(?:search|play|find|watch|chalao|chala|for)\b').hasMatch(m.group(2)!)) {
      return 'search ${m.group(2)!.trim()} on ${_app(m.group(1)!)}';
    }

    // "open youtube and search/play X"
    m = _r(r'^(?:please\s+)?(?:open|launch|start)\s+' + _apps +
            r'(?:\s+app)?\s*,?\s*(?:and\s+|then\s+|aur\s+)?(search|play|find|watch|chalao|chala)(?:\s+for)?\s+(.+)$')
        .firstMatch(t);
    if (m != null) {
      final app = _app(m.group(1)!);
      final verb = (app == 'spotify' || m.group(2)!.toLowerCase() == 'play') ? 'play' : 'search';
      return '$verb ${m.group(3)!.trim()} on $app';
    }

    // "search X in/on/at youtube"
    m = _r(r'^(?:please\s+)?(search|find|play|watch)(?:\s+for)?\s+(.+?)\s+(?:in|on|at|inside)\s+(?:the\s+)?' + _apps + r'(?:\s+app)?$')
        .firstMatch(t);
    if (m != null) {
      final app = _app(m.group(3)!);
      final verb = (app == 'spotify' || m.group(1)!.toLowerCase() == 'play') ? 'play' : 'search';
      return '$verb ${m.group(2)!.trim()} on $app';
    }

    // Hinglish: "youtube pe lofi search karo"
    m = _r(r'^' + _apps + r'\s+(?:pe|par|mein|me)\s+(.+?)\s+(?:search|play|chalao|chala|lagao|dhundo|sunao|dikhao)' + _tail + r'$')
        .firstMatch(t);
    if (m != null) return 'search ${m.group(2)!.trim()} on ${_app(m.group(1)!)}';

    // Hinglish: "lofi youtube par chalao"
    m = _r(r'^(.+?)\s+' + _apps + r'\s+(?:pe|par|mein|me)\s+(?:search|play|chalao|chala|lagao|dhundo|sunao|dikhao)' + _tail + r'$')
        .firstMatch(t);
    if (m != null) return 'search ${m.group(1)!.trim()} on ${_app(m.group(2)!)}';

    return t;
  }

  /// Splits at connectors that are followed by a new command.
  static List<String> split(String input) {
    final t = input.trim();
    if (_r(_noSplit).hasMatch(t)) return [t];
    final cuts = <List<int>>[];
    for (final m in _r(_conn).allMatches(t)) {
      if (m.start > 0 && _r('^$_starters').hasMatch(t.substring(m.end))) {
        cuts.add([m.start, m.end]);
      }
    }
    if (cuts.isEmpty) return [t];
    final parts = <String>[];
    var pos = 0;
    for (final c in cuts) {
      parts.add(_trim(t.substring(pos, c[0])));
      pos = c[1];
    }
    parts.add(_trim(t.substring(pos)));
    final clean = parts.where((p) => p.isNotEmpty).toList();
    if (clean.isEmpty || !_r('^$_starters').hasMatch(clean.first)) return [t];
    return clean;
  }

  static String _trim(String s) => s.replaceAll(RegExp(r'^[ ,]+|[ ,]+$'), '');

  /// Full plan: split -> canonical form -> carry "which app is open" into follow-up parts
  /// ("open youtube" + "search lofi" => "search lofi on youtube").
  static List<String> plan(String text) {
    final parts = split(text.trim())
        .map((p) => canon(p.replaceFirst(_r(r'^please\s+'), '')))
        .toList();
    final out = <String>[];
    String? lastApp;
    for (var p in parts) {
      final open = _r(r'^(?:please\s+)?(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?$').firstMatch(p);
      if (open != null) {
        lastApp = open.group(1)!.toLowerCase().replaceAll('you tube', 'youtube');
      } else {
        final s = _r(r'^(search|find|play|watch)(?:\s+for)?\s+(.+)$').firstMatch(p);
        if (s != null && lastApp != null && !' ${s.group(2)!.toLowerCase()} '.contains(' on ')) {
          final q = s.group(2)!;
          if (lastApp == 'youtube') {
            p = '${s.group(1)!.toLowerCase() == 'play' ? 'play' : 'search'} $q on youtube';
          } else if (lastApp == 'spotify') {
            p = 'play $q on spotify';
          } else if (lastApp == 'chrome' || lastApp == 'google' || lastApp == 'browser') {
            p = 'search for $q';
          }
        }
      }
      // "open youtube" directly followed by "search X on youtube" is redundant
      final mm = _r(r'^(?:search|play) .+ on (youtube|spotify)$').firstMatch(p);
      if (mm != null && out.isNotEmpty) {
        final a = mm.group(1)!.toLowerCase();
        final prev = out.last.toLowerCase();
        if (prev == 'open $a' || prev == 'launch $a' || prev == 'start $a') {
          out[out.length - 1] = p;
          continue;
        }
      }
      out.add(p);
    }
    return out;
  }
}
