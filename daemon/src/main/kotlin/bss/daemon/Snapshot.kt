// The dashboard's /status: what each clone is doing, its levels, planters and next trips.
// Entry points: Daemon.snapshot(), Gauges.
package bss.daemon

import bss.engine.Hud
import bss.engine.Jobs
import bss.engine.Nectar
import bss.engine.NectarPlan
import bss.engine.Overview
import bss.engine.TadSync
import org.json.JSONArray
import org.json.JSONObject

/** Bag and nectar as last seen on one screen. Reads a few rows, at most once a second, however many browsers ask. */
class Gauges(private val screen: Screen) {
    private var at = 0L
    private val looks = ArrayDeque<Map<String, Double>>()
    /** 0.0 to 1.0, or null while the game's bar has not been seen. */
    var bag: Double? = null
        private set
    /** Icons move for a moment when a number changes, so the middle one of the last three looks counts. */
    var nectar: Map<String, Double>? = null
        private set

    @Synchronized fun refresh() {
        val now = System.nanoTime()
        if (at != 0L && now - at < 1_000_000_000) return
        at = now
        val f = screen.strip(ROWS) ?: return
        if (!Hud.visible(f)) return // covered or not in the game: keep what we knew
        bag = Hud.bag(f)
        looks.addLast(Nectar.read(f))
        if (looks.size > 3) looks.removeFirst()
        nectar = looks[0].keys.associateWith { name -> looks.map { it.getValue(name) }.sorted()[looks.size / 2] }
    }

    /** Is the game's bar on screen right now? */
    fun inGame() = screen.frameAgeMs < 5000 && screen.strip(ROWS)?.let(Hud::visible) == true

    /** The screen now belongs to a game that starts again. */
    @Synchronized fun forget() { bag = null; nectar = null; looks.clear() }

    private companion object { val ROWS = Hud.BAR_ROWS.first..107 }
}

/** Uses cached health values: fetching them live would lock the window manager and delay keys. */
fun Daemon.snapshot(): JSONObject = JSONObject().put("system", system).put("breeze", breeze.json()).put("instances", JSONArray(all().map { it.snapshot().put("panel", if (dark) "off" else "on") }))

private fun Instance.snapshot(): JSONObject {
    val h = health
    val now = System.currentTimeMillis() / 1000
    val own = macro.settings::own
    val status = macro.status
    runCatching { gauges.refresh() } // a display of another size cannot be read
    val least = if (own("PlanterMode") == "2") NectarPlan.order(own).toMap() else emptyMap()
    val names = least.keys + (Nectar.FIELDS.keys - least.keys)
    return JSONObject().put("id", id).put("package", pkg).put("display", screen.displayId)
        .put("frames", screen.frameCount).put("frameAgeMs", screen.frameAgeMs).put("walking", walking)
        .put("macro", status).put("macroAgeS", macro.statusAgeS).put("uptimeS", macro.uptimeS ?: JSONObject.NULL).put("step", Overview.step(status)).put("leaveAt", Overview.leaveAt(status, own) ?: JSONObject.NULL)
        .put("bag", gauges.bag ?: JSONObject.NULL)
        .put("nectar", JSONArray(gauges.nectar?.let { levels -> names.map { JSONObject().put("name", it).put("level", levels[it] ?: 0.0).put("least", least[it] ?: JSONObject.NULL) } } ?: emptyList<Any>()))
        .put("planters", JSONArray(Overview.planters(now, own).map { JSONObject().put("name", it.planter).put("field", it.field).put("left", it.left).put("grown", it.grown) }))
        .put("trips", JSONArray(Jobs.upcoming(now, own).map { (job, left) -> JSONObject().put("name", job.title).put("left", left) }))
        .put("sync", Sync.now()?.takeIf { TadSync.role(own) != "Off" }?.let { JSONObject().put("field", it.field).put("left", Sync.left(it)) } ?: JSONObject.NULL)
        .put("keys", JSONArray(keyboard.heldKeys())).put("restarts", restarts)
        .put("running", h?.pid != null).put("ramMb", h?.ramMb ?: -1).put("swapMb", h?.swapMb ?: -1).put("warnings", h?.warnings ?: "")
}
