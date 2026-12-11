import 'dart:convert';
import 'package:path/path.dart' as p;
import 'package:shared_preferences/shared_preferences.dart';
import 'package:sqflite/sqflite.dart';
import '../models/alarm_item.dart';
import '../models/app_settings.dart';
import '../models/chat_message.dart';
import '../models/list_item.dart';
import '../models/note_item.dart';

/// 100% local private storage (SQLite + SharedPreferences) with JSON Export/Import Backup.
class DatabaseService {
  static const _dbName = 'rust_ai_assistant.db';
  static const _settingsKey = 'rust_app_settings_v4';

  Database? _db;

  Future<Database> get database async {
    if (_db != null) return _db!;
    final dbDir = await getDatabasesPath();
    final path = p.join(dbDir, _dbName);
    _db = await openDatabase(
      path,
      version: 1,
      onCreate: (db, version) async {
        await db.execute('''
          CREATE TABLE alarms (
            id INTEGER PRIMARY KEY,
            title TEXT NOT NULL,
            kind TEXT NOT NULL,
            trigger_at_ms INTEGER NOT NULL,
            active INTEGER NOT NULL DEFAULT 1
          )
        ''');
        await db.execute('''
          CREATE TABLE chat_messages (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            role TEXT NOT NULL,
            text TEXT NOT NULL,
            persona_name TEXT NOT NULL,
            timestamp_ms INTEGER NOT NULL
          )
        ''');
        await db.execute('''
          CREATE TABLE notes (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            body TEXT NOT NULL,
            updated_ms INTEGER NOT NULL
          )
        ''');
        await db.execute('''
          CREATE TABLE list_entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            list_type TEXT NOT NULL,
            text TEXT NOT NULL,
            done INTEGER NOT NULL DEFAULT 0,
            created_ms INTEGER NOT NULL
          )
        ''');
        await db.execute('''
          CREATE TABLE memories (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            fact TEXT NOT NULL,
            created_ms INTEGER NOT NULL
          )
        ''');
      },
    );
    return _db!;
  }

  /* ---------------- Settings ---------------- */

  Future<AppSettings> loadSettings() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_settingsKey);
    if (raw == null || raw.isEmpty) return const AppSettings();
    try {
      return AppSettings.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } catch (_) {
      return const AppSettings();
    }
  }

  Future<void> saveSettings(AppSettings settings) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_settingsKey, jsonEncode(settings.toJson()));
  }

  /* ---------------- Alarms ---------------- */

  Future<List<AlarmItem>> getActiveAlarms() async {
    final db = await database;
    final now = DateTime.now().millisecondsSinceEpoch;
    final rows = await db.query(
      'alarms',
      where: 'active = 1 AND trigger_at_ms > ?',
      whereArgs: [now],
      orderBy: 'trigger_at_ms ASC',
    );
    return rows.map(AlarmItem.fromMap).toList();
  }

  Future<void> upsertAlarm(AlarmItem item) async {
    final db = await database;
    await db.insert('alarms', item.toMap(), conflictAlgorithm: ConflictAlgorithm.replace);
  }

  Future<void> deleteAlarm(int id) async {
    final db = await database;
    await db.delete('alarms', where: 'id = ?', whereArgs: [id]);
  }

  /* ---------------- Chat History ---------------- */

  Future<List<ChatMessage>> getChatMessages({int limit = 80}) async {
    final db = await database;
    final rows = await db.query('chat_messages', orderBy: 'timestamp_ms DESC', limit: limit);
    return rows.reversed.map(ChatMessage.fromMap).toList();
  }

  Future<void> insertChatMessage(ChatMessage msg) async {
    final db = await database;
    await db.insert('chat_messages', msg.toMap());
  }

  Future<void> clearChatHistory() async {
    final db = await database;
    await db.delete('chat_messages');
  }

  /* ---------------- Notes ---------------- */

  Future<List<NoteItem>> getNotes() async {
    final db = await database;
    final rows = await db.query('notes', orderBy: 'updated_ms DESC');
    return rows.map(NoteItem.fromMap).toList();
  }

  Future<int> saveNote(NoteItem note) async {
    final db = await database;
    if (note.id != null) {
      await db.update('notes', note.toMap(), where: 'id = ?', whereArgs: [note.id]);
      return note.id!;
    }
    return db.insert('notes', note.toMap());
  }

  Future<void> deleteNote(int id) async {
    final db = await database;
    await db.delete('notes', where: 'id = ?', whereArgs: [id]);
  }

  /* ---------------- Shopping & To-Do Lists ---------------- */

  Future<List<ListEntry>> getListEntries({String? listType}) async {
    final db = await database;
    final rows = listType != null
        ? await db.query('list_entries', where: 'list_type = ?', whereArgs: [listType], orderBy: 'done ASC, created_ms DESC')
        : await db.query('list_entries', orderBy: 'done ASC, created_ms DESC');
    return rows.map(ListEntry.fromMap).toList();
  }

  Future<int> addListEntry(String listType, String text) async {
    final db = await database;
    return db.insert('list_entries', {
      'list_type': listType,
      'text': text.trim(),
      'done': 0,
      'created_ms': DateTime.now().millisecondsSinceEpoch,
    });
  }

  Future<void> toggleListEntry(int id, bool done) async {
    final db = await database;
    await db.update('list_entries', {'done': done ? 1 : 0}, where: 'id = ?', whereArgs: [id]);
  }

  Future<void> deleteListEntry(int id) async {
    final db = await database;
    await db.delete('list_entries', where: 'id = ?', whereArgs: [id]);
  }

  Future<void> clearList(String listType) async {
    final db = await database;
    await db.delete('list_entries', where: 'list_type = ?', whereArgs: [listType]);
  }

  /* ---------------- Local Memory ---------------- */

  Future<List<String>> getMemories() async {
    final db = await database;
    final rows = await db.query('memories', orderBy: 'created_ms DESC', limit: 50);
    return rows.map((r) => r['fact'].toString()).toList();
  }

  Future<List<Map<String, dynamic>>> getMemoryRows() async {
    final db = await database;
    return db.query('memories', orderBy: 'created_ms DESC', limit: 50);
  }

  Future<void> addMemory(String fact) async {
    final db = await database;
    await db.insert('memories', {
      'fact': fact.trim(),
      'created_ms': DateTime.now().millisecondsSinceEpoch,
    });
  }

  Future<void> deleteMemory(int id) async {
    final db = await database;
    await db.delete('memories', where: 'id = ?', whereArgs: [id]);
  }

  /* ---------------- Full JSON Export / Import Backup ---------------- */

  Future<String> exportBackupJson() async {
    final db = await database;
    final settings = await loadSettings();
    final payload = {
      'app': 'Rust – Ai Assistant',
      'version': 4,
      'exportedAt': DateTime.now().toIso8601String(),
      'settings': settings.toJson(),
      'alarms': await db.query('alarms'),
      'notes': await db.query('notes'),
      'list_entries': await db.query('list_entries'),
      'memories': await db.query('memories'),
      'chat_messages': await db.query('chat_messages', orderBy: 'timestamp_ms DESC', limit: 200),
    };
    return const JsonEncoder.withIndent('  ').convert(payload);
  }

  Future<AppSettings> importBackupJson(String rawJson) async {
    final data = jsonDecode(rawJson) as Map<String, dynamic>;
    final db = await database;

    AppSettings restoredSettings = await loadSettings();
    if (data['settings'] is Map<String, dynamic>) {
      restoredSettings = AppSettings.fromJson(data['settings'] as Map<String, dynamic>);
      await saveSettings(restoredSettings);
    }

    await db.transaction((txn) async {
      for (final table in ['alarms', 'notes', 'list_entries', 'memories', 'chat_messages']) {
        if (data[table] is List) {
          await txn.delete(table);
          for (final row in (data[table] as List)) {
            if (row is Map) {
              await txn.insert(table, Map<String, dynamic>.from(row), conflictAlgorithm: ConflictAlgorithm.replace);
            }
          }
        }
      }
    });
    return restoredSettings;
  }
}
