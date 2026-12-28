// Tad sync: the account that leads uses a field booster and farms the boosted field; the accounts that follow go there too.
// The daemon carries the news (Sync.kt). Settings: TadSync, SyncPattern<Field>. Entry points: Boost, TadSync.
package bss.engine

/** [until] is Unix time in seconds. */
class Boost(val field: String, val until: Long)

object TadSync {
    const val SECONDS = 900L // a field booster's boost
    const val WORTH = 60L // with less time left nobody sets out any more
    const val OWN = "Field settings"
    val ROLES = listOf("Off", "Lead", "Follow")

    fun role(setting: (String) -> String?) = setting("TadSync") ?: "Off"
    fun key(field: String) = "SyncPattern" + field.replace(" ", "")

    /** The settings for a boosted field: those of the account's own slot with that field if there is one, else Natro's; then the chosen pattern, with its setup if it has one. */
    fun field(name: String, setting: (String) -> String?): Field {
        val slot = (1..Options.SLOTS).firstOrNull { (setting("FieldName$it") ?: if (it == 1) "Sunflower" else "None") == name }
        val pattern = setting(key(name))?.takeIf { it != OWN }
        val setup = pattern?.let { Field.Setup.of(it, name) }
        return Field.named(name).with { key -> setup?.values?.get(key) ?: if (key == "pattern" && pattern != null) pattern else slot?.let { n -> Options.FIELD[key]?.let { setting(it + n) } } }
    }
}
