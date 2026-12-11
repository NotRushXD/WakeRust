import 'dart:math';
import '../models/persona.dart';

class FuzzyPersonaMatch {
  final PersonaProfile persona;
  final double confidence;
  final String strippedCommand;
  final bool isWakeCall;

  const FuzzyPersonaMatch({
    required this.persona,
    required this.confidence,
    required this.strippedCommand,
    required this.isWakeCall,
  });
}

/// Phonetic + Levenshtein fuzzy matcher for Personas, Wake Words, Contacts & Apps.
/// Never returns "I didn't understand" for persona calls — always maps to the closest persona.
class FuzzyMatcher {
  static const List<String> _greetings = [
    'hey', 'hay', 'hi', 'hello', 'ok', 'okay', 'yo', 'he', 'a', 'oye', 'are', 'sun', 'suno'
  ];

  static const Map<PersonaId, List<String>> _personaAliases = {
    PersonaId.rust: [
      'rust', 'rus', 'rusht', 'rush', 'rast', 'russ', 'rusty'
    ],
    PersonaId.rio: [
      'rio', 'reo', 'riyo', 'lio', 'ryo', 'reyo', 'rioo'
    ],
    PersonaId.kite: [
      'kite', 'kait', 'kit', 'kyte', 'kiet', 'kight', 'kaite', 'kaitie'
    ],
  };

  static const List<String> _misheardCatchAll = [
    'liiity', 'liy', 'litty', 'lity', 'leety', 'liti'
  ];

  /// Indian-accent aware phonetic normalizer
  static String phonetic(String input) {
    var s = input.toLowerCase().replaceAll(RegExp(r'[^a-z]'), '');
    if (s.isEmpty) return '';
    s = s
        .replaceAll('ph', 'f')
        .replaceAll('sh', 's')
        .replaceAll('th', 't')
        .replaceAll('dh', 'd')
        .replaceAll('kh', 'k')
        .replaceAll('gh', 'g')
        .replaceAll(RegExp(r'ck|q|c'), 'k')
        .replaceAll('w', 'v')
        .replaceAll('z', 's')
        .replaceAll(RegExp(r'[aeiouy]+'), 'a')
        .replaceAllMapped(RegExp(r'(.)\1+'), (m) => m.group(1)!);
    return s;
  }

  static int levenshtein(String a, String b) {
    if (a == b) return 0;
    if (a.isEmpty) return b.length;
    if (b.isEmpty) return a.length;
    final dp = List.generate(a.length + 1, (_) => List<int>.filled(b.length + 1, 0));
    for (int i = 0; i <= a.length; i++) {
      dp[i][0] = i;
    }
    for (int j = 0; j <= b.length; j++) {
      dp[0][j] = j;
    }
    for (int i = 1; i <= a.length; i++) {
      for (int j = 1; j <= b.length; j++) {
        final cost = a[i - 1] == b[j - 1] ? 0 : 1;
        dp[i][j] = min(
          min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
          dp[i - 1][j - 1] + cost,
        );
      }
    }
    return dp[a.length][b.length];
  }

  static double similarity(String a, String b) {
    final ca = a.toLowerCase().trim();
    final cb = b.toLowerCase().trim();
    if (ca.isEmpty || cb.isEmpty) return 0.0;
    if (ca == cb) return 1.0;

    final maxLen = max(ca.length, cb.length);
    final levScore = 1.0 - (levenshtein(ca, cb) / maxLen);

    final pa = phonetic(ca);
    final pb = phonetic(cb);
    final pMax = max(1, max(pa.length, pb.length));
    final pScore = 1.0 - (levenshtein(pa, pb) / pMax);

    return max(levScore, pScore * 0.95);
  }

  /// Detects if the utterance starts with a wake call or fuzzy persona name,
  /// maps misheard words (including liiity/liy/litty at >60% or calling context),
  /// and strips the wake prefix so the remaining command can execute cleanly.
  static FuzzyPersonaMatch? matchPersonaWake(String utterance, PersonaProfile activePersona) {
    final cleaned = utterance.trim().toLowerCase().replaceAll(RegExp(r'[^a-z0-9\s]'), ' ').trim();
    if (cleaned.isEmpty) return null;
    final words = cleaned.split(RegExp(r'\s+'));
    if (words.isEmpty) return null;

    // Check first 3 tokens for greeting + persona or standalone persona
    for (int i = 0; i < min(words.length, 3); i++) {
      final token = words[i];
      final hasGreeting = i > 0 && _greetings.contains(words[i - 1]);

      // Check misheard catch-all ("liiity", "liy", "litty") -> map to active persona
      double catchScore = 0.0;
      for (final m in _misheardCatchAll) {
        catchScore = max(catchScore, similarity(token, m));
      }
      if (catchScore >= 0.60 && (hasGreeting || words.length <= 2)) {
        final rest = words.sublist(i + 1).join(' ').trim();
        return FuzzyPersonaMatch(
          persona: activePersona,
          confidence: catchScore,
          strippedCommand: rest,
          isWakeCall: true,
        );
      }

      // Score against all personas, giving slight priority to active persona
      PersonaProfile bestPersona = activePersona;
      double bestScore = 0.0;

      for (final p in PersonaProfile.all) {
        final aliases = _personaAliases[p.id] ?? [p.name.toLowerCase()];
        for (final alias in aliases) {
          var s = similarity(token, alias);
          if (p.id == activePersona.id) s = min(1.0, s + 0.04);
          if (s > bestScore) {
            bestScore = s;
            bestPersona = p;
          }
        }
      }

      if ((hasGreeting && bestScore >= 0.60) || (i == 0 && bestScore >= 0.88)) {
        final rest = words.sublist(i + 1).join(' ').trim();
        return FuzzyPersonaMatch(
          persona: bestPersona,
          confidence: bestScore,
          strippedCommand: rest,
          isWakeCall: true,
        );
      }
    }
    return null;
  }

  /// Fuzzy-matches a query against a list of candidates (Contacts, Apps, etc.)
  static T? bestMatch<T>(String query, List<T> items, String Function(T) labelOf, {double threshold = 0.55}) {
    final q = query.trim().toLowerCase();
    if (q.isEmpty || items.isEmpty) return null;
    T? bestItem;
    double bestScore = 0.0;
    for (final item in items) {
      final label = labelOf(item).toLowerCase().trim();
      double score = similarity(q, label);
      if (label == q) score = 1.0;
      else if (label.startsWith(q) || label.contains(q)) score = max(score, 0.90);
      for (final token in label.split(RegExp(r'\s+'))) {
        score = max(score, similarity(q, token));
      }
      if (score > bestScore) {
        bestScore = score;
        bestItem = item;
      }
    }
    return bestScore >= threshold ? bestItem : null;
  }
}
