import 'package:flutter/material.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class MemoryModal extends StatefulWidget {
  final AssistantController controller;
  const MemoryModal({super.key, required this.controller});

  @override
  State<MemoryModal> createState() => _MemoryModalState();
}

class _MemoryModalState extends State<MemoryModal> {
  final _ctrl = TextEditingController();
  List<Map<String, dynamic>> _rows = [];

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    _rows = await widget.controller.db.getMemoryRows();
    widget.controller.memoryCount = _rows.length;
    widget.controller.notifyListeners();
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    return Container(
      padding: EdgeInsets.fromLTRB(16, 16, 16, MediaQuery.of(context).viewInsets.bottom + 16),
      decoration: const BoxDecoration(
        color: HudTheme.bgMid,
        borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              Icon(Icons.memory_rounded, color: accent),
              const SizedBox(width: 8),
              Expanded(
                child: Text('LOCAL PRIVATE MEMORY (${_rows.length})',
                    style: TextStyle(color: accent, fontWeight: FontWeight.w900)),
              ),
              IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
            ],
          ),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _ctrl,
                  decoration: InputDecoration(
                    hintText: 'Add a fact to remember locally...',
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
                  if (_ctrl.text.trim().isEmpty) return;
                  await widget.controller.db.addMemory(_ctrl.text.trim());
                  _ctrl.clear();
                  await _load();
                },
                child: const Text('SAVE', style: TextStyle(fontWeight: FontWeight.w800)),
              ),
            ],
          ),
          const SizedBox(height: 10),
          SizedBox(
            height: 250,
            child: _rows.isEmpty
                ? const Center(
                    child: Text('No saved memories yet. Say "Remember that..." or add one above.',
                        textAlign: TextAlign.center, style: TextStyle(color: HudTheme.textDim)),
                  )
                : ListView.builder(
                    itemCount: _rows.length,
                    itemBuilder: (_, i) {
                      final r = _rows[i];
                      return ListTile(
                        dense: true,
                        contentPadding: EdgeInsets.zero,
                        leading: Icon(Icons.circle, size: 8, color: accent),
                        title: Text(r['fact'].toString(), style: const TextStyle(fontSize: 13)),
                        trailing: IconButton(
                          icon: const Icon(Icons.delete_outline, color: HudTheme.coralRed, size: 18),
                          onPressed: () async {
                            await widget.controller.db.deleteMemory((r['id'] as num).toInt());
                            await _load();
                          },
                        ),
                      );
                    },
                  ),
          ),
        ],
      ),
    );
  }
}
