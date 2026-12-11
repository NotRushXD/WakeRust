import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:image_picker/image_picker.dart';
import '../theme/hud_theme.dart';

class BottomInputBar extends StatefulWidget {
  final String hintText;
  final Color accent;
  final bool isListening;
  final void Function(String text) onSend;
  final VoidCallback onMicTap;
  final void Function(List<int> bytes, String mime, String prompt) onImage;

  const BottomInputBar({
    super.key,
    required this.hintText,
    required this.accent,
    required this.isListening,
    required this.onSend,
    required this.onMicTap,
    required this.onImage,
  });

  @override
  State<BottomInputBar> createState() => _BottomInputBarState();
}

class _BottomInputBarState extends State<BottomInputBar> {
  final TextEditingController _ctrl = TextEditingController();

  void _submit() {
    final t = _ctrl.text.trim();
    if (t.isEmpty) return;
    _ctrl.clear();
    widget.onSend(t);
  }

  Future<void> _pick() async {
    final choice = await showModalBottomSheet<String>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(leading: const Icon(Icons.photo_camera), title: const Text('Camera'), onTap: () => Navigator.pop(ctx, 'camera')),
          ListTile(leading: const Icon(Icons.folder), title: const Text('File'), onTap: () => Navigator.pop(ctx, 'file')),
        ]),
      ),
    );
    if (choice == null) return;
    String? path;
    if (choice == 'camera') {
      path = (await ImagePicker().pickImage(source: ImageSource.camera, maxWidth: 1600, imageQuality: 85))?.path;
    } else {
      path = (await FilePicker.platform.pickFiles())?.files.single.path;
    }
    if (path == null || !mounted) return;
    final p = path.toLowerCase();
    if (!(p.endsWith('.jpg') || p.endsWith('.jpeg') || p.endsWith('.png'))) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('You can only upload images here!')));
      return;
    }
    final bytes = await File(path).readAsBytes();
    if (!mounted) return;
    widget.onImage(bytes, p.endsWith('.png') ? 'image/png' : 'image/jpeg', _ctrl.text.trim());
    _ctrl.clear();
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(12, 8, 12, 10),
      decoration: BoxDecoration(
        color: HudTheme.glassSolid,
        border: Border(top: BorderSide(color: widget.accent.withValues(alpha: 0.25))),
      ),
      child: SafeArea(
        top: false,
        child: Row(
          children: [
            Expanded(
              child: TextField(
                controller: _ctrl,
                style: const TextStyle(color: HudTheme.textMain, fontSize: 14),
                textInputAction: TextInputAction.send,
                onSubmitted: (_) => _submit(),
                decoration: InputDecoration(
                  hintText: widget.hintText,
                  hintStyle: const TextStyle(color: HudTheme.textDim, fontSize: 13.5),
                  filled: true,
                  fillColor: HudTheme.bgDeep,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(22),
                    borderSide: BorderSide(color: widget.accent.withValues(alpha: 0.30)),
                  ),
                  enabledBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(22),
                    borderSide: BorderSide(color: widget.accent.withValues(alpha: 0.30)),
                  ),
                  focusedBorder: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(22),
                    borderSide: BorderSide(color: widget.accent, width: 1.4),
                  ),
                ),
              ),
            ),
            const SizedBox(width: 8),
            ElevatedButton(
              style: ElevatedButton.styleFrom(
                backgroundColor: widget.accent,
                foregroundColor: Colors.black,
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
              ),
              onPressed: _submit,
              child: const Text('SEND', style: TextStyle(fontWeight: FontWeight.w900, fontSize: 12)),
            ),
            const SizedBox(width: 6),
            InkWell(
              onTap: _pick,
              borderRadius: BorderRadius.circular(22),
              child: Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: widget.accent.withValues(alpha: 0.18),
                  border: Border.all(color: widget.accent),
                ),
                child: Icon(
                  Icons.attach_file_rounded,
                  color: widget.accent,
                  size: 21,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
