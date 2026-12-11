import 'dart:async';
import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import '../models/app_settings.dart';
import '../models/persona.dart';
import '../theme/hud_theme.dart';

class TopHudBar extends StatefulWidget {
  final PersonaProfile persona;
  final AppSettings settings;
  final int memoryCount;
  final VoidCallback onSyncLocation;
  final VoidCallback onOpenMemory;
  final VoidCallback onOpenSettings;
  final VoidCallback onOpenManual;

  const TopHudBar({
    super.key,
    required this.persona,
    required this.settings,
    required this.memoryCount,
    required this.onSyncLocation,
    required this.onOpenMemory,
    required this.onOpenSettings,
    required this.onOpenManual,
  });

  @override
  State<TopHudBar> createState() => _TopHudBarState();
}

class _TopHudBarState extends State<TopHudBar> {
  late Timer _timer;
  DateTime _now = DateTime.now();

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() => _now = DateTime.now());
    });
  }

  @override
  void dispose() {
    _timer.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final accent = widget.persona.coreColor;
    final dateStr = DateFormat('MMM dd, yyyy • hh:mm:ss a').format(_now);
    final locText = (widget.settings.lastLat != null && widget.settings.lastLon != null)
        ? 'LOC: ${widget.settings.lastCity.isNotEmpty ? widget.settings.lastCity : "Synced"} (${widget.settings.lastLat!.toStringAsFixed(4)}, ${widget.settings.lastLon!.toStringAsFixed(4)})'
        : 'LOC: Tap to Sync GPS';

    return Padding(
      padding: const EdgeInsets.fromLTRB(14, 6, 14, 4),
      child: Column(
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      widget.persona.name.toUpperCase(),
                      style: const TextStyle(
                        color: HudTheme.textMain,
                        fontSize: 22,
                        fontWeight: FontWeight.w900,
                        letterSpacing: 3.0,
                      ),
                    ),
                    Text(
                      'VOICE ASSISTANT // PRIVATE CORE',
                      style: TextStyle(
                        color: accent,
                        fontSize: 10,
                        fontWeight: FontWeight.w700,
                        letterSpacing: 1.4,
                      ),
                    ),
                  ],
                ),
              ),
              _pillBtn('MEMORY (${widget.memoryCount})', widget.onOpenMemory),
              const SizedBox(width: 6),
              _pillBtn('SETTINGS', widget.onOpenSettings),
              const SizedBox(width: 4),
              InkWell(
                onTap: widget.onOpenManual,
                borderRadius: BorderRadius.circular(10),
                child: Padding(
                  padding: const EdgeInsets.all(6),
                  child: Icon(Icons.error_outline_rounded, color: accent, size: 20),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          InkWell(
            onTap: widget.onSyncLocation,
            borderRadius: BorderRadius.circular(12),
            child: Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
              decoration: BoxDecoration(
                color: HudTheme.glass,
                borderRadius: BorderRadius.circular(12),
                border: Border.all(color: HudTheme.glassBorder),
              ),
              child: Row(
                children: [
                  Text(
                    dateStr,
                    style: const TextStyle(color: HudTheme.textMain, fontSize: 11, fontWeight: FontWeight.w600),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      locText,
                      textAlign: TextAlign.right,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(color: accent, fontSize: 11, fontWeight: FontWeight.w700),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _pillBtn(String label, VoidCallback onTap) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(10),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
        decoration: BoxDecoration(
          color: HudTheme.glass,
          borderRadius: BorderRadius.circular(10),
          border: Border.all(color: HudTheme.glassBorder),
        ),
        child: Text(
          label,
          style: const TextStyle(color: HudTheme.textMain, fontSize: 10.5, fontWeight: FontWeight.w800, letterSpacing: 0.6),
        ),
      ),
    );
  }
}
