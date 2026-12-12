import 'package:flutter/material.dart';
import '../services/assistant_controller.dart';
import '../widgets/bottom_input_bar.dart';
import '../widgets/chat_feed.dart';
import '../widgets/glowing_core.dart';
import '../widgets/hud_grid_background.dart';
import '../widgets/modals/alarm_editor_modal.dart';
import '../widgets/modals/apps_modal.dart';
import '../widgets/modals/calendar_modal.dart';
import '../widgets/modals/call_logs_modal.dart';
import '../widgets/modals/mail_modal.dart';
import '../widgets/modals/memory_modal.dart';
import '../widgets/modals/notes_lists_modal.dart';
import '../widgets/quick_action_chips.dart';
import '../widgets/reminders_card.dart';
import '../widgets/top_hud_bar.dart';
import 'settings_screen.dart';
import 'privacy_screen.dart';

class HomeScreen extends StatefulWidget {
  final AssistantController controller;
  const HomeScreen({super.key, required this.controller});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  @override
  void initState() {
    super.initState();
    widget.controller.onOpenModalRequest = _openModal;
  }

  void _openModal(String name) {
    if (!mounted) return;
    Widget sheet;
    switch (name) {
      case 'mail':
        sheet = MailModal(controller: widget.controller);
        break;
      case 'calendar':
        sheet = CalendarModal(controller: widget.controller);
        break;
      case 'call_logs':
        sheet = CallLogsModal(controller: widget.controller);
        break;
      case 'apps':
        sheet = AppsModal(controller: widget.controller);
        break;
      case 'notes':
        sheet = NotesListsModal(controller: widget.controller, startOnLists: false);
        break;
      case 'lists':
        sheet = NotesListsModal(controller: widget.controller, startOnLists: true);
        break;
      case 'alarm':
        sheet = AlarmEditorModal(controller: widget.controller);
        break;
      case 'memory':
        sheet = MemoryModal(controller: widget.controller);
        break;
      default:
        return;
    }
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => sheet,
    );
  }

  Widget _chatFeed(AssistantController c, Color accent) => ChatFeed(
        accent: accent,
        messages: c.messages,
        pendingEmail: c.pendingEmail,
        onConfirmEmail: c.confirmPendingEmail,
        onCancelEmail: c.cancelPendingEmail,
      );

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        final c = widget.controller;
        final persona = c.persona;
        final typing = MediaQuery.of(context).viewInsets.bottom > 0;
        final accent = persona.coreColor;
        final gmailUnread = (c.systemStatus['gmailUnread'] as num?)?.toInt() ?? 0;

        return Scaffold(
          body: HudGridBackground(
            accentColor: accent,
            child: SafeArea(
              bottom: false,
              child: Column(
                children: [
                  TopHudBar(
                    persona: persona,
                    settings: c.settings,
                    memoryCount: c.memoryCount,
                    onOpenMemory: () => _openModal('memory'),
                    onSyncLocation: () async {
                      final msg = await c.syncLocation();
                      if (mounted) {
                        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(msg)));
                      }
                    },
                    onOpenSettings: () {
                      Navigator.push(
                        context,
                        MaterialPageRoute(builder: (_) => SettingsScreen(controller: c)),
                      );
                    },
                    onOpenManual: () {
                      Navigator.push(
                        context,
                        MaterialPageRoute(builder: (_) => const PrivacyScreen()),
                      );
                    },
                  ),
                  const SizedBox(height: 8),
                  if (!typing)
                    Expanded(
                      child: SingleChildScrollView(
                        child: Column(children: [
                  const SizedBox(height: 6),
                  GlowingCore(
                    persona: persona,
                    state: c.coreState,
                    liveTranscript: c.liveTranscript,
                    onTap: c.toggleCoreListening,
                  ),
                  const SizedBox(height: 6),
                  RemindersCard(
                    accent: accent,
                    alarms: c.activeAlarms,
                    onAddTap: () => _openModal('alarm'),
                    onDelete: c.deleteAlarm,
                  ),
                  const SizedBox(height: 4),
                  QuickActionChips(
                    accent: accent,
                    gmailUnread: gmailUnread,
                    onCommand: c.handleUserInput,
                    onOpenModal: _openModal,
                    onClearChat: c.clearChat,
                  ),
                  const SizedBox(height: 4),
                          Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
                            child: Text(
                              c.assistantStatusText,
                              textAlign: TextAlign.center,
                              style: TextStyle(color: accent.withValues(alpha: 0.8), fontSize: 11, fontWeight: FontWeight.w700),
                            ),
                          ),
                        ]),
                      ),
                    ),
                  // Compact chat preview on the home page (fixed height); full height while typing.
                  if (typing)
                    Expanded(child: _chatFeed(c, accent))
                  else
                    SizedBox(height: 150, child: _chatFeed(c, accent)),
                  BottomInputBar(
                    hintText: persona.inputHint,
                    accent: accent,
                    isListening: c.coreState == CoreState.listening,
                    onSend: c.handleUserInput,
                    onImage: c.handleImage,
                    onMicTap: () {
                      c.continuousListening = !c.continuousListening;
                      c.toggleCoreListening();
                    },
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}
