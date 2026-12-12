import 'dart:async';
import 'dart:convert';
import 'package:flutter/services.dart';

/// Flutter bridge to RustNativeBridge.java via MethodChannel + EventChannel.
class NativeBridgeService {
  static const MethodChannel _channel = MethodChannel('com.rust.assistant/native');
  static const EventChannel _events = EventChannel('com.rust.assistant/events');

  Stream<Map<String, dynamic>> get eventStream =>
      _events.receiveBroadcastStream().map((e) => Map<String, dynamic>.from(e as Map));

  Future<Map<String, dynamic>> getSystemStatus() async {
    try {
      final res = await _channel.invokeMethod('getSystemStatus');
      return Map<String, dynamic>.from(res as Map);
    } catch (_) {
      return {};
    }
  }

  Future<void> requestCorePermissions() async {
    try {
      await _channel.invokeMethod('requestCorePermissions');
    } catch (_) {}
  }

  Future<void> allowUnrestrictedBattery() async => _invokeVoid('allowUnrestrictedBattery');
  Future<void> allowOverlay() async => _invokeVoid('allowOverlay');
  Future<void> openBackgroundPopupSettings() async => _invokeVoid('openBackgroundPopupSettings');
  Future<void> openExactAlarmSettings() async => _invokeVoid('openExactAlarmSettings');
  Future<void> openAppSettings() async => _invokeVoid('openAppSettings');
  Future<void> testNotificationSound() async => _invokeVoid('testNotificationSound');

  Future<Map<String, dynamic>> getCurrentLocation() async {
    try {
      final res = await _channel.invokeMethod('getCurrentLocation');
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<bool> setBackgroundServiceEnabled(bool enabled) async {
    try {
      return (await _channel.invokeMethod('setBackgroundServiceEnabled', {'enabled': enabled})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> setWakeWordEnabled(bool enabled, {required String persona, required String lang}) async {
    try {
      return (await _channel.invokeMethod('setWakeWordEnabled', {
            'enabled': enabled,
            'persona': persona,
            'lang': lang,
          })) ==
          true;
    } catch (_) {
      return false;
    }
  }

  Future<Map<String, dynamic>> getAssistantConfig() async {
    try {
      final res = await _channel.invokeMethod('getAssistantConfig');
      return Map<String, dynamic>.from(res as Map);
    } catch (_) {
      return {};
    }
  }

  Future<void> resetAssistantPrefs() async => _invokeVoid('resetAssistantPrefs');

  Future<void> setAppMicBusy(bool busy) async {
    try {
      await _channel.invokeMethod('setAppMicBusy', {'busy': busy});
    } catch (_) {}
  }

  Future<void> setWakeSensitivity(double value) async {
    try {
      await _channel.invokeMethod('setWakeSensitivity', {'value': value});
    } catch (_) {}
  }

  Future<void> setBubbleEnabled(bool enabled) async {
    try {
      await _channel.invokeMethod('setBubbleEnabled', {'enabled': enabled});
    } catch (_) {}
  }

  Future<void> setSleepDotEnabled(bool enabled) async {
    try {
      await _channel.invokeMethod('setSleepDotEnabled', {'enabled': enabled});
    } catch (_) {}
  }

  Future<void> testWakeWord() async {
    try {
      await _channel.invokeMethod('testWakeWord');
    } catch (_) {}
  }

  Future<void> setWakePersona({required String persona, required String lang}) async {
    try {
      await _channel.invokeMethod('setWakePersona', {'persona': persona, 'lang': lang});
    } catch (_) {}
  }

  Future<void> setPersonaTtsPrefs({
    required String personaName,
    required String userTitle,
    required double pitch,
    required double rate,
    required String lang,
  }) async {
    try {
      await _channel.invokeMethod('setPersonaTtsPrefs', {
        'persona_name': personaName,
        'user_title': userTitle,
        'pitch': pitch,
        'rate': rate,
        'lang': lang,
      });
    } catch (_) {}
  }

  Future<bool> scheduleAlarm({
    required int id,
    required int atMs,
    required String title,
    String kind = 'Alarm',
  }) async {
    try {
      return (await _channel.invokeMethod('scheduleAlarm', {
            'id': id,
            'atMs': atMs,
            'title': title,
            'kind': kind,
          })) ==
          true;
    } catch (_) {
      return false;
    }
  }

  Future<void> cancelAlarm(int id) async {
    try {
      await _channel.invokeMethod('cancelAlarm', {'id': id});
    } catch (_) {}
  }

  Future<void> dismissAllAlarms() async => _invokeVoid('dismissAllAlarms');

  Future<Map<String, dynamic>> callContact(String name) async {
    try {
      final res = await _channel.invokeMethod('callContact', {'name': name});
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<bool> callNumber(String number) async {
    try {
      return (await _channel.invokeMethod('callNumber', {'number': number})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<List<Map<String, dynamic>>> getCallLogs({int limit = 40, String filter = 'all'}) async {
    try {
      final res = await _channel.invokeMethod('getCallLogs', {'limit': limit, 'filter': filter});
      return (res as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {
      return [];
    }
  }

  Future<List<Map<String, dynamic>>> listInstalledApps() async {
    try {
      final res = await _channel.invokeMethod('listInstalledApps');
      return (res as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {
      return [];
    }
  }

  Future<Map<String, dynamic>> launchApp({String? name, String? packageName}) async {
    try {
      final res = await _channel.invokeMethod('launchApp', {'name': name, 'packageName': packageName});
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<List<Map<String, dynamic>>> listCalendarEvents(int startMs, int endMs) async {
    try {
      final res = await _channel.invokeMethod('listCalendarEvents', {'startMs': startMs, 'endMs': endMs});
      return (res as List).map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {
      return [];
    }
  }

  Future<Map<String, dynamic>> addCalendarEvent({
    required String title,
    required int startMs,
    required int endMs,
    String description = '',
    int reminderMin = 15,
  }) async {
    try {
      final res = await _channel.invokeMethod('addCalendarEvent', {
        'title': title,
        'startMs': startMs,
        'endMs': endMs,
        'description': description,
        'reminderMin': reminderMin,
      });
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<bool> deleteCalendarEvent(int eventId) async {
    try {
      return (await _channel.invokeMethod('deleteCalendarEvent', {'eventId': eventId})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> toggleFlashlight({bool? on}) async {
    try {
      return (await _channel.invokeMethod('toggleFlashlight', {'on': on})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> setVolume(String action) async {
    try {
      return (await _channel.invokeMethod('setVolume', {'action': action})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> setRingerMode(String mode) async {
    try {
      return (await _channel.invokeMethod('setRingerMode', {'mode': mode})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> mediaControl(String action) async {
    try {
      return (await _channel.invokeMethod('mediaControl', {'action': action})) == true;
    } catch (_) {
      return false;
    }
  }

  /// True when the phone is on the lock screen (used by Locked-Screen Safety).
  /// Fails SAFE: if the check errors, the phone is treated as locked.
  Future<bool> isDeviceLocked() async {
    try {
      return (await _channel.invokeMethod('isDeviceLocked')) != false;
    } catch (_) {
      return true;
    }
  }

  Future<Map<String, dynamic>> getDeviceStatus() async {
    try {
      final res = await _channel.invokeMethod('getDeviceStatus');
      return Map<String, dynamic>.from(res as Map);
    } catch (_) {
      return {};
    }
  }

  Future<bool> openSystemToggle(String target) async {
    try {
      return (await _channel.invokeMethod('openSystemToggle', {'target': target})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> openWhatsApp(String contact, String message) async {
    try {
      return (await _channel.invokeMethod('openWhatsApp', {'contact': contact, 'message': message})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> openSms(String contact, String message) async {
    try {
      return (await _channel.invokeMethod('openSms', {'contact': contact, 'message': message})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<bool> openUrl(String url) async {
    try {
      return (await _channel.invokeMethod('openUrl', {'url': url})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<Map<String, dynamic>> startRecording() async {
    try {
      final res = await _channel.invokeMethod('startRecording');
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<Map<String, dynamic>> stopRecording() async {
    try {
      final res = await _channel.invokeMethod('stopRecording');
      return Map<String, dynamic>.from(res as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<bool> deleteLastRecording() async {
    try {
      return (await _channel.invokeMethod('deleteLastRecording')) == true;
    } catch (_) {
      return false;
    }
  }

  Future<void> configureBriefing({
    required bool briefing,
    required bool alerts,
    double? lat,
    double? lon,
    String? label,
  }) async {
    try {
      await _channel.invokeMethod('configureBriefing', {
        'briefing': briefing,
        'alerts': alerts,
        'lat': lat,
        'lon': lon,
        'label': label,
      });
    } catch (_) {}
  }

  Future<String> previewBriefing() async {
    try {
      return (await _channel.invokeMethod('previewBriefing'))?.toString() ?? 'Unable to build briefing.';
    } catch (e) {
      return 'Could not build briefing: $e';
    }
  }

  /* ---------------- Gmail ---------------- */

  Future<Map<String, dynamic>> gmailStatus() async => _invokeJsonMap('gmailStatus');

  Future<void> gmailSaveConfig({String? clientId, String? clientSecret, String? vip, int? interval}) async {
    try {
      await _channel.invokeMethod('gmailSaveConfig', {
        'clientId': clientId,
        'clientSecret': clientSecret,
        'vip': vip,
        'interval': interval,
      });
    } catch (_) {}
  }

  Future<Map<String, dynamic>> gmailSignIn(String clientId, String clientSecret) async =>
      _invokeJsonMap('gmailSignIn', {'clientId': clientId, 'clientSecret': clientSecret});

  Future<void> gmailSignOut() async => _invokeVoid('gmailSignOut');

  Future<bool> gmailSetWatching(bool watching) async {
    try {
      return (await _channel.invokeMethod('gmailSetWatching', {'watching': watching})) == true;
    } catch (_) {
      return false;
    }
  }

  Future<Map<String, dynamic>> gmailPoll({bool notify = false}) async =>
      _invokeJsonMap('gmailPoll', {'notify': notify});

  Future<List<Map<String, dynamic>>> gmailGetAlerts() async {
    try {
      final raw = await _channel.invokeMethod('gmailGetAlerts');
      final list = jsonDecode(raw.toString()) as List;
      return list.map((e) => Map<String, dynamic>.from(e as Map)).toList();
    } catch (_) {
      return [];
    }
  }

  Future<Map<String, dynamic>> gmailRead(String id) async => _invokeJsonMap('gmailRead', {'id': id});

  Future<Map<String, dynamic>> gmailSendNew({
    required String to,
    required String subject,
    required String body,
    required bool confirmed,
  }) async =>
      _invokeJsonMap('gmailSendNew', {'to': to, 'subject': subject, 'body': body, 'confirmed': confirmed});

  Future<Map<String, dynamic>> gmailSendReply({
    required String alertId,
    required String body,
    required bool confirmed,
  }) async =>
      _invokeJsonMap('gmailSendReply', {'alertId': alertId, 'body': body, 'confirmed': confirmed});

  Future<Map<String, dynamic>> _invokeJsonMap(String method, [Map<String, dynamic>? args]) async {
    try {
      final raw = await _channel.invokeMethod(method, args);
      return Map<String, dynamic>.from(jsonDecode(raw.toString()) as Map);
    } catch (e) {
      return {'ok': false, 'error': e.toString()};
    }
  }

  Future<void> _invokeVoid(String method) async {
    try {
      await _channel.invokeMethod(method);
    } catch (_) {}
  }
}
