// "Start BSS": buttons that start the macro on this phone, on the worker phone, or on both, and what happened.
package bss.viewer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class StartActivity : Activity() {
    private lateinit var log: TextView
    private val buttons = ArrayList<Button>()
    private val busy = AtomicInteger()
    private val worker get() = Starter.workerAddress(getSharedPreferences("viewer", MODE_PRIVATE).getString("link", null))

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        KeepAlive.renew(this)
        val dp = resources.displayMetrics.density
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * dp).toInt(), (32 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt())
        }
        fun text(size: Float) = TextView(this).apply { textSize = size; setPadding(0, 0, 0, (16 * dp).toInt()); list.addView(this) }
        fun button(label: Int, starts: Boolean = true, action: () -> Unit) = Button(this).apply {
            setText(label)
            isAllCaps = false
            minHeight = (56 * dp).toInt()
            setOnClickListener { if (starts) log.text = ""; action() }
            list.addView(this)
            if (starts) buttons += this
            if (list.childCount == 3) { // the first one is what people come for
                backgroundTintList = getColorStateList(R.color.start_button)
                setTextColor(getColor(R.color.icon_background))
            }
        }
        text(24f).setText(R.string.start_name)
        text(15f).setText(R.string.start_help)
        if (worker != null) button(R.string.start_all) { startThis(); startWorker() }
        button(R.string.start_this) { startThis() }
        if (worker != null) button(R.string.start_worker) { startWorker() }
        button(R.string.pair) { pair() }
        button(R.string.open_dashboard, starts = false) { startActivity(Intent(this, ViewerActivity::class.java)) }
        log = text(15f).apply { setPadding(0, (16 * dp).toInt(), 0, 0); setTextIsSelectable(true); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        setContentView(ScrollView(this).apply { addView(list); keepClear(this) })
    }

    private fun startThis() = work("This phone") { Starter(this, it).here() }
    private fun startWorker() {
        val host = worker ?: return
        // Android 17 and newer ask before an app may reach other devices on private addresses.
        if (android.os.Build.VERSION.SDK_INT >= 37 && checkSelfPermission(NETWORK) != PackageManager.PERMISSION_GRANTED) return requestPermissions(arrayOf(NETWORK), ASK_NETWORK)
        work("Worker phone") { Starter(this, it).there(host) }
    }

    private fun work(who: String, job: ((String) -> Unit) -> Unit) {
        if (busy.getAndIncrement() == 0) buttons.forEach { it.isEnabled = false }
        val say = { line: String -> runOnUiThread { log.append("$who: $line\n") } }
        say("looking for it")
        thread {
            try { job(say) } catch (e: Exception) { say("FAILED, ${e.message ?: e.javaClass.simpleName}") }
            runOnUiThread { if (busy.decrementAndGet() == 0) buttons.forEach { it.isEnabled = true } }
        }
    }

    private fun pair() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            log.setText(R.string.no_notifications)
            return requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK_PAIRING)
        }
        AlertDialog.Builder(this).setTitle(R.string.pair).setMessage(R.string.pair_help).setPositiveButton(R.string.open_settings) { _, _ ->
            work("Pairing") { say ->
                PairReceiver.ask(this, Ports.open().toSet())
                say("type the code into the notification \"${getString(R.string.pair_title)}\"")
                // Settings scrolls to the row with this name and marks it.
                val row = Bundle().apply { putString(KEY, "toggle_adb_wireless") }
                runOnUiThread { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(KEY, "toggle_adb_wireless").putExtra(":settings:show_fragment_args", row)) }
            }
        }.show()
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, names, results)
        if (results.firstOrNull() != PackageManager.PERMISSION_GRANTED) return
        if (code == ASK_PAIRING) { log.text = ""; pair() } else startWorker()
    }

    private companion object {
        const val KEY = ":settings:fragment_args_key"
        const val NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
        const val ASK_PAIRING = 1
        const val ASK_NETWORK = 2
    }

    private fun keepClear(root: View) = root.setOnApplyWindowInsetsListener { v, insets ->
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        } else v.onApplyWindowInsets(insets)
    }
}
