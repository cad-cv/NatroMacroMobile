// Understands the text given to Send: "{sc011 down}{space 2}e". Entry point: parseSend().
package bss.ahk

/** One key action. [down] null = press and release. */
data class KeyAction(val key: String, val down: Boolean?)

object KeyNames {
    private val scan = HashMap<Int, String>().apply {
        "1234567890".forEachIndexed { i, c -> put(0x02 + i, "$c") }
        "QWERTYUIOP".forEachIndexed { i, c -> put(0x10 + i, "$c") }
        "ASDFGHJKL".forEachIndexed { i, c -> put(0x1E + i, "$c") }
        "ZXCVBNM".forEachIndexed { i, c -> put(0x2C + i, "$c") }
        putAll(mapOf(0x01 to "ESC", 0x0F to "TAB", 0x1C to "ENTER", 0x1D to "CTRL", 0x2A to "SHIFT", 0x33 to "COMMA", 0x34 to "PERIOD",
            0x35 to "SLASH", 0x39 to "SPACE", 0x149 to "PGUP", 0x151 to "PGDN", 0x148 to "UP", 0x150 to "DOWN", 0x14B to "LEFT", 0x14D to "RIGHT"))
    }
    private val named = mapOf("space" to "SPACE", "enter" to "ENTER", "return" to "ENTER", "esc" to "ESC", "escape" to "ESC", "tab" to "TAB",
        "shift" to "SHIFT", "lshift" to "SHIFT", "ctrl" to "CTRL", "control" to "CTRL", "lctrl" to "CTRL", "lcontrol" to "CTRL",
        "pgup" to "PGUP", "pgdn" to "PGDN", "up" to "UP", "down" to "DOWN", "left" to "LEFT", "right" to "RIGHT",
        "," to "COMMA", "." to "PERIOD", "/" to "SLASH")

    /** The daemon's name for an AHK key name such as `sc011`, `space` or `e`; null if there is no such key. */
    fun of(name: String): String? {
        val n = name.lowercase()
        if (n.length == 5 && n.startsWith("sc")) return n.drop(2).toIntOrNull(16)?.let(scan::get)
        if (n.length == 1 && (n[0] in 'a'..'z' || n[0] in '0'..'9')) return n.uppercase()
        return named[n]
    }
}

/** Unknown names are reported through [warn] and skipped, as AHK does; Natro's own files contain two such typos. */
fun parseSend(text: String, warn: (String) -> Unit): List<KeyAction> {
    val out = ArrayList<KeyAction>()
    var i = 0
    while (i < text.length) {
        if (text[i] != '{') {
            val key = KeyNames.of("${text[i]}")
            if (key == null) warn("cannot send '${text[i]}'") else out += KeyAction(key, null)
            i++
            continue
        }
        val end = text.indexOf('}', i + 2)
        if (end < 0) { warn("'{' without '}' in \"$text\""); break }
        val parts = text.substring(i + 1, end).trim().split(Regex("\\s+"))
        i = end + 1
        val key = KeyNames.of(parts[0])
        val what = parts.getOrNull(1)?.lowercase()
        val times = what?.toIntOrNull()
        when {
            key == null -> warn("'${parts[0]}' is not a key")
            parts.size > 2 -> warn("cannot understand {${parts.joinToString(" ")}}")
            what == null -> out += KeyAction(key, null)
            what == "down" || what == "up" -> out += KeyAction(key, what == "down")
            times != null && times in 0..100 -> repeat(times) { out += KeyAction(key, null) }
            else -> warn("cannot understand {${parts.joinToString(" ")}}")
        }
    }
    return out
}
