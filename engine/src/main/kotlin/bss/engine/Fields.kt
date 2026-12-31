// Settings of one gathering field: Natro's defaults (resources/fields.txt), overridden by the user's own.
package bss.engine

import bss.ahk.NatroVars

class Field(val name: String, private val length: Int, private val width: Int, private val values: Map<String, String>) {
    val file = name.replace(" ", "").lowercase()
    /** The script that goes there. A pattern with a way of its own starts where that ends, so another sprinkler spot takes Natro's way. */
    val path get() = Setup.of(pattern, name)?.takeIf { spot == "Center" }?.path
        ?: if (name == "Pine Tree" && spot == "Center" && values["distance"] == "1") "gtf-pinetree-dully" else "gtf-$file"
    /** The script that walks home. */
    val home get() = if (name == "Pine Tree") "wf-pinetree-glide" else "wf-$file"
    val pattern get() = values.getValue("pattern")
    val minutes get() = values.getValue("gathertime").toDouble()
    val percent get() = values.getValue("percent").toInt()
    /** One of Natro's defaults by its own name, such as "gathertime". */
    fun default(key: String) = values.getValue(key)
    val shiftLock get() = values["shiftlock"] == "1"
    val walkBack get() = values["convert"] != "Reset"
    private val camera get() = values.getValue("camera")
    private val turns get() = values.getValue("turns").toInt()
    private val spot get() = values.getValue("sprinkler")

    /** AHK for turning the camera after the sprinkler, and back before walking home. */
    val turn get() = if (camera == "None") "" else "Send \"{\" Rot$camera \" $turns}\""
    val turnBack get() = if (camera == "None") "" else "Send \"{\" Rot${if (camera == "Left") "Right" else "Left"} \" $turns}\""

    /** The first part of nm_setSprinkler: AHK that walks to the chosen spot. By distance, not by time as in Natro: haste made it too far. */
    fun toSprinkler(): String {
        val scale = values.getValue("distance").toDouble() / 10 * TILES
        fun walk(key: String, tiles: Double) = "nm_Walk(${"%.2f".format(java.util.Locale.ROOT, tiles)}, $key)\n"
        return buildString {
            if ("Upper" in spot) append(walk("FwdKey", length * scale)) else if ("Lower" in spot) append(walk("BackKey", length * scale))
            if ("Left" in spot) append(walk("LeftKey", width * scale)) else if ("Right" in spot) append(walk("RightKey", width * scale))
            append("Sleep 500")
        }
    }

    /** The rest of it for sprinklers that come in twos, threes or fours: the walk before each one after the first, then the walk back to
        the spot. Natro walks 1000 ms at speed 18, which is 4.5 tiles. */
    fun sprinklerSteps(type: String): List<String> {
        val place = ENDS[path] ?: spot
        val (inward, outward) = if ("Upper" in place) "BackKey" to "FwdKey" else "FwdKey" to "BackKey"
        val (side, back) = if ("Left" in place) "RightKey" to "LeftKey" else "LeftKey" to "RightKey"
        fun walk(keys: String, tiles: Double = 4.5) = "nm_Walk($tiles, $keys)\nSleep 500"
        return when (type) {
            "Silver" -> listOf(walk(inward), walk(outward))
            "Golden" -> listOf(walk(inward), walk(side), walk("$outward, $back", 6.3))
            "Diamond" -> listOf(walk(inward), walk(side), walk(outward), walk(back))
            else -> emptyList()
        }
    }

    /**
     * AHK that undoes drift: walk into the field's solid corner, then back to the sprinkler spot by a fixed distance. Natro steers by the
     * Supreme sprinkler's blue instead; other sprinklers are too often hidden for that. Null where it is off, impossible or needless.
     */
    fun recenter(): String? {
        if (values["drift"] != "1" || name !in CORNERS || corner()) return null
        val far = values.getValue("distance").toDouble() / 10
        fun walk(tiles: Double, key: String) = "nm_Walk(${"%.2f".format(java.util.Locale.ROOT, tiles)}, $key)\n"
        val down = length * TILES * (1 - if ("Upper" in spot) far else if ("Lower" in spot) -far else 0.0)
        val right = width * TILES * (1 - if ("Left" in spot) far else if ("Right" in spot) -far else 0.0)
        return "$turnBack\n" + walk(down + SLACK, "FwdKey") + walk(right + SLACK, "LeftKey") + walk(down, "BackKey") + walk(right, "RightKey") + turn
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

    /** A pattern that comes with a way to its field and with settings (resources/setups.txt). */
    class Setup(val path: String, val values: Map<String, String>) {
        companion object {
            private val all = Field::class.java.getResourceAsStream("/setups.txt")!!.reader().readLines().filterNot { it.startsWith("#") }.map { it.split("|") }
                .associate { p -> (p[0] to p[1]) to Setup(p[2], mapOf("pattern" to p[0]) + p.drop(3).associate { it.substringBefore("=") to it.substringAfter("=") }) }
            val patterns = all.keys.map { it.first }
            fun of(pattern: String, field: String) = all[pattern to field]
        }
    }

    companion object {
        /** Fields with a solid upper left corner (Natro line 16613). */
        val CORNERS = setOf("Pine Tree", "Spider", "Pineapple")
        /** Ways that end close to a corner of the field, and where that is in front of the camera: the other sprinklers must go away from it. */
        private val ENDS = mapOf("gtf-pinetree-dullymain" to "Upper Left", "gtf-pinetree-dully" to "Upper Left", "gtf-bamboo-dullymain" to "Upper Left",
            "gtf-blueflower-dullymain" to "Lower Left", "gtf-pinetree-dullyalt" to "Upper Right")
        private const val TILES = 0.0045 // per millisecond at speed 18
        private const val SLACK = 8.0 // the most drift it can undo, in tiles
        val all: Map<String, Field> = Field::class.java.getResourceAsStream("/fields.txt")!!.reader().readLines()
            .filterNot { it.startsWith("#") }.map { it.split("|") }
            .associate { p -> p[0] to Field(p[0], p[1].toInt(), p[2].toInt(), p.drop(3).associate { it.substringBefore("=") to it.substringAfter("=") }) }

        fun named(name: String) = all.entries.firstOrNull { it.key.replace(" ", "").equals(name.replace(" ", ""), true) }?.value
            ?: error("unknown field '$name'; fields: ${all.keys.joinToString()}")
    }
}
