import 'package:flutter/material.dart';
import '../models/chat_message.dart';
import '../services/command_router.dart';
import '../theme/hud_theme.dart';

class ChatFeed extends StatelessWidget {
  final Color accent;
  final List<ChatMessage> messages;
  final PendingEmailDraft? pendingEmail;
  final VoidCallback onConfirmEmail;
  final VoidCallback onCancelEmail;

  const ChatFeed({
    super.key,
    required this.accent,
    required this.messages,
    required this.pendingEmail,
    required this.onConfirmEmail,
    required this.onCancelEmail,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        if (pendingEmail != null) _emailConfirmBanner(pendingEmail!),
        Expanded(
          child: ListView.builder(
            reverse: true,
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
            itemCount: messages.length,
            itemBuilder: (context, index) {
              final msg = messages[messages.length - 1 - index];
              final isUser = msg.role == 'user';
              final isSys = msg.role == 'system';
              return Align(
                alignment: isUser ? Alignment.centerRight : Alignment.centerLeft,
                child: Container(
                  margin: const EdgeInsets.symmetric(vertical: 4),
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
                  constraints: BoxConstraints(maxWidth: MediaQuery.of(context).size.width * 0.82),
                  decoration: BoxDecoration(
                    color: isUser
                        ? accent.withValues(alpha: 0.18)
                        : (isSys ? HudTheme.coralRed.withValues(alpha: 0.16) : HudTheme.glass),
                    borderRadius: BorderRadius.circular(14),
                    border: Border.all(
                      color: isUser
                          ? accent.withValues(alpha: 0.45)
                          : (isSys ? HudTheme.coralRed.withValues(alpha: 0.45) : HudTheme.glassBorder),
                    ),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        isUser ? 'YOU' : (isSys ? 'SYSTEM ALERT' : msg.personaName.toUpperCase()),
                        style: TextStyle(
                          color: isUser ? accent : (isSys ? HudTheme.coralRed : accent),
                          fontSize: 9.5,
                          fontWeight: FontWeight.w800,
                          letterSpacing: 1.1,
                        ),
                      ),
                      const SizedBox(height: 3),
                      Text(
                        msg.text,
                        style: const TextStyle(color: HudTheme.textMain, fontSize: 13, height: 1.35),
                      ),
                    ],
                  ),
                ),
              );
            },
          ),
        ),
      ],
    );
  }

  Widget _emailConfirmBanner(PendingEmailDraft draft) {
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 14, vertical: 4),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: HudTheme.amber.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: HudTheme.amber.withValues(alpha: 0.65)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'CONFIRM EMAIL BEFORE SENDING',
            style: TextStyle(color: HudTheme.amber, fontSize: 11, fontWeight: FontWeight.w900, letterSpacing: 1.0),
          ),
          const SizedBox(height: 4),
          Text('To: ${draft.to}', style: const TextStyle(color: HudTheme.textMain, fontSize: 12, fontWeight: FontWeight.w700)),
          Text(draft.body, style: const TextStyle(color: HudTheme.textDim, fontSize: 12)),
          const SizedBox(height: 8),
          Row(
            children: [
              ElevatedButton(
                style: ElevatedButton.styleFrom(
                  backgroundColor: HudTheme.emerald,
                  foregroundColor: Colors.black,
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                ),
                onPressed: onConfirmEmail,
                child: const Text('YES, SEND', style: TextStyle(fontWeight: FontWeight.w800, fontSize: 12)),
              ),
              const SizedBox(width: 8),
              OutlinedButton(
                style: OutlinedButton.styleFrom(
                  foregroundColor: HudTheme.coralRed,
                  side: const BorderSide(color: HudTheme.coralRed),
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                ),
                onPressed: onCancelEmail,
                child: const Text('CANCEL', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12)),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
