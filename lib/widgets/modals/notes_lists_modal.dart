import 'package:flutter/material.dart';
import '../../models/note_item.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class NotesListsModal extends StatefulWidget {
  final AssistantController controller;
  final bool startOnLists;
  const NotesListsModal({super.key, required this.controller, this.startOnLists = false});

  @override
  State<NotesListsModal> createState() => _NotesListsModalState();
}

class _NotesListsModalState extends State<NotesListsModal> {
  late bool _showLists;
  final _inputCtrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _showLists = widget.startOnLists;
  }

  @override
  void dispose() {
    _inputCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    return AnimatedBuilder(
      animation: widget.controller,
      builder: (context, _) {
        return Container(
          padding: const EdgeInsets.all(16),
          decoration: const BoxDecoration(
            color: HudTheme.bgMid,
            borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Row(
                children: [
                  ChoiceChip(
                    label: const Text('NOTES'),
                    selected: !_showLists,
                    selectedColor: accent.withValues(alpha: 0.25),
                    onSelected: (_) => setState(() => _showLists = false),
                  ),
                  const SizedBox(width: 8),
                  ChoiceChip(
                    label: const Text('SHOPPING & TO-DO'),
                    selected: _showLists,
                    selectedColor: accent.withValues(alpha: 0.25),
                    onSelected: (_) => setState(() => _showLists = true),
                  ),
                  const Spacer(),
                  IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
                ],
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _inputCtrl,
                      decoration: InputDecoration(
                        hintText: _showLists ? 'Add item to list...' : 'Write a quick local note...',
                        filled: true,
                        fillColor: HudTheme.bgDeep,
                        contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  ElevatedButton(
                    style: ElevatedButton.styleFrom(backgroundColor: accent, foregroundColor: Colors.black),
                    onPressed: () async {
                      final txt = _inputCtrl.text.trim();
                      if (txt.isEmpty) return;
                      if (_showLists) {
                        await widget.controller.db.addListEntry('todo', txt);
                        widget.controller.listEntries = await widget.controller.db.getListEntries();
                      } else {
                        await widget.controller.db.saveNote(NoteItem(
                          title: txt.length > 30 ? '${txt.substring(0, 30)}...' : txt,
                          body: txt,
                          updatedMs: DateTime.now().millisecondsSinceEpoch,
                        ));
                        widget.controller.notes = await widget.controller.db.getNotes();
                      }
                      _inputCtrl.clear();
                      widget.controller.notifyListeners();
                    },
                    child: const Text('ADD', style: TextStyle(fontWeight: FontWeight.w800)),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              SizedBox(
                height: 270,
                child: _showLists
                    ? ListView.builder(
                        itemCount: widget.controller.listEntries.length,
                        itemBuilder: (_, i) {
                          final item = widget.controller.listEntries[i];
                          return CheckboxListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            value: item.done,
                            title: Text(
                              item.text,
                              style: TextStyle(
                                decoration: item.done ? TextDecoration.lineThrough : null,
                                color: item.done ? HudTheme.textDim : HudTheme.textMain,
                              ),
                            ),
                            onChanged: (v) async {
                              await widget.controller.db.toggleListEntry(item.id!, v == true);
                              widget.controller.listEntries = await widget.controller.db.getListEntries();
                              widget.controller.notifyListeners();
                            },
                            secondary: IconButton(
                              icon: const Icon(Icons.delete_outline, size: 18, color: HudTheme.coralRed),
                              onPressed: () async {
                                await widget.controller.db.deleteListEntry(item.id!);
                                widget.controller.listEntries = await widget.controller.db.getListEntries();
                                widget.controller.notifyListeners();
                              },
                            ),
                          );
                        },
                      )
                    : ListView.builder(
                        itemCount: widget.controller.notes.length,
                        itemBuilder: (_, i) {
                          final n = widget.controller.notes[i];
                          return ListTile(
                            dense: true,
                            contentPadding: EdgeInsets.zero,
                            title: Text(n.body, style: const TextStyle(fontSize: 13)),
                            trailing: IconButton(
                              icon: const Icon(Icons.delete_outline, size: 18, color: HudTheme.coralRed),
                              onPressed: () async {
                                await widget.controller.db.deleteNote(n.id!);
                                widget.controller.notes = await widget.controller.db.getNotes();
                                widget.controller.notifyListeners();
                              },
                            ),
                          );
                        },
                      ),
              ),
            ],
          ),
        );
      },
    );
  }
}
