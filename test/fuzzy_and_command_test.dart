import 'package:flutter_test/flutter_test.dart';
import 'package:rust_ai_assistant/models/persona.dart';
import 'package:rust_ai_assistant/services/command_router.dart';
import 'package:rust_ai_assistant/services/fuzzy_matcher.dart';
import 'package:rust_ai_assistant/services/language_detector.dart';

void main() {
  group('FuzzyMatcher Persona & Wake Word Tests', () {
    test('Maps Rust mispronunciations accurately', () {
      for (final phrase in ['hey rus', 'hey rusht', 'hey rush', 'hey rast', 'hey rust call mom']) {
        final m = FuzzyMatcher.matchPersonaWake(phrase, PersonaProfile.rust);
        expect(m, isNotNull, reason: 'Failed on $phrase');
        expect(m!.persona.id, PersonaId.rust);
      }
    });

    test('Maps Rio mispronunciations accurately', () {
      for (final phrase in ['hey reo', 'hey riyo', 'hey lio', 'hey rio open whatsapp']) {
        final m = FuzzyMatcher.matchPersonaWake(phrase, PersonaProfile.rio);
        expect(m, isNotNull, reason: 'Failed on $phrase');
        expect(m!.persona.id, PersonaId.rio);
      }
    });

    test('Maps Kite mispronunciations accurately', () {
      for (final phrase in ['hey kait', 'hey kit', 'hey kite set alarm']) {
        final m = FuzzyMatcher.matchPersonaWake(phrase, PersonaProfile.kite);
        expect(m, isNotNull, reason: 'Failed on $phrase');
        expect(m!.persona.id, PersonaId.kite);
      }
    });

    test('Handles liiity / liy / litty misheard wake calls gracefully', () {
      for (final phrase in ['hey liiity', 'hey liy', 'hey litty']) {
        final m = FuzzyMatcher.matchPersonaWake(phrase, PersonaProfile.rust);
        expect(m, isNotNull);
        expect(m!.confidence, greaterThanOrEqualTo(0.60));
        expect(m.persona.id, PersonaId.rust);
      }
    });

    test('Fuzzy contact matching resolves Rush -> Rushabh', () {
      final matched = FuzzyMatcher.bestMatch<String>('rush', ['Mom', 'Rushabh', 'Rahul'], (s) => s);
      expect(matched, 'Rushabh');
    });
  });

  group('LanguageDetector Hindi + Hinglish Auto Tests', () {
    test('Detects Hinglish automatically without separate mode', () {
      final style = LanguageDetector.detect('bhai aaj ka mausam kaisa hai', configuredMode: 'en');
      expect(style, DetectedStyle.hinglish);
    });

    test('Detects Devanagari Hindi', () {
      final style = LanguageDetector.detect('आज मौसम कैसा है', configuredMode: 'hi');
      expect(style, DetectedStyle.hindiDevanagari);
    });
  });

  group('Alarm Time Parsing Tests', () {
    test('Parses relative minutes and clock PM times', () {
      expect(CommandRouter.parseFutureTime('Remind me to go washroom at 5 PM'), isNotNull);
      expect(CommandRouter.parseFutureTime('Set a timer for 10 minutes'), isNotNull);
    });
  });
}
