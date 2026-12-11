import 'package:flutter/material.dart';

class PrivacyScreen extends StatelessWidget {
  const PrivacyScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Privacy Policy')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text("Data on your phone", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("Your settings, API key, chats, memories, notes and reminders are stored on this device."),
          const SizedBox(height: 18),
          Text("AI requests", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("Questions the app cannot handle locally, uploaded photos, recent chat, saved memories and your city are sent to Google Gemini under Google's terms. Photo requests send only the photo and your prompt."),
          const SizedBox(height: 18),
          Text("Permissions", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("Microphone, camera, location, contacts, calls, messages and calendar access are used only for the features that need them. You can revoke them in Android settings."),
          const SizedBox(height: 18),
          Text("Third-party services", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("Speech recognition, Gmail, WhatsApp, weather and similar services follow their own privacy policies."),
          const SizedBox(height: 18),
          Text("Your control", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("Clear the app data or uninstall the app to delete locally stored data."),
          const SizedBox(height: 18),
          Text("Copyright", style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
          const SizedBox(height: 6),
          const Text("© 2026 Rust Assistant. All rights reserved."),
          const SizedBox(height: 18),
        ],
      ),
    );
  }
}
