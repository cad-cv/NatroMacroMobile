// Natro's movement speed formula (lib/Walk.ahk and nm_createWalk, line 16941).
package bss.engine

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

data class Buffs(val haste: Int = 0, val coconutHaste: Boolean = false, val hastePlus: Boolean = false, val bear: Boolean = false,
                 val oil: Boolean = false, val smoothie: Boolean = false)

/** [moveSpeed] is the in-game speed without buffs; the bee bonuses hidden in it are worked out the way Natro does. */
class Speed(val moveSpeed: Double) {
    private val both = divides(moveSpeed * 1000, 1265.0) || divides(round((moveSpeed + 0.005) * 1000), 1265.0)
    val hastyGuard = both || divides(moveSpeed * 1000, 1100.0)
    val giftedHasty = both || divides(moveSpeed * 1000, 1150.0)
    val base = round(moveSpeed / (if (both) 1.265 else if (hastyGuard) 1.1 else if (giftedHasty) 1.15 else 1.0))

    /** Studs per second; a tile is 4 studs. */
    fun now(b: Buffs, hasteCap: Int = 0) = (base + (if (b.coconutHaste) 10 else 0) + (if (b.bear) 4 else 0)) *
        (if (hastyGuard) 1.1 else 1.0) * (if (giftedHasty) 1.15 else 1.0) * (1 + max(0, b.haste - hasteCap) * 0.1) *
        (if (b.hastePlus) 2.0 else 1.0) * (if (b.oil) 1.2 else 1.0) * (if (b.smoothie) 1.25 else 1.0)

    private fun divides(x: Double, y: Double) = (x / y).let { it - floor(it + 1e-7) < 1e-5 }
}
