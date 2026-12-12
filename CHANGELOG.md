## 5.0.0

- Memory: teach short names ("yt = youtube", "X matlab Y"), kept until app data is cleared, works in chat and wake mode; Gemini auto-remembers facts you tell it ([[REMEMBER]] tag, stored locally).

- Chat brain fix: Gemini was given the OLDEST 10 messages (so it got stuck repeating old answers); now uses the latest turns only, plus a stronger general-assistant prompt. Plain chat skips the extra intent call (faster).
- Reset now clears every option (app settings, wake/bubble prefs, persona, API key).

- Home: removed persona cards; compact chat preview always visible.
- Settings: voice/accent/pitch/speed hidden (automatic); Reset button with confirmation; Test Notification (real notification + sound); backup buttons removed.
- Wake word: keeps listening while the app is open (pauses only while the app's own mic is recording); default sensitivity 0.8; extra pronunciation variants per persona.
- Wake: 5 s listen window then back to sleep (talking is not cut off); partial wake lock + auto-gain so it works with screen off/locked and quiet speech.
- Wake mode: complex commands (planner), Spotify, timer/alarm, battery, Gemini fallback answers (uses your own key from Settings, only after wake).
- Replaced the SpeechRecognizer fuzzy wake word with an offline open-source sherpa-onnx keyword spotter (bundled, no keys).
- New: AssistantService, WakeWordManager, PersonalityManager, OverlayManager (floating bubble), CommandHandler.
- New: personality cards on Home, wake word / bubble settings, Test Wake Word, Grant Permissions.
- Removed: RustWakeService.java.

# Changes in this version
- Fixed text-to-speech setup aborting on Android (iOS-only call removed) so voices, speaking state and Voice Picker load correctly.
- Continuous listening now restarts after silence/timeouts, not only after speaking.
- Calling another persona's name clearly (e.g. "Hey Kite" while Rust is active) switches persona.
- Importing a backup now re-schedules the real alarms and re-applies background/wake/briefing settings.
- Voice: delete alarm by name, delete calendar event ("delete dentist from calendar").
- Flashlight on/off detection no longer misfires on words containing "on".
- Unit tests no longer block the APK build.
- NEW: Locked-Screen Safety (Settings toggle, ON by default) + setup-guide section on wake word while locked.
- Launcher icon replaced with a recreation of the old Rust icon (white rounded square, blue split-X).
- FIX: typing a single word could call a contact (removed). Contact/app matching now stricter (0.72).
- FIX: everyday words (rest, trust, leo, kate...) no longer act as wake words; volume/battery/weather/persona-switch commands only trigger on real command phrases.
- Build: Flutter pinned 3.27.4, Kotlin 2.2.20, arm64-only APK.
- Build retry loop (3 tries) for network 429 errors.
