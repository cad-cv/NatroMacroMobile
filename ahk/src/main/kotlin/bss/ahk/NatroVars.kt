// The variables Natro defines for its patterns and paths (natro_macro.ahk lines 151, 16847 and 20354).
package bss.ahk

object NatroVars {
    val KEYS: Map<String, Any> = mapOf(
        "FwdKey" to "sc011", "LeftKey" to "sc01e", "BackKey" to "sc01f", "RightKey" to "sc020", "RotLeft" to "sc033", "RotRight" to "sc034",
        "RotUp" to "sc149", "RotDown" to "sc151", "ZoomIn" to "sc017", "ZoomOut" to "sc018", "SC_E" to "sc012", "SC_R" to "sc013",
        "SC_L" to "sc026", "SC_Esc" to "sc001", "SC_Enter" to "sc01c", "SC_LShift" to "sc02a", "SC_Space" to "sc039", "SC_1" to "sc002",
    )

    fun size(name: String): Double = when (name.uppercase()) { "XS" -> 0.25; "S" -> 0.5; "L" -> 1.5; "XL" -> 2.0; else -> 1.0 }

    fun pattern(size: Double, reps: Int, facingCorner: Boolean = false, invertFB: Boolean = false, invertLR: Boolean = false,
                field: Map<String, Any> = emptyMap()): Map<String, Any> {
        val f = KEYS.getValue("FwdKey"); val b = KEYS.getValue("BackKey"); val l = KEYS.getValue("LeftKey"); val r = KEYS.getValue("RightKey")
        return KEYS + field + mapOf(
            "TCFBKey" to if (invertFB) b else f, "AFCFBKey" to if (invertFB) f else b,
            "TCLRKey" to if (invertLR) r else l, "AFCLRKey" to if (invertLR) l else r,
            "size" to size, "reps" to reps.toLong(), "facingcorner" to if (facingCorner) 1L else 0L,
        )
    }

    fun path(hiveSlot: Int, hiveBees: Int, moveMethod: String, keyDelay: Int = 20): Map<String, Any> = pattern(1.0, 1) + mapOf(
        "HiveSlot" to hiveSlot.toLong(), "HiveBees" to hiveBees.toLong(), "MoveMethod" to moveMethod, "KeyDelay" to keyDelay.toLong())
}
