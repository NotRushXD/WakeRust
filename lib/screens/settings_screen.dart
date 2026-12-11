import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/app_settings.dart';
import '../models/persona.dart';
import '../services/assistant_controller.dart';
import '../theme/hud_theme.dart';
import '../widgets/modals/mail_modal.dart';
import 'setup_manual_screen.dart';

class SettingsScreen extends StatefulWidget {
  final AssistantController controller;
  const SettingsScreen({super.key, required this.controller});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late AppSettings _draft;
  late TextEditingController _apiKeyCtrl;

  static const Map<String, String> _accents = {
    'en-IN': 'English (India) en-IN',
    'en-US': 'English (US) en-US',
    'en-GB': 'English (UK) en-GB',
    'hi-IN': 'Hindi (India) hi-IN',
  };

  @override
  void initState() {
    super.initState();
    _draft = widget.controller.settings;
    _apiKeyCtrl = TextEditingController(text: _draft.geminiApiKey);
    widget.controller.refreshSystemStatus();
  }

  @override
  void dispose() {
    _apiKeyCtrl.dispose();
    super.dispose();
  }

  PersonaProfile get _activePersona => PersonaProfile.fromId(_draft.personaId);

  Future<void> _save({bool showToast = true}) async {
    final next = _draft.copyWith(geminiApiKey: _apiKeyCtrl.text.trim());
    _draft = next;
    await widget.controller.updateSettings(next);
    if (showToast && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Settings saved locally!')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final accent = _activePersona.coreColor;
    final st = widget.controller.systemStatus;
    final hasKey = _apiKeyCtrl.text.trim().isNotEmpty;

    final statusTiles = [
      ('MIC', st['mic'] == true ? 'READY' : 'OFF', st['mic'] == true),
      ('TTS', widget.controller.ttsReady ? 'READY' : 'OFF', widget.controller.ttsReady),
      ('CTRL', st['ctrl'] == true ? 'READY' : 'LIMITED', st['ctrl'] == true),
      ('BG CORE', _draft.bgModeEnabled ? 'ON' : 'OFF', _draft.bgModeEnabled),
      (_activePersona.wakeTileLabel, _draft.wakeWordEnabled ? 'ON' : 'OFF', _draft.wakeWordEnabled),
      ('GMAIL', st['gmail'] == true ? 'ON' : 'OFF', st['gmail'] == true),
      ('LOC', st['locSynced'] == true ? 'SYNCED' : 'UNSYNCED', st['locSynced'] == true),
      ('PROXY', hasKey ? 'SET' : 'NOT SET', hasKey),
    ];

    final voices = widget.controller.availableVoices;
    final voiceOptions = <Map<String, String>>[
      {'name': '', 'locale': _draft.speechAccent, 'label': 'System Default (${_draft.speechAccent})'},
      ...(() {
        final lang = _draft.speechAccent.substring(0, 2).toLowerCase();
        final matching = voices.where((v) => v['locale']!.toLowerCase().replaceAll('_', '-').startsWith(lang)).toList();
        return matching.isNotEmpty ? matching : voices;
      })().map((v) => {
            'name': v['name']!,
            'locale': v['locale']!,
            'label': '${v['locale']} • ${v['name']}',
          }),
    ];
    final currentVoiceKey = voiceOptions.any((v) => v['name'] == _draft.voiceName) ? _draft.voiceName : '';

    return Scaffold(
      backgroundColor: HudTheme.bgDeep,
      appBar: AppBar(
        title: Text(
          '${_activePersona.name.toUpperCase()} SETTINGS',
          style: TextStyle(color: accent, fontWeight: FontWeight.w900, letterSpacing: 1.3, fontSize: 16),
        ),
        actions: [
          TextButton.icon(
            icon: Icon(Icons.menu_book_rounded, color: accent, size: 18),
            label: Text('MANUAL', style: TextStyle(color: accent, fontWeight: FontWeight.w800)),
            onPressed: () {
              Navigator.push(
                context,
                MaterialPageRoute(builder: (_) => SetupManualScreen(controller: widget.controller)),
              );
            },
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(14),
        children: [
          // 1. SYSTEM STATUS GRID (exact 8-tile HUD status grid)
          GridView.builder(
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
              crossAxisCount: 2,
              crossAxisSpacing: 8,
              mainAxisSpacing: 8,
              childAspectRatio: 4.1,
            ),
            itemCount: statusTiles.length,
            itemBuilder: (_, i) {
              final tile = statusTiles[i];
              final ok = tile.$3;
              return Container(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                decoration: BoxDecoration(
                  color: HudTheme.bgMid,
                  borderRadius: BorderRadius.circular(10),
                  border: Border.all(
                    color: ok ? HudTheme.emerald.withValues(alpha: 0.45) : HudTheme.glassBorder,
                  ),
                ),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Flexible(
                      child: Text(
                        tile.$1,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(color: HudTheme.textDim, fontSize: 11, fontWeight: FontWeight.w700),
                      ),
                    ),
                    Text(
                      tile.$2,
                      style: TextStyle(
                        color: ok ? HudTheme.textMain : HudTheme.textDim,
                        fontSize: 11.5,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                  ],
                ),
              );
            },
          ),
          const SizedBox(height: 14),

          // 3. PERSONA SWITCHER (Rust / Kite / Rio)
          _sectionTitle('ACTIVE PERSONA', accent),
          const SizedBox(height: 8),
          Row(
            children: PersonaProfile.all.map((p) {
              final sel = _draft.personaId == p.id.name;
              return Expanded(
                child: GestureDetector(
                  onTap: () async {
                    setState(() {
                      _draft = _draft.copyWith(
                        personaId: p.id.name,
                        voicePitch: p.defaultPitch,
                        voiceSpeed: p.defaultSpeed,
                      );
                    });
                    await widget.controller.switchPersona(p.id);
                    await widget.controller.speak(
                      _draft.languageMode == 'hi' ? p.greetingHi : p.greetingEn,
                    );
                  },
                  child: Container(
                    margin: const EdgeInsets.symmetric(horizontal: 3),
                    padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 6),
                    decoration: BoxDecoration(
                      color: sel ? p.coreColor.withValues(alpha: 0.22) : HudTheme.bgMid,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: sel ? p.coreColor : HudTheme.glassBorder, width: sel ? 1.8 : 1),
                    ),
                    child: Column(
                      children: [
                        Container(
                          width: 14,
                          height: 14,
                          decoration: BoxDecoration(
                            color: p.coreColor,
                            shape: BoxShape.circle,
                            boxShadow: [BoxShadow(color: p.coreColor, blurRadius: 8)],
                          ),
                        ),
                        const SizedBox(height: 5),
                        Text(p.name, style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 13)),
                        Text('${p.gender} • ${p.userTitle}', style: const TextStyle(color: HudTheme.textDim, fontSize: 10)),
                      ],
                    ),
                  ),
                ),
              );
            }).toList(),
          ),
          const SizedBox(height: 16),

          // 3b. WAKE WORD (OFFLINE) & FLOATING BUBBLE
          _sectionTitle('WAKE WORD & FLOATING BUBBLE', accent),
          const SizedBox(height: 8),
          AnimatedBuilder(
            animation: widget.controller,
            builder: (context, _) {
              final cfg = widget.controller.assistantConfig;
              return Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    margin: const EdgeInsets.only(bottom: 8),
                    padding: const EdgeInsets.fromLTRB(14, 10, 14, 4),
                    decoration: BoxDecoration(
                      color: HudTheme.bgMid,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: HudTheme.glassBorder),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text('Wake Word Sensitivity',
                            style: TextStyle(fontWeight: FontWeight.w700, fontSize: 13.5)),
                        const Text('Higher = hears you more easily but may trigger by mistake. Lower = stricter.',
                            style: TextStyle(color: HudTheme.textDim, fontSize: 11.5)),
                        Slider(
                          min: 0.1,
                          max: 0.95,
                          value: ((cfg['sensitivity'] as num?)?.toDouble() ?? 0.7).clamp(0.1, 0.95).toDouble(),
                          onChanged: (v) => setState(() {
                            widget.controller.assistantConfig['sensitivity'] = v;
                          }),
                          onChangeEnd: (v) => widget.controller.setWakeSensitivity(v),
                        ),
                      ],
                    ),
                  ),
                  _toggleTile(
                    title: 'Floating Bubble',
                    subtitle: 'Colored bubble over any app when you say the wake word (needs "Display over other apps")',
                    value: cfg['bubble'] != false,
                    onChanged: (v) => widget.controller.setBubbleEnabled(v),
                  ),
                  _toggleTile(
                    title: 'Show Dot While Sleeping',
                    subtitle: 'Small faded 30dp dot when asleep. OFF (default): nothing is shown until you say the wake word.',
                    value: cfg['sleepDot'] == true,
                    onChanged: (v) => widget.controller.setSleepDotEnabled(v),
                  ),
                  _actionBtn('Test Wake Word ("${_activePersona.wakePhrase}")', Icons.hearing_rounded,
                      () => widget.controller.testWakeWord()),
                  if (widget.controller.wakeTestMessage.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 8, left: 4),
                      child: Text(widget.controller.wakeTestMessage,
                          style: TextStyle(color: accent, fontSize: 12, fontWeight: FontWeight.w700)),
                    ),
                  _actionBtn('Grant Permissions (Mic, Calls, Contacts, Overlay, Notifications)',
                      Icons.verified_user_rounded, () => widget.controller.grantAssistantPermissions()),
                ],
              );
            },
          ),
          const SizedBox(height: 16),

          // 4. LANGUAGE MODE (English vs Combined Hindi + Hinglish Auto)
          _sectionTitle('LANGUAGE MODE', accent),
          const SizedBox(height: 6),
          Row(
            children: [
              Expanded(
                child: ChoiceChip(
                  label: const Center(child: Text('English (IN/US/UK)')),
                  selected: _draft.languageMode == 'en',
                  selectedColor: accent.withValues(alpha: 0.28),
                  onSelected: (_) => setState(() => _draft = _draft.copyWith(
                        languageMode: 'en',
                        speechAccent: _draft.speechAccent.startsWith('en') ? _draft.speechAccent : 'en-IN',
                        voiceName: _draft.speechAccent.startsWith('en') ? _draft.voiceName : '',
                        voiceLocale: _draft.speechAccent.startsWith('en') ? _draft.voiceLocale : 'en-IN',
                      )),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: ChoiceChip(
                  label: const Center(child: Text('Hindi + Hinglish Auto')),
                  selected: _draft.languageMode == 'hi',
                  selectedColor: accent.withValues(alpha: 0.28),
                  onSelected: (_) => setState(() => _draft = _draft.copyWith(
                        languageMode: 'hi',
                        speechAccent: 'hi-IN',
                        voiceName: '',
                        voiceLocale: 'hi-IN',
                      )),
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),

          // 5. FREE GEMINI API KEY (LOCAL ONLY)
          _sectionTitle('FREE GEMINI API KEY (STORED LOCALLY ONLY)', accent),
          const SizedBox(height: 6),
          TextField(
            controller: _apiKeyCtrl,
            obscureText: true,
            onChanged: (_) => setState(() {}),
            decoration: InputDecoration(
              hintText: 'Paste your free AIza... Gemini API key',
              filled: true,
              fillColor: HudTheme.bgMid,
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            ),
          ),
          const SizedBox(height: 14),

          // 6. CORE TOGGLES
          _toggleTile(
            title: 'Background & Screen-Off Mode',
            subtitle: 'Keeps alarms, missed call & disconnected call alerts working when app is closed',
            value: _draft.bgModeEnabled,
            onChanged: (v) async {
              setState(() => _draft = _draft.copyWith(bgModeEnabled: v));
              await _save(showToast: false);
            },
          ),
          _toggleTile(
            title: 'Background Listening ("${_activePersona.wakePhrase}")',
            subtitle: 'Offline wake word. Keeps listening when the app is closed or the screen is off.',
            value: _draft.wakeWordEnabled,
            onChanged: (v) async {
              setState(() => _draft = _draft.copyWith(wakeWordEnabled: v));
              await _save(showToast: false);
            },
          ),
          _toggleTile(
            title: 'Locked-Screen Safety',
            subtitle: 'While the phone is locked, calls, emails, messages, opening apps, calendar, notes & call logs wait until you unlock. Alarms, weather, jokes & questions still work.',
            value: _draft.lockedSafetyEnabled,
            onChanged: (v) async {
              setState(() => _draft = _draft.copyWith(lockedSafetyEnabled: v));
              await _save(showToast: false);
            },
          ),
          _toggleTile(
            title: 'Daily Briefing (5:00 AM)',
            subtitle: 'Weather + Calendar + Reminders notification. Tap to hear aloud.',
            value: _draft.dailyBriefingEnabled,
            onChanged: (v) async {
              setState(() => _draft = _draft.copyWith(dailyBriefingEnabled: v));
              await _save(showToast: false);
            },
          ),
          _toggleTile(
            title: 'Weather Change Alerts',
            subtitle: 'Notifies for rain, snow, storm, or 8°C temperature swing',
            value: _draft.weatherAlertsEnabled,
            onChanged: (v) async {
              setState(() => _draft = _draft.copyWith(weatherAlertsEnabled: v));
              await _save(showToast: false);
            },
          ),
          const SizedBox(height: 10),

          FutureBuilder<SharedPreferences>(
            future: SharedPreferences.getInstance(),
            builder: (context, snap) => StatefulBuilder(
              builder: (context, refresh) => SwitchListTile(
                title: const Text('Call Summary'),
                subtitle: const Text('After a call, show a summary with a Save button (needs BG Core on).'),
                value: snap.data?.getBool('call_summary') ?? true,
                onChanged: (v) async {
                  await snap.data?.setBool('call_summary', v);
                  refresh(() {});
                },
              ),
            ),
          ),

          // 7. ACTION BUTTONS (EXACT SCREENSHOT MATCH)
          _actionBtn('GMAIL: WATCH INBOX & SEND EMAILS', Icons.mail_outline_rounded, () {
            showModalBottomSheet(
              context: context,
              isScrollControlled: true,
              backgroundColor: Colors.transparent,
              builder: (_) => MailModal(controller: widget.controller),
            );
          }),
          _actionBtn('PREVIEW MY BRIEFING NOW', Icons.wb_sunny_outlined, () async {
            final text = await widget.controller.native.previewBriefing();
            await widget.controller.speak(text);
            if (mounted) {
              showDialog(
                context: context,
                builder: (_) => AlertDialog(
                  backgroundColor: HudTheme.bgMid,
                  title: const Text('Daily Briefing Preview'),
                  content: Text(text),
                  actions: [TextButton(onPressed: () => Navigator.pop(context), child: const Text('OK'))],
                ),
              );
            }
          }),
          _actionBtn('ALLOW UNRESTRICTED BATTERY (RECOMMENDED)', Icons.battery_saver_rounded, () {
            widget.controller.native.allowUnrestrictedBattery();
          }),
          _actionBtn('ALLOW "DISPLAY OVER OTHER APPS" (FOR WAKE WORD)', Icons.layers_outlined, () {
            widget.controller.native.allowOverlay();
          }),
          _actionBtn('ALLOW BACKGROUND POP-UPS (VIVO / OEM FIX)', Icons.phonelink_setup_rounded, () {
            widget.controller.native.openBackgroundPopupSettings();
          }),
          const SizedBox(height: 14),

          // 8. SPEECH ACCENT & VOICE PICKER DROPDOWNS + PITCH/SPEED SLIDERS
          _sectionTitle('SPEECH RECOGNITION ACCENT', accent),
          const SizedBox(height: 6),
          DropdownButtonFormField<String>(
            value: _accents.containsKey(_draft.speechAccent) ? _draft.speechAccent : 'en-IN',
            dropdownColor: HudTheme.bgMid,
            decoration: InputDecoration(
              filled: true,
              fillColor: HudTheme.bgMid,
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            ),
            items: _accents.entries
                .map((e) => DropdownMenuItem(value: e.key, child: Text(e.value)))
                .toList(),
            onChanged: (v) {
              if (v != null) {
                setState(() {
                  final sameLang = _draft.voiceLocale.toLowerCase().startsWith(v.substring(0, 2).toLowerCase());
                  _draft = _draft.copyWith(
                    speechAccent: v,
                    languageMode: v.startsWith('hi') ? 'hi' : 'en',
                    voiceName: sameLang ? _draft.voiceName : '',
                    voiceLocale: sameLang ? _draft.voiceLocale : v,
                  );
                });
              }
            },
          ),
          const SizedBox(height: 12),

          _sectionTitle('VOICE PICKER (ALL SYSTEM TTS VOICES)', accent),
          const SizedBox(height: 6),
          DropdownButtonFormField<String>(
            value: currentVoiceKey,
            isExpanded: true,
            dropdownColor: HudTheme.bgMid,
            decoration: InputDecoration(
              filled: true,
              fillColor: HudTheme.bgMid,
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            ),
            items: voiceOptions
                .map((v) => DropdownMenuItem(
                      value: v['name'],
                      child: Text(v['label']!, overflow: TextOverflow.ellipsis),
                    ))
                .toList(),
            onChanged: (v) {
              final found = voiceOptions.firstWhere((e) => e['name'] == v, orElse: () => voiceOptions.first);
              setState(() => _draft = _draft.copyWith(voiceName: found['name'], voiceLocale: found['locale']));
            },
          ),
          const SizedBox(height: 12),

          Text('Voice Pitch: ${_draft.voicePitch.toStringAsFixed(2)}', style: const TextStyle(fontWeight: FontWeight.w700)),
          Slider(
            value: _draft.voicePitch.clamp(0.60, 1.40),
            min: 0.60,
            max: 1.40,
            divisions: 16,
            onChanged: (v) => setState(() => _draft = _draft.copyWith(voicePitch: v)),
          ),

          Text('Voice Speed: ${_draft.voiceSpeed.toStringAsFixed(2)}', style: const TextStyle(fontWeight: FontWeight.w700)),
          Slider(
            value: _draft.voiceSpeed.clamp(0.70, 1.40),
            min: 0.70,
            max: 1.40,
            divisions: 14,
            onChanged: (v) => setState(() => _draft = _draft.copyWith(voiceSpeed: v)),
          ),
          const SizedBox(height: 10),

          // 9. SAVE / TEST / BACKUP BUTTONS
          SizedBox(
            width: double.infinity,
            child: ElevatedButton(
              style: ElevatedButton.styleFrom(
                backgroundColor: accent,
                foregroundColor: Colors.black,
                padding: const EdgeInsets.symmetric(vertical: 13),
              ),
              onPressed: _save,
              child: const Text('SAVE SETTINGS', style: TextStyle(fontWeight: FontWeight.w900, letterSpacing: 1.1)),
            ),
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: () async {
                    await _save(showToast: false);
                    await widget.controller.speak(
                      _draft.languageMode == 'hi' ? _activePersona.greetingHi : _activePersona.greetingEn,
                    );
                  },
                  child: const Text('TEST VOICE'),
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: OutlinedButton(
                  onPressed: () => widget.controller.native.testNotificationSound(),
                  child: const Text('TEST NOTIFICATION SOUND', textAlign: TextAlign.center, style: TextStyle(fontSize: 11.5)),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  icon: const Icon(Icons.upload_file_rounded, size: 17),
                  label: const Text('EXPORT BACKUP'),
                  onPressed: () async {
                    final msg = await widget.controller.exportBackup();
                    if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
                  },
                ),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: OutlinedButton.icon(
                  icon: const Icon(Icons.download_rounded, size: 17),
                  label: const Text('IMPORT BACKUP'),
                  onPressed: () async {
                    final msg = await widget.controller.importBackup();
                    if (mounted) {
                      setState(() {
                        _draft = widget.controller.settings;
                        _apiKeyCtrl.text = _draft.geminiApiKey;
                      });
                      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
                    }
                  },
                ),
              ),
            ],
          ),
          const SizedBox(height: 24),
        ],
      ),
    );
  }

  Widget _sectionTitle(String text, Color accent) {
    return Text(
      text,
      style: TextStyle(color: accent, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.0),
    );
  }

  Widget _toggleTile({
    required String title,
    required String subtitle,
    required bool value,
    required ValueChanged<bool> onChanged,
  }) {
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: HudTheme.glassBorder),
      ),
      child: SwitchListTile(
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13.5)),
        subtitle: Text(subtitle, style: const TextStyle(color: HudTheme.textDim, fontSize: 11.5)),
        value: value,
        onChanged: onChanged,
      ),
    );
  }

  Widget _actionBtn(String label, IconData icon, VoidCallback onTap) {
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.only(bottom: 8),
      child: OutlinedButton.icon(
        style: OutlinedButton.styleFrom(
          alignment: Alignment.centerLeft,
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
          side: const BorderSide(color: HudTheme.glassBorder),
          backgroundColor: HudTheme.bgMid,
          foregroundColor: HudTheme.textMain,
        ),
        icon: Icon(icon, size: 18, color: _activePersona.coreColor),
        label: Text(label, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w700)),
        onPressed: onTap,
      ),
    );
  }
}
