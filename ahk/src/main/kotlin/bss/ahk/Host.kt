// What a script can do to the outside world. The engine implements this; tests use a recording fake.
package bss.ahk

interface Host {
    /** Script clock in nanoseconds, only ever used for differences. */
    fun nanos(): Long
    /** Presses or releases one key (daemon key names such as W, SPACE). */
    fun key(key: String, down: Boolean)
    /** Waits until the game has surely noticed the last press or release of [key]; a slow game reads the keys less often than a tap lasts. */
    fun settle(key: String) = Unit
    /** Waits until the script clock reaches [at]. Must throw InterruptedException when the macro is stopped. */
    fun sleepUntil(at: Long)
    /** Returns once the character has covered [tiles] tiles with the keys held now. */
    fun walk(tiles: Double, hasteCap: Int)
    /** Walks along the ramp until the red cannon prompt shows, as Natro's nm_gotoCannon. */
    fun gotoCannon()
    fun warn(message: String)
}
