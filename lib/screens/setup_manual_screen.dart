import 'package:flutter/material.dart';
import '../services/assistant_controller.dart';
import '../theme/hud_theme.dart';
import '../widgets/modals/mail_modal.dart';

/// Step-by-step "How To Setup & Features Guide" with interactive "Enable Now" buttons
/// that open the exact Android system permission or Vivo/OEM setting.
class SetupManualScreen extends StatelessWidget {
  final AssistantController controller;
  const SetupManualScreen({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    final accent = controller.persona.coreColor;

    return Scaffold(
      backgroundColor: HudTheme.bgDeep,
      appBar: AppBar(
        title: Text(
          'HOW TO SETUP & FEATURES GUIDE',
          style: TextStyle(color: accent, fontWeight: FontWeight.w900, fontSize: 14.5, letterSpacing: 1.1),
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.all(14),
        children: [
          _guideCard(
            accent: accent,
            step: '1',
            title: 'How to Add Your Own FREE Gemini API Key',
            previewBox: 'Settings -> Free Gemini API Key -> Paste AIza... -> SAVE SETTINGS',
            steps: const [
              '1. Open https://aistudio.google.com/app/apikey in Chrome on your phone.',
              '2. Sign in with your Google account and tap "Create API Key" (100% Free tier, no card needed).',
              '3. Copy the key starting with "AIza...".',
              '4. Return to Rust Settings, paste it into "FREE GEMINI API KEY", and tap SAVE SETTINGS.',
              '5. Your key is stored ONLY on your phone — never sent to any third-party server.',
            ],
            buttonLabel: 'GET FREE API KEY',
            onEnable: () => controller.native.openUrl('https://aistudio.google.com/app/apikey'),
          ),
          _guideCard(
            accent: accent,
            step: '2',
            title: 'Grant Core Phone Permissions (Mic, Calls, Contacts, Calendar, GPS)',
            previewBox: 'System Status Grid -> MIC READY • CTRL READY • LOC SYNCED',
            steps: const [
              '1. Tap "Enable Now" below to allow Microphone, Phone Calls, Call Logs, Contacts, Calendar, Notifications, and Location.',
              '2. Tap the LOC pill at the top of the home screen once to lock your City + Lat/Long.',
            ],
            buttonLabel: 'ENABLE NOW',
            onEnable: () => controller.native.requestCorePermissions(),
          ),
          _guideCard(
            accent: accent,
            step: '3',
            title: 'How to Enable Background & Screen-Off Mode',
            previewBox: 'Settings -> Background & Screen-Off Mode [ON]',
            steps: const [
              '1. Keep "Background & Screen-Off Mode" switched ON in Settings.',
              '2. This keeps exact voice alarms, missed call alerts, and disconnected call alerts running even when the app is closed.',
            ],
            buttonLabel: 'ENABLE NOW',
            onEnable: () async {
              await controller.updateSettings(controller.settings.copyWith(bgModeEnabled: true));
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Background & Screen-Off Mode enabled!')));
              }
            },
          ),
          _guideCard(
            accent: accent,
            step: '4',
            title: 'How to Allow Unrestricted Battery (Prevents Android Kill)',
            previewBox: 'Android Battery -> Rust – Ai Assistant -> Unrestricted',
            steps: const [
              '1. Tap "Enable Now" below.',
              '2. Select "Allow" or "Unrestricted" so Android never puts alarms, wake word, or Gmail alerts to sleep.',
            ],
            buttonLabel: 'ENABLE NOW',
            onEnable: () => controller.native.allowUnrestrictedBattery(),
          ),
          _guideCard(
            accent: accent,
            step: '5',
            title: 'How to Allow Background Pop-ups (Vivo / iQOO / Oppo / Xiaomi Fix)',
            previewBox: 'Vivo Settings -> Permissions -> Display pop-up windows in background [ON]',
            steps: const [
              '1. On Vivo/iQOO/Xiaomi/Oppo phones, OEM battery managers block hands-free launch by default.',
              '2. Tap "Enable Now" below to open the OEM Permission Manager.',
              '3. Enable "Background pop-ups", "Autostart", and "Display over other apps".',
            ],
            buttonLabel: 'ENABLE NOW (VIVO / OEM FIX)',
            onEnable: () => controller.native.openBackgroundPopupSettings(),
          ),
          _guideCard(
            accent: accent,
            step: '6',
            title: 'How to Enable Wake Word ("Hey Rust / Hey Kite / Hey Rio")',
            previewBox: 'Settings -> "Hey Rust" Wake Word [ON] + Display Over Other Apps',
            steps: const [
              '1. First allow "Display over other apps" via Enable Now below.',
              '2. Switch ON the Wake Word toggle in Settings (OFF by default to save battery).',
              '3. Wake phrase updates automatically whenever you switch between Rust, Kite, or Rio!',
            ],
            buttonLabel: 'ENABLE OVERLAY NOW',
            onEnable: () => controller.native.allowOverlay(),
          ),
          _guideCard(
            accent: accent,
            step: '6B',
            title: 'Wake Word While the Screen Is Locked + Locked-Screen Safety',
            previewBox: 'Settings -> Wake Word [ON] + Locked-Screen Safety [ON]',
            steps: const [
              '1. Turn ON Background & Screen-Off Mode and the Wake Word, and allow Unrestricted Battery + Pop-ups (steps above).',
              '2. Open the app once after turning the wake word on (Android 14+ needs this to start the microphone service).',
              '3. Some phones (Vivo, Oppo, Xiaomi) may still stop the microphone in the background. If so, lock the app in Recents and re-check the battery settings.',
              '4. Locked-Screen Safety (ON by default): while locked, I only handle safe things like alarms, weather, jokes and questions. Calls, emails, messages, opening apps, calendar, notes and call logs wait until you unlock.',
            ],
            buttonLabel: 'ENABLE OVERLAY NOW',
            onEnable: () => controller.native.allowOverlay(),
          ),
          _guideCard(
            accent: accent,
            step: '7',
            title: 'How to Enable Gmail (Inbox Watcher + Confirmed Voice Send)',
            previewBox: 'Mail Chip -> Paste Desktop OAuth Client ID & Secret -> CONNECT GMAIL',
            steps: const [
              '1. Go to console.cloud.google.com -> Create Project -> Enable "Gmail API".',
              '2. OAuth Consent Screen -> External -> Add your Gmail under Test Users -> Click Publish App (so login never expires).',
              '3. Credentials -> Create OAuth Client ID -> Type: Desktop App -> Copy Client ID & Secret.',
              '4. Tap "Enable Now" below, paste both values, and tap Connect Gmail.',
              '5. Assistant ALWAYS asks YES/NO confirmation before sending any email and alerts you for urgent/emergency emails.',
            ],
            buttonLabel: 'ENABLE NOW (OPEN MAIL)',
            onEnable: () {
              showModalBottomSheet(
                context: context,
                isScrollControlled: true,
                backgroundColor: Colors.transparent,
                builder: (_) => MailModal(controller: controller),
              );
            },
          ),
          _guideCard(
            accent: accent,
            step: '8',
            title: 'How to Set Loud Speaking Alarms & Reminders',
            previewBox: 'Voice: "Remind me to go washroom at 5 PM" -> Loud Alarm + Spoken Voice',
            steps: const [
              '1. Tap "Enable Now" below to ensure Exact Alarms & Reminders permission is ON.',
              '2. Say "Remind me to go washroom at 5 PM" or "Set alarm for 6:30 AM".',
              '3. At the exact time, your phone rings loudly AND speaks aloud: "Sir, time to go washroom."',
            ],
            buttonLabel: 'ENABLE EXACT ALARMS',
            onEnable: () => controller.native.openExactAlarmSettings(),
          ),
          _guideCard(
            accent: accent,
            step: '9',
            title: 'How to Change Persona, Voice, Pitch/Speed & Language',
            previewBox: 'Rust (Blue • Sir)  |  Kite (Pink/Purple • Boss)  |  Rio (Red • Bhai)',
            steps: const [
              '1. In Settings, tap Rust, Kite, or Rio — Name, Core Color, Voice Pitch/Speed, Greeting, and System Prompt change instantly.',
              '2. Choose English or Hindi Mode. Hindi Mode automatically handles Hindi + Hinglish mix — no separate Hinglish toggle needed!',
              '3. Pick any installed Android TTS voice, adjust Pitch & Speed sliders, and tap TEST VOICE.',
            ],
            buttonLabel: 'GO TO SETTINGS',
            onEnable: () => Navigator.pop(context),
          ),
          _guideCard(
            accent: accent,
            step: '10',
            title: 'How to Use Fuzzy Names (Mispronounced Wake Words & Contacts)',
            previewBox: '"Rus / Rusht / Rush" -> Rust  |  "Reo / Riyo / Lio" -> Rio  |  "Kait / Kit" -> Kite',
            steps: const [
              '1. Built-in Phonetic + Levenshtein matching understands accents and misheard words automatically.',
              '2. Even words like "liiity / liy / litty" map to your active persona when confidence > 60% in wake context.',
              '3. For phone calls, say "Call Rush" or just "Rush" — it fuzzy-matches your Contacts and dials immediately!',
            ],
            buttonLabel: 'TRY VOICE NOW',
            onEnable: () => Navigator.popUntil(context, (r) => r.isFirst),
          ),
          const SizedBox(height: 20),
        ],
      ),
    );
  }

  Widget _guideCard({
    required Color accent,
    required String step,
    required String title,
    required String previewBox,
    required List<String> steps,
    required String buttonLabel,
    required VoidCallback onEnable,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(13),
      decoration: BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: accent.withValues(alpha: 0.30)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              CircleAvatar(
                radius: 12,
                backgroundColor: accent,
                child: Text(step, style: const TextStyle(color: Colors.black, fontWeight: FontWeight.w900, fontSize: 12)),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(title, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 13.5)),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
            decoration: BoxDecoration(
              color: HudTheme.bgDeep,
              borderRadius: BorderRadius.circular(8),
              border: Border.all(color: accent.withValues(alpha: 0.25)),
            ),
            child: Text(
              previewBox,
              style: TextStyle(color: accent, fontSize: 11, fontWeight: FontWeight.w700),
            ),
          ),
          const SizedBox(height: 8),
          ...steps.map((s) => Padding(
                padding: const EdgeInsets.only(bottom: 4),
                child: Text(s, style: const TextStyle(color: HudTheme.textDim, fontSize: 12, height: 1.35)),
              )),
          const SizedBox(height: 8),
          Align(
            alignment: Alignment.centerRight,
            child: ElevatedButton(
              style: ElevatedButton.styleFrom(
                backgroundColor: accent,
                foregroundColor: Colors.black,
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
              ),
              onPressed: onEnable,
              child: Text(buttonLabel, style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 11.5)),
            ),
          ),
        ],
      ),
    );
  }
}
