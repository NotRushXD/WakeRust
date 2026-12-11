# Rust – Ai Assistant (Flutter Android App)

100% private, on-device JARVIS-style Android AI voice assistant built in **Flutter (Dart)** with a full native Android Kotlin/Java bridge. No server, no subscription, no tracking — uses your own **free Gemini API key** stored locally on your phone.

## New: Offline Wake Word + Floating Bubble
Offline wake word ("Hey Rust / Hey Kite / Hey Rio") using open-source sherpa-onnx keyword spotting (no account, no keys), a colored floating bubble over any app
(Rust blue, Kite pink, Rio orange), and a foreground service that keeps listening when the app is closed.
Everything is bundled, so there is nothing to set up. See **WAKEWORD_NOTES.md** for tuning.

## Key Features
- **Dark Navy HUD Interface**: Grid background, live Date/Time/LOC (City + Lat/Long), animated pulsing **Glowing Core**, active **Voice Reminders & Alarms** card, Quick Action Chips, and dynamic bottom input bar.
- **3 Instant-Switch Personas**:
  - **Rust (Default, Male)** – Calm JARVIS butler ("Sir"), Pitch 0.90, Speed 1.00, Blue Core.
  - **Kite (Female)** – Friendly & energetic ("Boss"), Pitch 1.10, Speed 1.05, Pink/Purple Core.
  - **Rio (Male)** – Rugged, witty desi friend ("Bhai / Friend"), Pitch 0.80, Speed 1.00, Red Core.
- **Fuzzy Name & Wake Word Matching**: Phonetic + Levenshtein distance matching handles mispronunciations (`rus, rusht, rush, rast` -> Rust; `reo, riyo, lio` -> Rio; `kait, kit` -> Kite; `liiity, liy, litty` -> active persona) and fuzzy contact lookup.
- **Combined Hindi + Hinglish Auto Mode**: Choose English or Hindi; Hindi mode automatically detects Hindi, Hinglish, or mixed speech and replies in the same mix.
- **Full Native Android Phone Access**:
  - **Loud Speaking Alarms & Reminders**: Real exact alarms (`AlarmManager.setAlarmClock`) that ring loudly AND speak aloud in your persona's voice.
  - **Phone Calls & Call Logs**: Direct calling, fuzzy contact matching, call logs viewer, plus real-time **missed call** AND **disconnected / not-connected call** notifications.
  - **Gmail Watcher & Confirmed Send**: Background inbox watcher for urgent/emergency emails + voice read/reply/send (always asks explicit YES/NO confirmation before sending).
  - **Installed Apps Launcher**: Lists all launchable apps (Play Protect safe via `<queries>`) and opens them by voice ("Open WhatsApp", "Open YouTube").
  - **Calendar Sync**: View, add, and delete events directly on your device calendar.
  - **Daily 5:00 AM Briefing & Weather Change Alerts**: Weather + Calendar + Reminders notification that reads aloud on tap, plus "Preview My Briefing Now".
  - **Old & Gold Utilities**: `.m4a` Voice Recorder (`Music/Rust`), Flashlight, Volume, Ringer, Media controls, Phone Status, System Quick Toggles, WhatsApp/SMS intents, Local Notes, Shopping & To-Do Lists, Local Memory, Tip Splitter, Coin Flip, Dice, Jokes, and full **JSON Export / Import Backup**.
- **Built-in Step-by-Step Setup Manual**: Inside Settings -> **How To Setup & Features Guide** with **Enable Now** buttons for every permission, Vivo/OEM background pop-ups fix, unrestricted battery, and free Gemini API key setup.

## Auto-Build APK via GitHub Actions
1. Create a new GitHub repository and upload all files in this ZIP (keep the `.github` folder!).
2. Push to `main`.
3. Open the **Actions** tab -> **Build Rust AI Assistant APK** runs automatically (`flutter pub get` -> `flutter test` -> `flutter build apk`).
4. Download **Rust-Ai-Assistant-Release-APK** (or Debug APK) from the workflow artifacts and install on your Android phone.
