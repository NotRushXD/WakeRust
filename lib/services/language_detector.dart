enum DetectedStyle { english, hindiDevanagari, hinglish }

/// Auto-detects English, Devanagari Hindi, or Hinglish (Latin-script Hindi/mixed).
/// In Hindi Mode, Hindi + Hinglish are combined automatically — no separate Hinglish toggle needed.
class LanguageDetector {
  static final RegExp _devanagariRe = RegExp(r'[\u0900-\u097F]');

  static const Set<String> _hinglishMarkers = {
    'kya', 'hai', 'hain', 'kaise', 'kaisa', 'kaisi', 'bhai', 'yaar', 'kar', 'karo', 'karna',
    'batao', 'bata', 'baje', 'kal', 'aaj', 'abhi', 'mera', 'meri', 'mere', 'mujhe', 'mujhko',
    'tum', 'aap', 'nahi', 'nahin', 'haan', 'han', 'theek', 'thik', 'accha', 'achha', 'bolo',
    'lagao', 'laga', 'bhej', 'bhejo', 'kholo', 'khol', 'band', 'chalu', 'mausam', 'barish',
    'subah', 'shaam', 'raat', 'dost', 'yaad', 'dilana', 'dila', 'sunao', 'suno', 'chalo',
    'kuch', 'bahut', 'thoda', 'zyada', 'kitna', 'kitne', 'kahan', 'kab', 'kyun', 'kyu',
    'karwa', 'dena', 'de', 'do', 'le', 'lo', 'se', 'ko', 'mein', 'par', 'pe', 'aur', 'bhi',
  };

  static DetectedStyle detect(String text, {required String configuredMode}) {
    if (_devanagariRe.hasMatch(text)) {
      return DetectedStyle.hindiDevanagari;
    }
    final words = text.toLowerCase().replaceAll(RegExp(r'[^a-z\s]'), ' ').split(RegExp(r'\s+'));
    int hits = 0;
    for (final w in words) {
      if (_hinglishMarkers.contains(w)) hits++;
    }
    if (hits >= 2 || (hits >= 1 && words.length <= 4)) {
      return DetectedStyle.hinglish;
    }
    if (configuredMode == 'hi') {
      return DetectedStyle.hinglish;
    }
    return DetectedStyle.english;
  }

  static String promptInstructionFor(DetectedStyle style, String configuredMode) {
    if (style == DetectedStyle.hindiDevanagari) {
      return 'The user spoke in Hindi. Reply naturally in Hindi (Devanagari or light Hinglish mix matching them).';
    }
    if (style == DetectedStyle.hinglish || configuredMode == 'hi') {
      return 'Hindi + Hinglish auto-mode is active. Match the user\'s exact English/Hinglish mix naturally in Latin script (Hinglish).';
    }
    return 'Reply in crisp, natural English matching the active persona.';
  }
}
