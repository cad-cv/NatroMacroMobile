// Keyboards. UhidKeyboard = input A in PLAN.md (one virtual USB keyboard per display),
// InjectKeyboard = input B (KeyEvents aimed at a display id). Keys lists the usable key names.
package bss.daemon

import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.view.InputDevice
import android.view.KeyEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** name -> (HID usage, Android key code). Usages 0xE0..0xE7 are modifier bits. */
object Keys {
    private val map: Map<String, Pair<Int, Int>> = buildMap {
        for (c in 'A'..'Z') put("$c", (4 + (c - 'A')) to (29 + (c - 'A'))) // KEYCODE_A = 29
        for (n in 1..9) put("$n", (29 + n) to (7 + n)) // KEYCODE_1 = 8
        put("0", 39 to 7)
        put("ENTER", 40 to 66); put("ESC", 41 to 111); put("TAB", 43 to 61); put("SPACE", 44 to 62)
        put("COMMA", 54 to 55); put("PERIOD", 55 to 56); put("SLASH", 56 to 76)
        put("PGUP", 75 to 92); put("PGDN", 78 to 93)
        put("RIGHT", 79 to 22); put("LEFT", 80 to 21); put("DOWN", 81 to 20); put("UP", 82 to 19)
        put("CTRL", 0xE0 to 113); put("SHIFT", 0xE1 to 59)
    }

    fun canonical(name: String): String = when (name) {
        "," -> "COMMA"
        "." -> "PERIOD"
        else -> name.uppercase()
    }.also { require(it in map) { "unknown key '$name'; use ${map.keys.joinToString(" ")}" } }

    fun hid(key: String) = map.getValue(key).first
    fun android(key: String) = map.getValue(key).second
}

/** Standard 8-byte boot keyboard: modifier bits, a reserved byte, up to 6 pressed keys. */
object HidReport {
    val DESCRIPTOR = intArrayOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, // generic desktop, keyboard, application collection
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02, // modifiers
        0x75, 0x08, 0x95, 0x01, 0x81, 0x01, // reserved byte
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x15, 0x00, 0x25, 0x65, 0x75, 0x08, 0x95, 0x06, 0x81, 0x00, // 6 keys
        0xC0,
    ).map { it.toByte() }.toByteArray()

    fun of(usages: Collection<Int>): ByteArray {
        val report = ByteArray(8)
        val (mods, keys) = usages.partition { it >= 0xE0 }
        require(keys.size <= 6) { "a HID boot keyboard can hold at most 6 keys" }
        report[0] = mods.fold(0) { bits, m -> bits or (1 shl (m - 0xE0)) }.toByte()
        keys.forEachIndexed { i, k -> report[2 + i] = k.toByte() }
        return report
    }
}

/** Structs from linux/uhid.h (packed, native byte order). */
object Uhid {
    private fun event(size: Int, type: Int) = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()).putInt(type)

    fun create2(name: String, phys: String, descriptor: ByteArray): ByteArray {
        val b = event(280 + descriptor.size, 11)
        b.put(name.toByteArray().also { require(it.size < 128) })
        b.position(4 + 128)
        b.put(phys.toByteArray().also { require(it.size < 64) })
        b.position(4 + 256)
        b.putShort(descriptor.size.toShort()).putShort(0x06) // BUS_VIRTUAL
        b.putInt(0).putInt(0).putInt(0).putInt(0) // vendor, product, version, country
        return b.put(descriptor).array()
    }

    fun input2(data: ByteArray): ByteArray =
        event(6 + data.size, 12).putShort(data.size.toShort()).put(data).array()
}

/** Tracks held keys, so nothing is ever left pressed. Thread-safe. */
abstract class Keyboard(private val sent: SentLog, private val id: Int) : AutoCloseable {
    private val held = linkedSetOf<String>()
    private val downs = ArrayDeque<Long>()

    @Synchronized fun set(key: String, down: Boolean) {
        val changed = if (down) held.add(key) else held.remove(key)
        if (!changed) return
        if (down) { downs.addLast(System.nanoTime()); if (downs.size > 16) downs.removeFirst() }
        sent.log(id, "KEY $key ${if (down) "down" else "up"}")
        try {
            send(key, down, held)
        } catch (e: Exception) {
            if (down) held.remove(key)
            throw e
        }
    }

    @Synchronized fun releaseAll() = held.toList().forEach { set(it, false) }
    /** A key that arrives while Android sleeps is lost, and holding it on brings no new one. */
    @Synchronized fun pressAgain() = held.toList().let { keys -> releaseAll(); keys.forEach { set(it, true) } }
    /** Did a key go down between these two times (System.nanoTime)? Only the last ones are known. */
    @Synchronized fun pressedBetween(from: Long, to: Long) = downs.any { it in from..to }
    @Synchronized fun heldKeys() = held.toList()
    protected abstract fun send(key: String, down: Boolean, held: Set<String>)
}

class UhidKeyboard(sent: SentLog, id: Int, displayId: Int, displayUniqueId: String) : Keyboard(sent, id) {
    private val name = "bss-kbd-$id"
    private val port = "bss:${Os.getpid()}:$id" // unique, so each keyboard can be bound on its own
    private val fd = Os.open("/dev/uhid", OsConstants.O_RDWR or OsConstants.O_CLOEXEC, 0)

    init {
        try {
            // Bind before creating the device: an unbound keyboard would type into the phone's own screen.
            Hidden.associate(port, displayUniqueId)
            write(Uhid.create2(name, port, HidReport.DESCRIPTOR))
            val deadline = SystemClock.uptimeMillis() + 5000
            while (Hidden.boundDisplay(name) != displayId) {
                check(SystemClock.uptimeMillis() < deadline) {
                    "keyboard $name is bound to display ${Hidden.boundDisplay(name)}, expected $displayId"
                }
                Thread.sleep(20)
            }
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    override fun send(key: String, down: Boolean, held: Set<String>) = write(Uhid.input2(HidReport.of(held.map(Keys::hid))))

    private fun write(b: ByteArray) {
        val n = Os.write(fd, b, 0, b.size)
        check(n == b.size) { "short write to /dev/uhid: $n of ${b.size}" }
    }

    /** Closing the fd removes the device; the kernel then releases anything still pressed. */
    override fun close() {
        runCatching { Os.close(fd) }
        runCatching { Hidden.dissociate(port) }
    }
}

class InjectKeyboard(sent: SentLog, id: Int, private val displayId: Int) : Keyboard(sent, id) {
    private val downAt = HashMap<String, Long>()

    override fun send(key: String, down: Boolean, held: Set<String>) {
        val now = SystemClock.uptimeMillis()
        if (down) downAt[key] = now
        val meta = if ("SHIFT" in held) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val action = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        val e = KeyEvent(downAt[key] ?: now, now, action, Keys.android(key), 0, meta, -1, Keys.hid(key), 0,
            InputDevice.SOURCE_KEYBOARD)
        check(Hidden.inject(e, displayId)) { "key injection was refused" }
    }

    override fun close() = Unit
}
