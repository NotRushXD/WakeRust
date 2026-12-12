import 'dart:convert';
import 'dart:math';
import 'package:http/http.dart' as http;
import 'package:intl/intl.dart';
import '../models/alarm_item.dart';
import '../models/app_settings.dart';
import '../models/note_item.dart';
import '../models/persona.dart';
import 'command_planner.dart';
import 'database_service.dart';
import 'language_detector.dart';
import 'native_bridge_service.dart';

class PendingEmailDraft {
  final String to;
  final String subject;
  final String body;
  final String? replyAlertId;

  const PendingEmailDraft({
    required this.to,
    required this.subject,
    required this.body,
    this.replyAlertId,
  });
}

class CommandResult {
  final bool handled;
  final String reply;
  final PendingEmailDraft? pendingEmail;
  final String? openModal; // 'mail', 'calendar', 'call_logs', 'apps', 'notes', 'lists'
  final PersonaId? switchPersona;

  const CommandResult({
    required this.handled,
    this.reply = '',
    this.pendingEmail,
    this.openModal,
    this.switchPersona,
  });

  static const unhandled = CommandResult(handled: false);
}

/// Complete local & native command parser covering all new features + old & gold features from Rustv5.
class CommandRouter {
  final NativeBridgeService native;
  final DatabaseService db;
  final Random _rng = Random();

  static const List<String> _jokesEn = [
    'Why do programmers prefer dark mode? Because light attracts bugs!',
    'I told my phone a joke about Wi-Fi, but I do not think it got the connection.',
    'Why did the developer go broke? Because he used up all his cache.',
    'Parallel lines have so much in common. It is a shame they will never meet.',
  ];

  static const List<String> _jokesHi = [
    'Teacher ne pucha: Battery low hone par kya karte ho? Student bola: Charging par laga kar reels dekhte hain!',
    'Dost ne bola bhai life mein balance zaroori hai... maine check kiya, bank balance zero tha!',
    'Wi-Fi slow chal raha tha, router ko ghoor ke dekha toh speed badh gayi. Desi jugaad rocks!',
  ];

  CommandRouter({required this.native, required this.db});

  /// Entry point. Understands several commands in one sentence
  /// ("open youtube and search lofi", "open whatsapp and call ravi") and runs them in order.
  Future<CommandResult> route(
    String rawText, {
    required PersonaProfile persona,
    required AppSettings settings,
  }) async {
    final steps = CommandPlanner.plan(rawText);
    if (steps.length < 2) {
      return _routeOne(steps.isEmpty ? rawText : steps.first, persona: persona, settings: settings);
    }

    final replies = <String>[];
    String? failed;
    String? openModal;
    PendingEmailDraft? pendingEmail;
    PersonaId? switchPersona;
    var anyHandled = false;

    for (var i = 0; i < steps.length; i++) {
      final step = steps[i];
      final res = await _routeOne(step, persona: persona, settings: settings);
      if (res.handled) {
        anyHandled = true;
        if (res.reply.isNotEmpty) replies.add(res.reply);
        openModal = res.openModal ?? openModal;
        pendingEmail = res.pendingEmail ?? pendingEmail;
        switchPersona = res.switchPersona ?? switchPersona;
      } else {
        failed = step;
        break;
      }
      if (i < steps.length - 1) {
        // give the previous app a moment to come to the front before the next action
        await Future.delayed(const Duration(milliseconds: 1000));
      }
    }

    // Nothing understood: let the normal brain / Gemini path handle the whole sentence.
    if (!anyHandled) return CommandResult.unhandled;

    if (failed != null) {
      replies.add('${persona.userTitle}, I could not do "$failed".');
    }
    return CommandResult(
      handled: true,
      reply: replies.join(' '),
      openModal: openModal,
      pendingEmail: pendingEmail,
      switchPersona: switchPersona,
    );
  }

  Future<CommandResult> _routeOne(
    String rawText, {
    required PersonaProfile persona,
    required AppSettings settings,
  }) async {
    final text = rawText.trim();
    final lower = text.toLowerCase();
    final title = persona.userTitle;
    final style = LanguageDetector.detect(text, configuredMode: settings.languageMode);
    final isHindi = style != DetectedStyle.english;

    // 1. Persona Switch by voice
    if (RegExp(r'^(?:please\s+)?(?:switch to|change to|switch|activate|become|be)\s+(?:persona\s+)?(kite|rio|rust)\s*$').hasMatch(lower)) {
      if (lower.contains('kite')) {
        return CommandResult(
          handled: true,
          switchPersona: PersonaId.kite,
          reply: isHindi ? PersonaProfile.kite.greetingHi : PersonaProfile.kite.greetingEn,
        );
      }
      if (lower.contains('rio')) {
        return CommandResult(
          handled: true,
          switchPersona: PersonaId.rio,
          reply: isHindi ? PersonaProfile.rio.greetingHi : PersonaProfile.rio.greetingEn,
        );
      }
      if (lower.contains('rust')) {
        return CommandResult(
          handled: true,
          switchPersona: PersonaId.rust,
          reply: isHindi ? PersonaProfile.rust.greetingHi : PersonaProfile.rust.greetingEn,
        );
      }
    }

    // 2. Stop / Dismiss Alarm
    if (RegExp(r'\b(turn off|stop|dismiss|cancel)\b.*\balarm').hasMatch(lower) || lower == 'off alarm') {
      await native.dismissAllAlarms();
      return CommandResult(
        handled: true,
        reply: isHindi ? '$title, alarm band kar diya hai.' : 'Alarm dismissed, $title.',
      );
    }

    // 3. Set Reminder / Alarm / Timer (REAL Alarm-Based!)
    if (RegExp(r'\b(remind me|set (an? )?alarm|alarm laga|yaad dila|set (a )?timer|timer laga)\b').hasMatch(lower)) {
      return _handleAlarmOrReminder(text, lower, persona, isHindi);
    }

    // 4. List Active Alarms / Reminders
    if (RegExp(r'\b(active reminders|my reminders|list alarms|show alarms|what alarms)\b').hasMatch(lower)) {
      final alarms = await db.getActiveAlarms();
      if (alarms.isEmpty) {
        return CommandResult(
          handled: true,
          reply: isHindi ? '$title, abhi koi active alarm ya reminder nahi hai.' : 'You have no active alarms or reminders, $title.',
        );
      }
      final fmt = DateFormat('h:mm a, EEE');
      final summary = alarms.take(5).map((a) => '${a.title} at ${fmt.format(a.triggerTime)}').join('; ');
      return CommandResult(
        handled: true,
        reply: '$title, you have ${alarms.length} active: $summary.',
      );
    }

    // 5. Delete Alarm
    if (RegExp(r'\b(delete|remove)\b.*\b(alarm|reminder)\b').hasMatch(lower)) {
      final alarms = await db.getActiveAlarms();
      if (alarms.isEmpty) {
        return CommandResult(handled: true, reply: 'No active alarms to delete, $title.');
      }
      var target = alarms.first;
      for (final a in alarms) {
        final words = a.title.toLowerCase().split(RegExp(r'\s+')).where((w) => w.length > 2);
        if (words.any((w) => lower.contains(w))) {
          target = a;
          break;
        }
      }
      await native.cancelAlarm(target.id);
      await db.deleteAlarm(target.id);
      return CommandResult(
        handled: true,
        reply: 'Deleted alarm "${target.title}", $title.',
      );
    }

    // 6. Phone Calls, Missed Calls, Call Logs & Redial
    if (RegExp(r'\b(missed calls?|miscalls?)\b').hasMatch(lower)) {
      final logs = await native.getCallLogs(limit: 5, filter: 'missed');
      if (logs.isEmpty) {
        return CommandResult(
          handled: true,
          openModal: 'call_logs',
          reply: isHindi ? '$title, koi missed call nahi hai.' : 'No missed calls found, $title.',
        );
      }
      final names = logs.map((l) => l['name']).take(4).join(', ');
      return CommandResult(
        handled: true,
        openModal: 'call_logs',
        reply: '$title, you have ${logs.length} recent missed calls from: $names.',
      );
    }

    if (RegExp(r'\b(call logs?|call history|recent calls?)\b').hasMatch(lower)) {
      final logs = await native.getCallLogs(limit: 5, filter: 'all');
      if (logs.isEmpty) {
        return CommandResult(handled: true, openModal: 'call_logs', reply: 'Call log is empty or permission is needed, $title.');
      }
      final summary = logs.take(4).map((l) => '${l['name']} (${l['type']})').join(', ');
      return CommandResult(
        handled: true,
        openModal: 'call_logs',
        reply: 'Recent calls, $title: $summary.',
      );
    }

    if (RegExp(r'\b(redial|call back)\b').hasMatch(lower)) {
      final filter = lower.contains('missed') ? 'missed' : 'all';
      final logs = await native.getCallLogs(limit: 1, filter: filter);
      if (logs.isEmpty) {
        return CommandResult(handled: true, reply: 'No recent call found to redial, $title.');
      }
      final who = logs.first['name'].toString();
      final num = logs.first['number'].toString();
      await native.callNumber(num);
      return CommandResult(handled: true, reply: 'Calling $who now, ${title.toLowerCase()}.');
    }

    final callMatch = RegExp(r'^(?:please\s+)?(?:call|dial|phone|ring)\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (callMatch != null) {
      final target = callMatch.group(1)!.trim();
      final res = await native.callContact(target);
      if (res['ok'] == true) {
        final matchedName = res['name']?.toString() ?? target;
        final suffix = persona.id == PersonaId.rio ? 'friend' : title;
        return CommandResult(
          handled: true,
          reply: isHindi ? '$matchedName ko call laga raha hoon, $suffix.' : 'Calling $matchedName now, $suffix.',
        );
      }
      return CommandResult(
        handled: true,
        reply: '$title, ${res['error'] ?? 'could not place the call.'}',
      );
    }

    // 6b. "open YouTube and search/play X" (offline, no AI needed)
    final openAndMatch = RegExp(
            r'^(?:please\s+)?(?:open|launch|start)\s+(youtube|spotify)\s+(?:and|aur|then)?\s*(?:search(?:\s+for)?|play|chalao|chala)\s+(.+)$',
            caseSensitive: false)
        .firstMatch(text);
    if (openAndMatch != null) {
      final app = openAndMatch.group(1)!.toLowerCase();
      final q = openAndMatch.group(2)!.trim();
      final enc = Uri.encodeComponent(q);
      await native.openUrl(app == 'spotify'
          ? 'https://open.spotify.com/search/$enc'
          : 'https://www.youtube.com/results?search_query=$enc');
      return CommandResult(handled: true, reply: isHindi ? '$app par "$q" khol raha hoon, $title.' : 'Opening "$q" on $app, $title.');
    }

    // 7. Open Apps ("Open WhatsApp", "Open YouTube", "Open Instagram", etc.)
    final openAppMatch = RegExp(r'^(?:open|launch|start)\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (openAppMatch != null &&
        !lower.contains('recording') &&
        !RegExp(r'\b(and|aur|then|search|play)\b').hasMatch(openAppMatch.group(1)!.toLowerCase())) {
      final appName = openAppMatch.group(1)!.trim();
      if (appName.toLowerCase() == 'apps' || appName.toLowerCase() == 'app drawer') {
        return CommandResult(handled: true, openModal: 'apps', reply: 'Opening installed apps list, $title.');
      }
      final res = await native.launchApp(name: appName);
      if (res['ok'] == true) {
        return CommandResult(
          handled: true,
          reply: isHindi ? '${res['name']} khol raha hoon, $title.' : 'Opening ${res['name']}, $title.',
        );
      }
      return CommandResult(handled: true, reply: '$title, I could not find an installed app named $appName.');
    }

    // 8. Voice Recorder (.m4a -> Music/Rust)
    if (RegExp(r'\b(start recording|record this|record audio)\b').hasMatch(lower)) {
      final res = await native.startRecording();
      return CommandResult(
        handled: true,
        reply: res['ok'] == true
            ? (isHindi ? 'Recording shuru kar di hai, $title.' : 'Recording started, $title. Say stop recording when done.')
            : 'Could not start recording: ${res['error']}',
      );
    }
    if (RegExp(r'\b(stop recording|save recording)\b').hasMatch(lower)) {
      final res = await native.stopRecording();
      return CommandResult(
        handled: true,
        reply: res['ok'] == true
            ? 'Recording saved to ${res['path']}, $title.'
            : 'No active recording to stop, $title.',
      );
    }
    if (RegExp(r'\bdelete (?:the |last )?recording\b').hasMatch(lower)) {
      final ok = await native.deleteLastRecording();
      return CommandResult(
        handled: true,
        reply: ok ? 'Deleted the last recording, $title.' : 'No recent recording found to delete, $title.',
      );
    }

    // 9. Gmail (Check Email, Read Email, Send Email WITH MANDATORY CONFIRMATION!)
    if (RegExp(r'\b(check my email|check email|check mail|unread emails?|read email)\b').hasMatch(lower)) {
      final status = await native.gmailStatus();
      if (status['connected'] != true) {
        return CommandResult(
          handled: true,
          openModal: 'mail',
          reply: '$title, Gmail is not connected yet. Opening the Mail setup panel.',
        );
      }
      await native.gmailPoll(notify: false);
      final alerts = await native.gmailGetAlerts();
      if (alerts.isEmpty) {
        return CommandResult(handled: true, openModal: 'mail', reply: 'No urgent or unread important emails, $title.');
      }
      final top = alerts.take(3).map((a) => 'From ${a['from']}: ${a['subject']}').join('. ');
      return CommandResult(
        handled: true,
        openModal: 'mail',
        reply: '$title, you have ${alerts.length} important emails. $top.',
      );
    }

    final emailSendMatch = RegExp(
      r'^(?:send (?:an? )?email to|email)\s+([^\s]+@[^\s]+)\s+(?:saying|about|that)\s+(.+)$',
      caseSensitive: false,
    ).firstMatch(text);
    if (emailSendMatch != null) {
      final to = emailSendMatch.group(1)!.trim();
      final body = emailSendMatch.group(2)!.trim();
      final draft = PendingEmailDraft(to: to, subject: 'Message from ${persona.name}', body: body);
      return CommandResult(
        handled: true,
        pendingEmail: draft,
        reply: '$title, I prepared an email to $to saying: "$body". Do you want me to send this email? Say Yes or tap YES, SEND.',
      );
    }

    // 10. Calendar CRUD
    if (RegExp(r'\b(my calendar|events today|schedule today|today.?s events)\b').hasMatch(lower)) {
      final now = DateTime.now();
      final start = DateTime(now.year, now.month, now.day).millisecondsSinceEpoch;
      final end = DateTime(now.year, now.month, now.day, 23, 59, 59).millisecondsSinceEpoch;
      final events = await native.listCalendarEvents(start, end);
      if (events.isEmpty) {
        return CommandResult(
          handled: true,
          openModal: 'calendar',
          reply: isHindi ? '$title, aaj calendar mein koi event nahi hai.' : 'Your calendar is completely clear today, $title.',
        );
      }
      final fmt = DateFormat('h:mm a');
      final list = events.take(5).map((e) {
        final t = DateTime.fromMillisecondsSinceEpoch((e['startMs'] as num).toInt());
        return '${e['title']} at ${fmt.format(t)}';
      }).join(', ');
      return CommandResult(
        handled: true,
        openModal: 'calendar',
        reply: '$title, today on your calendar: $list.',
      );
    }

    final delCalMatch = RegExp(r'^(?:delete|remove|cancel)\s+(.+?)\s+(?:from (?:my )?calendar|event)$', caseSensitive: false).firstMatch(text);
    if (delCalMatch != null) {
      final q = delCalMatch.group(1)!.trim().toLowerCase();
      final now = DateTime.now();
      final evs = await native.listCalendarEvents(
        now.subtract(const Duration(hours: 12)).millisecondsSinceEpoch,
        now.add(const Duration(days: 30)).millisecondsSinceEpoch,
      );
      Map<String, dynamic>? hit;
      for (final e in evs) {
        final t = (e['title'] ?? '').toString().toLowerCase();
        if (t.contains(q) || q.contains(t)) {
          hit = e;
          break;
        }
      }
      if (hit == null) {
        return CommandResult(handled: true, reply: '$title, I could not find a calendar event called "$q" in the next 30 days.');
      }
      final ok = await native.deleteCalendarEvent((hit['id'] as num).toInt());
      return CommandResult(
        handled: true,
        reply: ok ? 'Deleted "${hit['title']}" from your calendar, $title.' : 'Could not delete that event, $title.',
      );
    }

    final addCalMatch = RegExp(r'^(?:add|schedule|create)\s+(.+?)\s+(?:to (?:my )?calendar|on calendar)(?:\s+at\s+(.+))?$', caseSensitive: false).firstMatch(text);
    if (addCalMatch != null) {
      final evTitle = addCalMatch.group(1)!.trim();
      final timeStr = addCalMatch.group(2) ?? text;
      final dt = parseFutureTime(timeStr) ?? DateTime.now().add(const Duration(hours: 1));
      final res = await native.addCalendarEvent(
        title: evTitle,
        startMs: dt.millisecondsSinceEpoch,
        endMs: dt.add(const Duration(hours: 1)).millisecondsSinceEpoch,
      );
      if (res['ok'] == true) {
        return CommandResult(
          handled: true,
          reply: 'Added "$evTitle" to your calendar for ${DateFormat('h:mm a, EEE').format(dt)}, $title.',
        );
      }
      return CommandResult(handled: true, reply: 'Could not add calendar event: ${res['error']}');
    }

    // 11. Daily Briefing & Weather
    if (RegExp(r'\b(daily briefing|morning briefing|preview.*briefing)\b').hasMatch(lower)) {
      final brief = await native.previewBriefing();
      return CommandResult(handled: true, reply: brief);
    }
    if (RegExp(r'\b(weather|mausam|barish ho|is it raining|will it rain|how hot|how cold)\b').hasMatch(lower)) {
      return _handleWeather(persona, settings, isHindi);
    }

    // 12. Hardware & Quick Controls
    if (RegExp(r'\b(flashlight|torch)\b').hasMatch(lower)) {
      bool? explicit;
      if (RegExp(r'\b(on|chalu|jalao)\b').hasMatch(lower)) explicit = true;
      if (RegExp(r'\b(off|band|bujhao)\b').hasMatch(lower)) explicit = false;
      final isOn = await native.toggleFlashlight(on: explicit);
      return CommandResult(
        handled: true,
        reply: isOn ? 'Flashlight turned on, $title.' : 'Flashlight turned off, $title.',
      );
    }
    if (RegExp(r'\b(?:volume (?:up|down|max|full|mute|low|high)|(?:increase|decrease|raise|lower|turn up|turn down|mute|unmute)(?: the| my)?(?: phone)? volume|set (?:the )?volume)\b').hasMatch(lower)) {
      String action = 'up';
      if (lower.contains('down') || lower.contains('lower')) action = 'down';
      else if (lower.contains('mute')) action = 'mute';
      else if (lower.contains('max') || lower.contains('full')) action = 'max';
      await native.setVolume(action);
      return CommandResult(handled: true, reply: 'Volume set to $action, $title.');
    }
    if (RegExp(r'\b(silent mode|vibrate mode|normal mode)\b').hasMatch(lower)) {
      final mode = lower.contains('silent') ? 'silent' : (lower.contains('vibrate') ? 'vibrate' : 'normal');
      await native.setRingerMode(mode);
      return CommandResult(handled: true, reply: 'Phone ringer switched to $mode mode, $title.');
    }
    if (RegExp(r'\b(phone status|battery (?:status|level|percentage|percent|left)|how much battery|(?:what.?s|check|show)(?: my)? (?:battery|storage)|storage (?:left|space)|am i online|is it charging|charging status)\b').hasMatch(lower)) {
      final st = await native.getDeviceStatus();
      final bat = st['batteryPct'] ?? '--';
      final chg = st['charging'] == true ? 'charging' : 'on battery';
      final free = st['freeStorageGb'] ?? '--';
      final net = st['online'] == true ? 'online via ${st['networkType']}' : 'offline';
      return CommandResult(
        handled: true,
        reply: '$title, battery is at $bat% ($chg), $free GB free storage, and you are $net.',
      );
    }
    if (RegExp(r'\b(wi-?fi|bluetooth|airplane mode|mobile data|hotspot|location|battery saver|nfc|dark mode)\b').hasMatch(lower) &&
        RegExp(r'\b(turn on|turn off|toggle|open|enable|disable)\b').hasMatch(lower)) {
      await native.openSystemToggle(lower);
      return CommandResult(handled: true, reply: 'Opening system toggle panel for you, $title.');
    }

    // 13. WhatsApp & SMS
    final waMatch = RegExp(r'^(?:send\s+(?:a\s+)?)?whatsapp(?:\s+message)?(?:\s+to)?\s+(.+?)\s+(?:that|saying)\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (waMatch != null) {
      await native.openWhatsApp(waMatch.group(1)!.trim(), waMatch.group(2)!.trim());
      return CommandResult(handled: true, reply: 'Opening WhatsApp message to ${waMatch.group(1)!.trim()}, $title.');
    }
    final smsMatch = RegExp(r'^(?:send\s+(?:an?\s+)?)?(?:text|sms|message)(?:\s+message)?(?:\s+to)?\s+(.+?)\s+(?:saying|that)\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (smsMatch != null) {
      await native.openSms(smsMatch.group(1)!.trim(), smsMatch.group(2)!.trim());
      return CommandResult(handled: true, reply: 'Opening SMS to ${smsMatch.group(1)!.trim()}, $title.');
    }

    // 14. Web, YouTube & Spotify
    final ytMatch = RegExp(r'^(?:play|search)\s+(.+?)\s+on\s+(youtube|spotify)$', caseSensitive: false).firstMatch(text);
    if (ytMatch != null) {
      final q = Uri.encodeComponent(ytMatch.group(1)!.trim());
      final app = ytMatch.group(2)!.toLowerCase();
      final url = app == 'spotify'
          ? 'https://open.spotify.com/search/$q'
          : 'https://www.youtube.com/results?search_query=$q';
      await native.openUrl(url);
      return CommandResult(handled: true, reply: 'Opening ${ytMatch.group(1)!.trim()} on ${ytMatch.group(2)}, $title.');
    }
    final searchMatch = RegExp(r'^search(?: for)?\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (searchMatch != null) {
      await native.openUrl('https://www.google.com/search?q=${Uri.encodeComponent(searchMatch.group(1)!.trim())}');
      return CommandResult(handled: true, reply: 'Searching Google for "${searchMatch.group(1)!.trim()}", $title.');
    }

    // 15. Notes, Shopping & To-Do Lists, Local Memory
    final noteMatch = RegExp(r'^(?:take a note|save note|note that)\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (noteMatch != null) {
      final content = noteMatch.group(1)!.trim();
      await db.saveNote(NoteItem(
        title: content.length > 28 ? '${content.substring(0, 28)}...' : content,
        body: content,
        updatedMs: DateTime.now().millisecondsSinceEpoch,
      ));
      return CommandResult(handled: true, reply: 'Note saved locally, $title.');
    }

    final listAddMatch = RegExp(r'^add\s+(.+?)\s+to\s+(?:my\s+)?(to-?do|shopping)?\s*list$', caseSensitive: false).firstMatch(text);
    if (listAddMatch != null) {
      final item = listAddMatch.group(1)!.trim();
      final type = (listAddMatch.group(2) ?? '').toLowerCase().contains('to') ? 'todo' : 'shopping';
      await db.addListEntry(type, item);
      return CommandResult(handled: true, reply: 'Added "$item" to your $type list, $title.');
    }

    if (RegExp(r'\b(what.?s on my list|show my list|my shopping list|my to-?do list)\b').hasMatch(lower)) {
      final entries = await db.getListEntries();
      if (entries.isEmpty) {
        return CommandResult(handled: true, openModal: 'lists', reply: 'Your lists are empty, $title.');
      }
      final items = entries.where((e) => !e.done).take(6).map((e) => e.text).join(', ');
      return CommandResult(handled: true, openModal: 'lists', reply: 'On your list, $title: $items.');
    }

    final memMatch = RegExp(r'^remember(?: that)?\s+(.+)$', caseSensitive: false).firstMatch(text);
    if (memMatch != null) {
      await db.addMemory(memMatch.group(1)!.trim());
      return CommandResult(handled: true, reply: 'Got it, $title. I will remember that locally.');
    }

    // 15b. Calendar Next Event & Free/Busy check
    if (RegExp(r'\b(next event|am i free)\b').hasMatch(lower)) {
      final now = DateTime.now();
      final start = lower.contains('tomorrow')
          ? DateTime(now.year, now.month, now.day + 1).millisecondsSinceEpoch
          : now.millisecondsSinceEpoch;
      final end = DateTime.fromMillisecondsSinceEpoch(start).add(const Duration(hours: 24)).millisecondsSinceEpoch;
      final evs = await native.listCalendarEvents(start, end);
      if (evs.isEmpty) {
        return CommandResult(handled: true, reply: '$title, you are completely free during that window.');
      }
      final first = evs.first;
      final dt = DateTime.fromMillisecondsSinceEpoch((first['startMs'] as num).toInt());
      return CommandResult(
        handled: true,
        reply: '$title, your next event is "${first['title']}" at ${DateFormat('h:mm a, EEE').format(dt)}.',
      );
    }

    // 15c. Currency & Unit Conversion + Random Number (Old & Gold from Rustv5)
    final curMatch = RegExp(r'convert\s+(\d+(?:\.\d+)?)\s+([a-z]{3})\s+to\s+([a-z]{3})', caseSensitive: false).firstMatch(lower);
    if (curMatch != null) {
      final amt = double.parse(curMatch.group(1)!);
      final from = curMatch.group(2)!.toUpperCase();
      final to = curMatch.group(3)!.toUpperCase();
      try {
        final r = await http.get(Uri.parse('https://open.er-api.com/v6/latest/$from')).timeout(const Duration(seconds: 8));
        if (r.statusCode == 200) {
          final rates = (jsonDecode(r.body)['rates'] as Map);
          if (rates.containsKey(to)) {
            final converted = amt * (rates[to] as num).toDouble();
            return CommandResult(handled: true, reply: '$amt $from is ${converted.toStringAsFixed(2)} $to, $title.');
          }
        }
      } catch (_) {}
    }

    final unitMatch = RegExp(r'convert\s+(\d+(?:\.\d+)?)\s*(km|miles?|mi|kg|lbs?|pounds?|c|celsius|f|fahrenheit)\s+to\s+(km|miles?|mi|kg|lbs?|pounds?|c|celsius|f|fahrenheit)', caseSensitive: false).firstMatch(lower);
    if (unitMatch != null) {
      final val = double.parse(unitMatch.group(1)!);
      final u1 = unitMatch.group(2)!.toLowerCase();
      final u2 = unitMatch.group(3)!.toLowerCase();
      double? out;
      if (u1 == 'km' && u2.startsWith('mi')) out = val * 0.621371;
      else if (u1.startsWith('mi') && u2 == 'km') out = val * 1.60934;
      else if (u1 == 'kg' && (u2.startsWith('lb') || u2.startsWith('pound'))) out = val * 2.20462;
      else if ((u1.startsWith('lb') || u1.startsWith('pound')) && u2 == 'kg') out = val * 0.453592;
      else if (u1.startsWith('c') && u2.startsWith('f')) out = (val * 9 / 5) + 32;
      else if (u1.startsWith('f') && u2.startsWith('c')) out = (val - 32) * 5 / 9;
      if (out != null) {
        return CommandResult(handled: true, reply: '$val $u1 equals ${out.toStringAsFixed(2)} $u2, $title.');
      }
    }

    final randMatch = RegExp(r'random number(?:\s+between\s+(\d+)\s+and\s+(\d+))?').firstMatch(lower);
    if (randMatch != null) {
      final lo = randMatch.group(1) != null ? int.parse(randMatch.group(1)!) : 1;
      final hi = randMatch.group(2) != null ? int.parse(randMatch.group(2)!) : 100;
      final minV = min(lo, hi), maxV = max(lo, hi);
      final n = minV + _rng.nextInt(max(1, maxV - minV + 1));
      return CommandResult(handled: true, reply: 'Your random number is $n, $title.');
    }

    // 16. Old & Gold Utilities: Coin Flip, Dice, Random Number, Tip Split, Joke
    if (RegExp(r'\b(flip a coin|coin flip|toss a coin)\b').hasMatch(lower)) {
      final side = _rng.nextBool() ? 'Heads' : 'Tails';
      return CommandResult(handled: true, reply: 'It landed on $side, $title!');
    }
    if (RegExp(r'\b(roll a? ?dice|dice roll)\b').hasMatch(lower)) {
      final n = _rng.nextInt(6) + 1;
      return CommandResult(handled: true, reply: 'You rolled a $n, $title.');
    }
    if (RegExp(r'\b(tell me a joke|joke sunao|joke)\b').hasMatch(lower)) {
      final pool = isHindi ? _jokesHi : _jokesEn;
      return CommandResult(handled: true, reply: pool[_rng.nextInt(pool.length)]);
    }
    final splitMatch = RegExp(r'split\s+(\d+(?:\.\d+)?)\s+(?:between|among|by)\s+(\d+)(?:.*?(\d+)%\s*tip)?', caseSensitive: false).firstMatch(text);
    if (splitMatch != null) {
      final amt = double.parse(splitMatch.group(1)!);
      final people = int.parse(splitMatch.group(2)!);
      final tipPct = splitMatch.group(3) != null ? double.parse(splitMatch.group(3)!) : 0.0;
      final total = amt * (1 + tipPct / 100);
      final each = total / max(1, people);
      return CommandResult(
        handled: true,
        reply: '$title, total is ${total.toStringAsFixed(2)} and each person pays ${each.toStringAsFixed(2)}.',
      );
    }

    return CommandResult.unhandled;
  }

  Future<CommandResult> _handleAlarmOrReminder(
    String text,
    String lower,
    PersonaProfile persona,
    bool isHindi,
  ) async {
    final dt = parseFutureTime(text);
    if (dt == null) {
      return CommandResult(
        handled: true,
        reply: '${persona.userTitle}, please tell me the time — for example, "Remind me to go washroom at 5 PM" or "Set a timer for 10 minutes".',
      );
    }

    final isTimer = lower.contains('timer');
    String label = text
        .replaceAll(RegExp(r'^(?:please\s+)?(?:remind me to|remind me|set an? alarm(?: for| to)?|set a timer(?: for)?|alarm laga|yaad dila)\s*', caseSensitive: false), '')
        .replaceAll(RegExp(r'\b(?:at|for|in)\s+\d{1,2}(?::\d{2})?\s*(?:a\.?m\.?|p\.?m\.?|minutes?|mins?|hours?|hrs?|seconds?|secs?|baje)\b', caseSensitive: false), '')
        .replaceAll(RegExp(r'\b(?:tomorrow|today|kal|aaj)\b', caseSensitive: false), '')
        .trim();
    if (label.isEmpty) label = isTimer ? 'Timer' : 'Voice Alarm';

    final id = DateTime.now().millisecondsSinceEpoch % 10000000;
    final kind = isTimer ? 'Timer' : (lower.contains('remind') ? 'Reminder' : 'Alarm');

    final item = AlarmItem(
      id: id,
      title: label,
      kind: kind,
      triggerAtMs: dt.millisecondsSinceEpoch,
    );
    await db.upsertAlarm(item);
    await native.scheduleAlarm(id: id, atMs: dt.millisecondsSinceEpoch, title: label, kind: kind);

    final formatted = DateFormat('h:mm a').format(dt);
    return CommandResult(
      handled: true,
      reply: isHindi
          ? '${persona.userTitle}, $formatted ka loud voice alarm set kar diya hai: "$label".'
          : '${persona.userTitle}, loud voice alarm set for $formatted: "$label".',
    );
  }

  Future<CommandResult> _handleWeather(PersonaProfile persona, AppSettings settings, bool isHindi) async {
    final lat = settings.lastLat;
    final lon = settings.lastLon;
    if (lat == null || lon == null) {
      return CommandResult(
        handled: true,
        reply: '${persona.userTitle}, tap LOC at the top bar once to sync your GPS location for live weather.',
      );
    }
    try {
      final url = Uri.parse(
        'https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto',
      );
      final resp = await http.get(url).timeout(const Duration(seconds: 10));
      if (resp.statusCode == 200) {
        final j = jsonDecode(resp.body);
        final cur = j['current'];
        final temp = cur['temperature_2m'];
        final hum = cur['relative_humidity_2m'];
        final wind = cur['wind_speed_10m'];
        final city = settings.lastCity.isNotEmpty ? settings.lastCity : 'your area';
        return CommandResult(
          handled: true,
          reply: isHindi
              ? '${persona.userTitle}, $city mein abhi $temp°C hai, humidity $hum% aur hawa $wind km/h chal rahi hai.'
              : '${persona.userTitle}, right now in $city it is $temp°C with $hum% humidity and $wind km/h wind.',
        );
      }
    } catch (_) {}
    return CommandResult(handled: true, reply: '${persona.userTitle}, unable to fetch weather right now.');
  }

  /// Parses relative ("in 10 minutes", "in 2 hours") or clock ("at 5 PM", "5:30 am", "5 baje") times.
  static DateTime? parseFutureTime(String text) {
    final now = DateTime.now();
    final lower = text.toLowerCase();

    final relMatch = RegExp(r'\b(?:in|for)\s+(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\b').firstMatch(lower);
    if (relMatch != null) {
      final val = int.parse(relMatch.group(1)!);
      final unit = relMatch.group(2)!;
      if (unit.startsWith('sec')) return now.add(Duration(seconds: val));
      if (unit.startsWith('min')) return now.add(Duration(minutes: val));
      if (unit.startsWith('h')) return now.add(Duration(hours: val));
    }

    final clockMatch = RegExp(r'\b(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?|baje)\b').firstMatch(lower);
    if (clockMatch != null) {
      int hour = int.parse(clockMatch.group(1)!);
      final minute = clockMatch.group(2) != null ? int.parse(clockMatch.group(2)!) : 0;
      final mer = clockMatch.group(3)!.replaceAll('.', '');
      if (mer == 'pm' && hour < 12) hour += 12;
      if (mer == 'am' && hour == 12) hour = 0;
      var target = DateTime(now.year, now.month, now.day, hour, minute);
      if (lower.contains('tomorrow') || lower.contains('kal') || !target.isAfter(now)) {
        target = target.add(const Duration(days: 1));
      }
      return target;
    }

    return null;
  }
}
