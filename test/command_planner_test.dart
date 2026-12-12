import 'package:flutter_test/flutter_test.dart';
import 'package:rust_ai_assistant/services/command_planner.dart';

void main() {
  group('CommandPlanner', () {
    final cases = <String, List<String>>{
      'open youtube and search lofi': ['search lofi on youtube'],
      'open YouTube and play arijit singh songs': ['play arijit singh songs on youtube'],
      'search lofi in youtube': ['search lofi on youtube'],
      'play kesariya on spotify': ['play kesariya on spotify'],
      'youtube pe lofi search karo': ['search lofi on youtube'],
      'lofi youtube par chalao': ['search lofi on youtube'],
      'open whatsapp and call ravi': ['open whatsapp', 'call ravi'],
      'open chrome and search weather today': ['open chrome', 'search for weather today'],
      'turn on flashlight and set volume to max': ['turn on flashlight', 'set volume to max'],
      'call mom and then open youtube and search lofi': ['call mom', 'search lofi on youtube'],
      'search tom and jerry on youtube': ['search tom and jerry on youtube'],
      'play rock and roll': ['play rock and roll'],
      'remind me to call mom and call dad': ['remind me to call mom and call dad'],
      'send whatsapp to ravi saying hi and open youtube': ['send whatsapp to ravi saying hi and open youtube'],
      'add milk and eggs to my shopping list': ['add milk and eggs to my shopping list'],
      'call mom and dad': ['call mom and dad'],
      'open youtube aur lofi search karo': ['search lofi on youtube'],
      'open youtube': ['open youtube'],
      'please open youtube and search lofi': ['search lofi on youtube'],
    };
    cases.forEach((input, expected) {
      test(input, () => expect(CommandPlanner.plan(input), expected));
    });
  });
}
