# Offline wake word (no account, no keys)

"Hey Rust", "Hey Kite" and "Hey Rio" are detected fully offline with the open-source
[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) keyword spotter (Apache-2.0).
The engine (`android/app/libs/sherpa-onnx-2.0.3.aar`) and the small model
(`android/app/src/main/assets/kws/`) are already inside this project. Nothing to download, sign up for, or configure.

## Tuning (Settings -> Wake Word Sensitivity)
- Wake word is missed: move the slider right (more sensitive).
- Triggers by mistake: move it left.

## Changing or adding a phrase
1. Edit `PHRASES` in `tools/make_keywords.py`.
2. Run: `python3 tools/make_keywords.py <model>/bpe.model <model>/tokens.txt android/app/src/main/assets/kws`
   (`bpe.model` and `tokens.txt` come from the model archive: sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01).
3. Rebuild.

## Notes
- Bundled CPUs: arm64-v8a and armeabi-v7a (virtually all phones; x86 emulators are not supported).
- Wake word listening pauses while the app is open (its own voice input uses the mic) and resumes when you leave.
- After a restart on Android 14+, open the app once (Android blocks microphone services at boot).
