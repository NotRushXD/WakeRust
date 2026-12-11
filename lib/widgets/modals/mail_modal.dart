import 'package:flutter/material.dart';
import '../../services/assistant_controller.dart';
import '../../services/command_router.dart';
import '../../theme/hud_theme.dart';

class MailModal extends StatefulWidget {
  final AssistantController controller;
  const MailModal({super.key, required this.controller});

  @override
  State<MailModal> createState() => _MailModalState();
}

class _MailModalState extends State<MailModal> {
  final _clientIdCtrl = TextEditingController();
  final _clientSecretCtrl = TextEditingController();
  final _vipCtrl = TextEditingController();
  final _toCtrl = TextEditingController();
  final _subjCtrl = TextEditingController();
  final _bodyCtrl = TextEditingController();

  Map<String, dynamic> _status = {};
  List<Map<String, dynamic>> _alerts = [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    _status = await widget.controller.native.gmailStatus();
    _alerts = await widget.controller.native.gmailGetAlerts();
    _vipCtrl.text = (_status['vip'] ?? '').toString();
    if (mounted) setState(() => _loading = false);
  }

  @override
  void dispose() {
    _clientIdCtrl.dispose();
    _clientSecretCtrl.dispose();
    _vipCtrl.dispose();
    _toCtrl.dispose();
    _subjCtrl.dispose();
    _bodyCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    final connected = _status['connected'] == true;
    final watching = _status['watching'] == true;

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: const BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: _loading
          ? const SizedBox(height: 220, child: Center(child: CircularProgressIndicator()))
          : SingleChildScrollView(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Icon(Icons.mail_rounded, color: accent),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          'GMAIL WATCHER & VOICE MAIL',
                          style: TextStyle(color: accent, fontWeight: FontWeight.w900, letterSpacing: 1.1),
                        ),
                      ),
                      IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
                    ],
                  ),
                  Text(
                    connected
                        ? 'Connected: ${_status['account'] ?? 'Gmail Account'}'
                        : 'Not connected. Paste your free Google Cloud Desktop OAuth Client ID & Secret.',
                    style: const TextStyle(color: HudTheme.textDim, fontSize: 12),
                  ),
                  const SizedBox(height: 10),
                  if (!connected) ...[
                    _field(_clientIdCtrl, 'Google OAuth Client ID'),
                    const SizedBox(height: 8),
                    _field(_clientSecretCtrl, 'Google OAuth Client Secret', obscure: true),
                    const SizedBox(height: 8),
                    SizedBox(
                      width: double.infinity,
                      child: ElevatedButton(
                        style: ElevatedButton.styleFrom(backgroundColor: accent, foregroundColor: Colors.black),
                        onPressed: () async {
                          final r = await widget.controller.native.gmailSignIn(
                            _clientIdCtrl.text.trim(),
                            _clientSecretCtrl.text.trim(),
                          );
                          await _load();
                          if (mounted) {
                            ScaffoldMessenger.of(context).showSnackBar(
                              SnackBar(content: Text(r['ok'] == true ? 'Gmail connected!' : 'Sign-in: ${r['error'] ?? 'Check browser'}')),
                            );
                          }
                        },
                        child: const Text('CONNECT GMAIL', style: TextStyle(fontWeight: FontWeight.w800)),
                      ),
                    ),
                  ] else ...[
                    SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      title: const Text('Watch Inbox for Urgent / Emergency Emails', style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w700)),
                      subtitle: const Text('Notifies even when app is closed. Ignores promotions.', style: TextStyle(fontSize: 11.5, color: HudTheme.textDim)),
                      value: watching,
                      onChanged: (v) async {
                        await widget.controller.native.gmailSetWatching(v);
                        await _load();
                      },
                    ),
                    _field(_vipCtrl, 'VIP Urgent Senders / Keywords (comma separated)'),
                    const SizedBox(height: 6),
                    SizedBox(
                      width: double.infinity,
                      child: OutlinedButton(
                        onPressed: () async {
                          await widget.controller.native.gmailSaveConfig(vip: _vipCtrl.text.trim(), interval: 10);
                          if (mounted) {
                            ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('VIP & watch interval saved!')));
                          }
                        },
                        child: const Text('SAVE VIP & INTERVAL'),
                      ),
                    ),
                    const SizedBox(height: 6),
                    Row(
                      children: [
                        Expanded(
                          child: OutlinedButton(
                            onPressed: () async {
                              await widget.controller.native.gmailPoll(notify: false);
                              await _load();
                            },
                            child: const Text('CHECK NOW'),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: OutlinedButton(
                            style: OutlinedButton.styleFrom(foregroundColor: HudTheme.coralRed),
                            onPressed: () async {
                              await widget.controller.native.gmailSignOut();
                              await _load();
                            },
                            child: const Text('DISCONNECT'),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 12),
                    Text('COMPOSE EMAIL (ALWAYS CONFIRMS BEFORE SENDING)',
                        style: TextStyle(color: accent, fontSize: 11, fontWeight: FontWeight.w800)),
                    const SizedBox(height: 6),
                    _field(_toCtrl, 'Recipient email (e.g. name@gmail.com)'),
                    const SizedBox(height: 6),
                    _field(_subjCtrl, 'Subject'),
                    const SizedBox(height: 6),
                    _field(_bodyCtrl, 'Message body', maxLines: 2),
                    const SizedBox(height: 8),
                    SizedBox(
                      width: double.infinity,
                      child: ElevatedButton(
                        style: ElevatedButton.styleFrom(backgroundColor: accent, foregroundColor: Colors.black),
                        onPressed: () {
                          if (_toCtrl.text.trim().isEmpty || _bodyCtrl.text.trim().isEmpty) return;
                          widget.controller.pendingEmail = PendingEmailDraft(
                            to: _toCtrl.text.trim(),
                            subject: _subjCtrl.text.trim().isEmpty ? 'Message from ${widget.controller.persona.name}' : _subjCtrl.text.trim(),
                            body: _bodyCtrl.text.trim(),
                          );
                          widget.controller.notifyListeners();
                          Navigator.pop(context);
                          widget.controller.speak(
                            '${widget.controller.persona.userTitle}, please confirm if you want me to send this email to ${_toCtrl.text.trim()}.',
                          );
                        },
                        child: const Text('PREPARE DRAFT & ASK CONFIRMATION', style: TextStyle(fontWeight: FontWeight.w800)),
                      ),
                    ),
                    const SizedBox(height: 14),
                    Text('URGENT & IMPORTANT INBOX ALERTS (${_alerts.length})',
                        style: TextStyle(color: accent, fontSize: 11, fontWeight: FontWeight.w800)),
                    const SizedBox(height: 6),
                    if (_alerts.isEmpty)
                      const Text('No urgent alerts right now.', style: TextStyle(color: HudTheme.textDim, fontSize: 12))
                    else
                      ..._alerts.take(8).map((a) => ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            title: Text((a['subject'] ?? '(No subject)').toString(), style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
                            subtitle: Text('${a['from'] ?? ''}\n${a['snippet'] ?? ''}', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 11.5, color: HudTheme.textDim)),
                            trailing: IconButton(
                              icon: Icon(Icons.volume_up_rounded, color: accent, size: 20),
                              onPressed: () => widget.controller.speak('Email from ${a['from']}. Subject: ${a['subject']}. ${a['snippet']}'),
                            ),
                          )),
                  ],
                ],
              ),
            ),
    );
  }

  Widget _field(TextEditingController c, String hint, {bool obscure = false, int maxLines = 1}) {
    return TextField(
      controller: c,
      obscureText: obscure,
      maxLines: maxLines,
      style: const TextStyle(fontSize: 13),
      decoration: InputDecoration(
        hintText: hint,
        filled: true,
        fillColor: HudTheme.bgDeep,
        contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
      ),
    );
  }
}
