class AppSettings {
  final String personaId;
  final String languageMode; // 'en' or 'hi' (Hindi + Hinglish auto)
  final String speechAccent; // 'en-IN', 'en-US', 'en-GB', 'hi-IN'
  final String voiceName;
  final String voiceLocale;
  final double voicePitch;
  final double voiceSpeed;
  final String geminiApiKey;
  final String geminiModel;
  final bool bgModeEnabled;
  final bool wakeWordEnabled;
  final bool lockedSafetyEnabled; // block private actions while phone is locked
  final int wakeWindowSeconds;
  final bool dailyBriefingEnabled;
  final bool weatherAlertsEnabled;
  final String lastCity;
  final double? lastLat;
  final double? lastLon;

  const AppSettings({
    this.personaId = 'rust',
    this.languageMode = 'en',
    this.speechAccent = 'en-IN',
    this.voiceName = '',
    this.voiceLocale = 'en-IN',
    this.voicePitch = 0.90,
    this.voiceSpeed = 1.00,
    this.geminiApiKey = '',
    this.geminiModel = 'gemini-3.5-flash-lite',
    this.bgModeEnabled = true,
    this.wakeWordEnabled = false,
    this.lockedSafetyEnabled = true,
    this.wakeWindowSeconds = 6,
    this.dailyBriefingEnabled = false,
    this.weatherAlertsEnabled = false,
    this.lastCity = '',
    this.lastLat,
    this.lastLon,
  });

  AppSettings copyWith({
    String? personaId,
    String? languageMode,
    String? speechAccent,
    String? voiceName,
    String? voiceLocale,
    double? voicePitch,
    double? voiceSpeed,
    String? geminiApiKey,
    String? geminiModel,
    bool? bgModeEnabled,
    bool? wakeWordEnabled,
    bool? lockedSafetyEnabled,
    int? wakeWindowSeconds,
    bool? dailyBriefingEnabled,
    bool? weatherAlertsEnabled,
    String? lastCity,
    double? lastLat,
    double? lastLon,
  }) {
    return AppSettings(
      personaId: personaId ?? this.personaId,
      languageMode: languageMode ?? this.languageMode,
      speechAccent: speechAccent ?? this.speechAccent,
      voiceName: voiceName ?? this.voiceName,
      voiceLocale: voiceLocale ?? this.voiceLocale,
      voicePitch: voicePitch ?? this.voicePitch,
      voiceSpeed: voiceSpeed ?? this.voiceSpeed,
      geminiApiKey: geminiApiKey ?? this.geminiApiKey,
      geminiModel: geminiModel ?? this.geminiModel,
      bgModeEnabled: bgModeEnabled ?? this.bgModeEnabled,
      wakeWordEnabled: wakeWordEnabled ?? this.wakeWordEnabled,
      lockedSafetyEnabled: lockedSafetyEnabled ?? this.lockedSafetyEnabled,
      wakeWindowSeconds: wakeWindowSeconds ?? this.wakeWindowSeconds,
      dailyBriefingEnabled: dailyBriefingEnabled ?? this.dailyBriefingEnabled,
      weatherAlertsEnabled: weatherAlertsEnabled ?? this.weatherAlertsEnabled,
      lastCity: lastCity ?? this.lastCity,
      lastLat: lastLat ?? this.lastLat,
      lastLon: lastLon ?? this.lastLon,
    );
  }

  Map<String, dynamic> toJson() => {
        'personaId': personaId,
        'languageMode': languageMode,
        'speechAccent': speechAccent,
        'voiceName': voiceName,
        'voiceLocale': voiceLocale,
        'voicePitch': voicePitch,
        'voiceSpeed': voiceSpeed,
        'geminiApiKey': geminiApiKey,
        'geminiModel': geminiModel,
        'bgModeEnabled': bgModeEnabled,
        'wakeWordEnabled': wakeWordEnabled,
        'lockedSafetyEnabled': lockedSafetyEnabled,
        'wakeWindowSeconds': wakeWindowSeconds,
        'dailyBriefingEnabled': dailyBriefingEnabled,
        'weatherAlertsEnabled': weatherAlertsEnabled,
        'lastCity': lastCity,
        'lastLat': lastLat,
        'lastLon': lastLon,
      };

  factory AppSettings.fromJson(Map<String, dynamic> j) => AppSettings(
        personaId: (j['personaId'] ?? 'rust').toString(),
        languageMode: (j['languageMode'] ?? 'en').toString(),
        speechAccent: (j['speechAccent'] ?? 'en-IN').toString(),
        voiceName: (j['voiceName'] ?? '').toString(),
        voiceLocale: (j['voiceLocale'] ?? 'en-IN').toString(),
        voicePitch: (j['voicePitch'] as num?)?.toDouble() ?? 0.90,
        voiceSpeed: (j['voiceSpeed'] as num?)?.toDouble() ?? 1.00,
        geminiApiKey: (j['geminiApiKey'] ?? '').toString(),
        geminiModel: (j['geminiModel'] ?? 'gemini-3.5-flash-lite').toString().replaceFirst(RegExp(r'^gemini-2\..*'), 'gemini-3.5-flash-lite'),
        bgModeEnabled: j['bgModeEnabled'] != false,
        wakeWordEnabled: j['wakeWordEnabled'] == true,
        lockedSafetyEnabled: j['lockedSafetyEnabled'] != false,
        wakeWindowSeconds: (j['wakeWindowSeconds'] as num?)?.toInt() ?? 6,
        dailyBriefingEnabled: j['dailyBriefingEnabled'] == true,
        weatherAlertsEnabled: j['weatherAlertsEnabled'] == true,
        lastCity: (j['lastCity'] ?? '').toString(),
        lastLat: (j['lastLat'] as num?)?.toDouble(),
        lastLon: (j['lastLon'] as num?)?.toDouble(),
      );
}
