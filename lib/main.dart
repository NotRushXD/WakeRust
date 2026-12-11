import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'screens/home_screen.dart';
import 'services/assistant_controller.dart';
import 'theme/hud_theme.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(const SystemUiOverlayStyle(
    statusBarColor: Colors.transparent,
    statusBarIconBrightness: Brightness.light,
  ));
  runApp(const RustAiAssistantApp());
}

class RustAiAssistantApp extends StatefulWidget {
  const RustAiAssistantApp({super.key});

  @override
  State<RustAiAssistantApp> createState() => _RustAiAssistantAppState();
}

class _RustAiAssistantAppState extends State<RustAiAssistantApp> {
  final AssistantController _controller = AssistantController();

  @override
  void initState() {
    super.initState();
    _controller.init();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        return MaterialApp(
          title: 'Rust – Ai Assistant',
          debugShowCheckedModeBanner: false,
          theme: HudTheme.build(_controller.persona.coreColor),
          home: HomeScreen(controller: _controller),
        );
      },
    );
  }
}
