import 'package:flutter/material.dart';
import '../../services/assistant_controller.dart';
import '../../theme/hud_theme.dart';

class AppsModal extends StatefulWidget {
  final AssistantController controller;
  const AppsModal({super.key, required this.controller});

  @override
  State<AppsModal> createState() => _AppsModalState();
}

class _AppsModalState extends State<AppsModal> {
  List<Map<String, dynamic>> _all = [];
  String _query = '';
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    _all = await widget.controller.native.listInstalledApps();
    if (mounted) setState(() => _loading = false);
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.controller.persona.coreColor;
    final filtered = _query.isEmpty
        ? _all
        : _all.where((a) => a['name'].toString().toLowerCase().contains(_query.toLowerCase())).toList();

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
              Icon(Icons.apps_rounded, color: accent),
              const SizedBox(width: 8),
              Expanded(child: Text('INSTALLED APPS (${_all.length})', style: TextStyle(color: accent, fontWeight: FontWeight.w900))),
              IconButton(icon: const Icon(Icons.close), onPressed: () => Navigator.pop(context)),
            ],
          ),
          TextField(
            onChanged: (v) => setState(() => _query = v),
            decoration: InputDecoration(
              hintText: 'Search installed apps (WhatsApp, YouTube, Instagram...)',
              prefixIcon: const Icon(Icons.search_rounded, size: 18),
              filled: true,
              fillColor: HudTheme.bgDeep,
              contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            ),
          ),
          const SizedBox(height: 8),
          SizedBox(
            height: 320,
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : ListView.builder(
                    itemCount: filtered.length,
                    itemBuilder: (_, i) {
                      final app = filtered[i];
                      return ListTile(
                        dense: true,
                        contentPadding: EdgeInsets.zero,
                        leading: Icon(Icons.android_rounded, color: accent),
                        title: Text(app['name'].toString(), style: const TextStyle(fontWeight: FontWeight.w700)),
                        subtitle: Text(app['packageName'].toString(), style: const TextStyle(color: HudTheme.textDim, fontSize: 11)),
                        trailing: TextButton(
                          onPressed: () {
                            widget.controller.native.launchApp(
                              name: app['name'].toString(),
                              packageName: app['packageName'].toString(),
                            );
                            Navigator.pop(context);
                          },
                          child: Text('OPEN', style: TextStyle(color: accent, fontWeight: FontWeight.w800)),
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
