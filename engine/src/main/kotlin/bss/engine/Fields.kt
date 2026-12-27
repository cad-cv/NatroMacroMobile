// Settings of one gathering field: Natro's defaults (resources/fields.txt), overridden by the user's own.
package bss.engine

import bss.ahk.NatroVars

class Field(val name: String, private val length: Int, private val width: Int, private val values: Map<String, String>) {
    val file = name.replace(" ", "").lowercase()
    val pattern get() = values.getValue("pattern")
    val minutes get() = values.getValue("gathertime").toDouble()
    val percent get() = values.getValue("percent").toInt()
    /** One of Natro's defaults by its own name, such as "gathertime". */
    fun default(key: String) = values.getValue(key)
    val walkBack get() = values["convert"] != "Reset"
    private val camera get() = values.getValue("camera")
    private val turns get() = values.getValue("turns").toInt()
    private val spot get() = values.getValue("sprinkler")

    /** AHK for turning the camera after the sprinkler, and back before walking home. */
    val turn get() = if (camera == "None") "" else "Send \"{\" Rot$camera \" $turns}\""
    val turnBack get() = if (camera == "None") "" else "Send \"{\" Rot${if (camera == "Left") "Right" else "Left"} \" $turns}\""

    /** nm_setSprinkler for the Supreme and Basic sprinklers: walk to the chosen spot, then press 1. */
    fun sprinkler(moveSpeed: Double): String {
        val factor = Math.round(18 / moveSpeed * 100) / 100.0
        val scale = values.getValue("distance").toDouble() / 10 * factor
        fun walk(key: String, ms: Double) = "Send \"{\" $key \" down}\"\nSleep ${Math.round(ms)}\nSend \"{\" $key \" up}\"\n"
        return buildString {
            if ("Upper" in spot) append(walk("FwdKey", length * scale)) else if ("Lower" in spot) append(walk("BackKey", length * scale))
            if ("Left" in spot) append(walk("LeftKey", width * scale)) else if ("Right" in spot) append(walk("RightKey", width * scale))
            append("Sleep 500\nSend \"{\" SC_1 \"}\"\nSleep 300")
        }
    }

    fun patternVars(facingCorner: Boolean = corner()) = NatroVars.pattern(NatroVars.size(values.getValue("size")), values.getValue("width").toInt(),
        facingCorner, values["invertFB"] == "1", values["invertLR"] == "1")

    /** Natro line 16613: these three fields have a solid corner that the pattern can lean on. */
    private fun corner() = turns == 1 && camera == "Left" && when (name.lowercase()) {
        "pine tree", "spider" -> spot == "Upper" || spot == "Upper Left"
        "pineapple" -> spot == "Upper Left"
        else -> false
    }

    /** [own] returns the user's value for one of Natro's names, or null to keep the default. */
    fun with(own: (String) -> String?) = Field(name, length, width, values.mapValues { (k, v) -> own(k) ?: v })

    companion object {
        val all: Map<String, Field> = Field::class.java.getResourceAsStream("/fields.txt")!!.reader().readLines()
            .filterNot { it.startsWith("#") }.map { it.split("|") }
            .associate { p -> p[0] to Field(p[0], p[1].toInt(), p[2].toInt(), p.drop(3).associate { it.substringBefore("=") to it.substringAfter("=") }) }

        fun named(name: String) = all.entries.firstOrNull { it.key.replace(" ", "").equals(name.replace(" ", ""), true) }?.value
            ?: error("unknown field '$name'; fields: ${all.keys.joinToString()}")
    }
}
