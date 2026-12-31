// Trips between fields: dispensers, the wealth clock and field boosters. Paths and waiting times are Natro's
// (nm_Collect, nm_Boost and nm_toAnyBooster in natro_macro.ahk).
package bss.engine

/** [done] is the setting with the time of the last visit. After a miss, the next try is [retry] seconds later. [key] is an item that
    opens the door at the end of the path; [enter] is the walk through it. */
class Job(val title: String, val path: String, val done: String, val seconds: Long, val retry: Long = seconds, val after: String = "Sleep 500",
          val key: String? = null, val enter: String = "")

object Jobs {
    /** The setting that switches it on, and the trip. */
    val COLLECT = listOf(
        "ClockCheck" to Job("Wealth Clock", "gtc-clock", "LastClock", 3600),
        "HoneyDisCheck" to Job("Honey Dispenser", "gtc-honeydis", "LastHoneyDis", 3600),
        "TreatDisCheck" to Job("Treat Dispenser", "gtc-treatdis", "LastTreatDis", 3600),
        "BlueberryDisCheck" to Job("Blueberry Dispenser", "gtc-blueberrydis", "LastBlueberryDis", 14_400),
        "StrawberryDisCheck" to Job("Strawberry Dispenser", "gtc-strawberrydis", "LastStrawberryDis", 14_400),
        "CoconutDisCheck" to Job("Coconut Dispenser", "gtc-coconutdis", "LastCoconutDis", 14_400),
        "RoyalJellyDisCheck" to Job("Royal Jelly Dispenser", "gtc-royaljellydis", "LastRoyalJellyDis", 79_200, after = "Sleep 10500"),
        "GlueDisCheck" to Job("Glue Dispenser", "gtc-gluedis", "LastGlueDis", 79_200, 7200, "Sleep 1000", "Gumdrops", "Sleep 500\nnm_Walk(6, FwdKey)\nSleep 500"))

    /** The walk off the booster is Natro's too; it moves out of the way of the leaderboards. */
    val BOOST = mapOf(
        "Red" to Job("Red Field Booster", "gtb-red", "LastRedBoost", 2700, 1200, "Sleep 1000\nnm_Walk(8, BackKey)"),
        "Blue" to Job("Blue Field Booster", "gtb-blue", "LastBlueBoost", 2700, 1200, "Sleep 1000\nnm_Walk(8, RightKey)"),
        "Mountain" to Job("Mountain Top Booster", "gtb-mountain", "LastMountainBoost", 2700, 1200, "Sleep 1000\nnm_Walk(8, LeftKey)"))

    private fun last(job: Job, setting: (String) -> String?) = setting(job.done)?.toLongOrNull() ?: 0
    private fun boosters(setting: (String) -> String?) = (1..3).map { setting("FieldBooster$it") ?: "None" }.takeWhile { it != "None" }.distinct().mapNotNull(BOOST::get)
    private fun apart(setting: (String) -> String?) = (setting("FieldBoosterMins")?.toLongOrNull() ?: 15) * 60

    /** For the dashboard: every trip that is switched on, with the seconds until it is due (0 = now), soonest first. */
    fun upcoming(now: Long, setting: (String) -> String?): List<Pair<Job, Long>> {
        var free = BOOST.values.maxOf { last(it, setting) } + apart(setting)
        val boosters = boosters(setting).sortedBy { last(it, setting) }.map { job ->
            val at = maxOf(last(job, setting) + job.seconds, free, now)
            free = at + apart(setting)
            job to at
        }
        val collect = COLLECT.filter { (check, _) -> setting(check) == "1" }.map { (_, job) -> job to maxOf(last(job, setting) + job.seconds, now) }
        return (boosters + collect).map { (job, at) -> job to at - now }.sortedBy { it.second }
    }

    /** The next trip that is due at [now] (Unix seconds), or null. [lastBooster] keeps the boosters taking turns. */
    fun due(now: Long, lastBooster: String?, setting: (String) -> String?) = boosterDue(now, lastBooster, setting) ?: collectDue(now, setting)

    fun boosterDue(now: Long, lastBooster: String?, setting: (String) -> String?): Job? {
        fun last(job: Job) = last(job, setting)
        val chosen = boosters(setting)
        val apart = apart(setting)
        if (now - BOOST.values.maxOf(::last) > apart) {
            val from = chosen.indexOfFirst { it.title == lastBooster } + 1
            return (chosen.drop(from) + chosen.take(from)).firstOrNull { now - last(it) > it.seconds }
        }
        return null
    }

    fun collectDue(now: Long, setting: (String) -> String?) = COLLECT.firstOrNull { (check, job) -> setting(check) == "1" && now - last(job, setting) > job.seconds }?.second
}
