package com.rust.assistant

/** Splits a spoken sentence into simple steps ("open youtube and search lofi" -> "search lofi on youtube"). */
object CommandPlanner {
    private val I = setOf(RegexOption.IGNORE_CASE)
    private const val APPS = "(youtube|you tube|spotify)"
    private const val VERBS = "(?:search|play|chalao|chala|lagao|dhundo|sunao|dikhao)"
    private const val TAIL = "(?:\\s+(?:karo|kar do|kardo|do))?"
    private const val STARTERS =
        "(?:please\\s+)?(?:open|launch|start|call|dial|phone|ring|search|play|find|watch|google|send|text|message|whatsapp|set|remind|turn|switch|add|take|check|show|tell|what|what's|whats|delete|remove|mute|unmute|volume|increase|decrease|raise|lower|flashlight|torch|go to|record|read|navigate|convert|flip a|roll a|remember|close|sleep|stop)\\b"
    private val noSplit = Regex(
        "^(?:please\\s+)?(?:remind me|take a note|note that|remember|send|text|message|whatsapp|email|mail)\\b|^(?:please\\s+)?add\\b.*\\blist\\b", I)
    private val conn = Regex("(?:,\\s*)?\\b(and then|and|then|aur phir|phir|aur|after that)\\b\\s+", I)
    private val starters = Regex("^$STARTERS", I)

    private fun app(s: String) = s.lowercase().replace(" ", "")

    fun canon(input: String): String {
        val t = input.trim().replace(Regex("\\s+"), " ")
        Regex("^(?:please\\s+)?(?:open|launch|start)\\s+$APPS(?:\\s+app)?\\s*,?\\s*(?:and|aur|then)?\\s*(.+?)\\s+$VERBS$TAIL$", I).find(t)?.let {
            val what = it.groupValues[2]
            if (!Regex("^(?:search|play|find|watch|chalao|chala|for)\\b", I).containsMatchIn(what))
                return "search ${what.trim()} on ${app(it.groupValues[1])}"
        }
        Regex("^(?:please\\s+)?(?:open|launch|start)\\s+$APPS(?:\\s+app)?\\s*,?\\s*(?:and\\s+|then\\s+|aur\\s+)?(search|play|find|watch|chalao|chala)(?:\\s+for)?\\s+(.+)$", I).find(t)?.let {
            val a = app(it.groupValues[1])
            val verb = if (a == "spotify" || it.groupValues[2].lowercase() == "play") "play" else "search"
            return "$verb ${it.groupValues[3].trim()} on $a"
        }
        Regex("^(?:please\\s+)?(search|find|play|watch)(?:\\s+for)?\\s+(.+?)\\s+(?:in|on|at|inside)\\s+(?:the\\s+)?$APPS(?:\\s+app)?$", I).find(t)?.let {
            val a = app(it.groupValues[3])
            val verb = if (a == "spotify" || it.groupValues[1].lowercase() == "play") "play" else "search"
            return "$verb ${it.groupValues[2].trim()} on $a"
        }
        Regex("^$APPS\\s+(?:pe|par|mein|me)\\s+(.+?)\\s+$VERBS$TAIL$", I).find(t)?.let {
            return "search ${it.groupValues[2].trim()} on ${app(it.groupValues[1])}"
        }
        Regex("^(.+?)\\s+$APPS\\s+(?:pe|par|mein|me)\\s+$VERBS$TAIL$", I).find(t)?.let {
            return "search ${it.groupValues[1].trim()} on ${app(it.groupValues[2])}"
        }
        return t
    }

    fun split(t: String): List<String> {
        if (noSplit.containsMatchIn(t)) return listOf(t)
        val cuts = ArrayList<IntArray>()
        for (m in conn.findAll(t)) {
            val rest = t.substring(m.range.last + 1)
            if (m.range.first > 0 && starters.containsMatchIn(rest)) cuts.add(intArrayOf(m.range.first, m.range.last + 1))
        }
        if (cuts.isEmpty()) return listOf(t)
        val parts = ArrayList<String>()
        var pos = 0
        for (c in cuts) { parts.add(t.substring(pos, c[0]).trim(' ', ',')); pos = c[1] }
        parts.add(t.substring(pos).trim(' ', ','))
        val clean = parts.filter { it.isNotEmpty() }
        if (clean.isEmpty() || !starters.containsMatchIn(clean[0])) return listOf(t)
        return clean
    }

    fun plan(text: String): List<String> {
        val parts = split(text.trim()).map { canon(it.replace(Regex("^please\\s+", I), "")) }
        val out = ArrayList<String>()
        var lastApp: String? = null
        val openRe = Regex("^(?:please\\s+)?(?:open|launch|start)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$", I)
        val verbRe = Regex("^(search|find|play|watch)(?:\\s+for)?\\s+(.+)$", I)
        val onRe = Regex("^(?:search|play) .+ on (youtube|spotify)$", I)
        for (p0 in parts) {
            var p = p0
            val m = openRe.find(p)
            if (m != null) {
                lastApp = m.groupValues[1].lowercase().replace("you tube", "youtube")
            } else {
                val m2 = verbRe.find(p)
                if (m2 != null && lastApp != null && !(" " + m2.groupValues[2].lowercase() + " ").contains(" on ")) {
                    val w = m2.groupValues[2]
                    p = when (lastApp) {
                        "youtube" -> "${if (m2.groupValues[1].lowercase() == "play") "play" else "search"} $w on youtube"
                        "spotify" -> "play $w on spotify"
                        "chrome", "google", "browser" -> "search for $w"
                        else -> p
                    }
                }
            }
            val mm = onRe.find(p)
            val prev = out.lastOrNull()?.lowercase()
            if (mm != null && prev != null) {
                val a = mm.groupValues[1].lowercase()
                if (prev == "open $a" || prev == "launch $a" || prev == "start $a") { out[out.size - 1] = p; continue }
            }
            out.add(p)
        }
        return out
    }
}
