// The whole app: a setup screen for the link, and a WebView showing the dashboard.
// Back opens a small menu (reload, change link, close). The link holds the key, so it stays in private storage.
package bss.viewer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi

class ViewerActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("viewer", MODE_PRIVATE) }
    private lateinit var web: WebView
    private lateinit var setup: LinearLayout
    private lateinit var field: EditText
    private lateinit var problem: TextView
    private var failed = false
    private var next: String? = null // link to load once the blank page is in place

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // it is a monitor
        web = makeWeb()
        setup = makeSetup()
        val root = FrameLayout(this).apply {
            addView(web, MATCH_PARENT, MATCH_PARENT)
            addView(setup, MATCH_PARENT, MATCH_PARENT)
        }
        keepClearOfSystemBars(root)
        setContentView(root)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerBack()
        val saved = prefs.getString("link", null)
        if (saved == null) showSetup(null) else open(saved)
    }

    @SuppressLint("SetJavaScriptEnabled") // only ever loads our own page, see shouldOverrideUrlLoading
    private fun makeWeb() = WebView(this).apply {
        setBackgroundColor(getColor(R.color.background))
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webChromeClient = WebChromeClient() // shows the page's confirm and prompt boxes
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) =
                r.url.host != android.net.Uri.parse(prefs.getString("link", "")).host

            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) { failed = true; showSetup(getString(R.string.unreachable)) }
            }

            override fun onPageFinished(v: WebView, url: String) {
                if (url == "about:blank") { next?.let(v::loadUrl); next = null }
                else if (!failed) { setup.visibility = View.GONE; web.visibility = View.VISIBLE }
            }
        }
    }

    private fun makeSetup() = LinearLayout(this).apply {
        val dp = resources.displayMetrics.density
        orientation = LinearLayout.VERTICAL
        setPadding((24 * dp).toInt(), (48 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt())
        setBackgroundColor(getColor(R.color.background))
        addView(TextView(context).apply { setText(R.string.setup_title); textSize = 22f })
        addView(TextView(context).apply { setText(R.string.setup_help); textSize = 15f; setPadding(0, (8 * dp).toInt(), 0, (16 * dp).toInt()) })
        field = EditText(context).apply {
            id = View.generateViewId()
            setHint(R.string.link_hint)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        addView(field)
        problem = TextView(context).apply { setTextColor(getColor(R.color.problem)); textSize = 15f; setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt()) }
        addView(problem)
        addView(Button(context).apply {
            setText(R.string.connect)
            setOnClickListener {
                val link = DashboardLink.parse(field.text.toString())
                if (link == null) problem.setText(R.string.bad_link)
                else { prefs.edit().putString("link", link).apply(); open(link) }
            }
        })
        addView(Button(context).apply { setText(R.string.start_phones); setOnClickListener { openStart() } })
    }

    private fun openStart() = startActivity(android.content.Intent(this, StartActivity::class.java))

    private fun open(link: String) {
        failed = false
        problem.text = ""
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        // Leave the current page first: a link that differs only after # would not reload. onPageFinished goes on.
        next = link
        web.loadUrl("about:blank")
    }

    private fun showSetup(message: String?) {
        field.setText(prefs.getString("link", ""))
        problem.text = message.orEmpty()
        web.visibility = View.GONE // also stops the live view
        setup.visibility = View.VISIBLE
    }

    private fun backMenu() {
        if (setup.visibility == View.VISIBLE) return finish()
        val items = arrayOf(getString(R.string.reload), getString(R.string.change_link), getString(R.string.start_phones), getString(R.string.close))
        AlertDialog.Builder(this).setItems(items) { _, i ->
            when (i) {
                0 -> prefs.getString("link", null)?.let(::open)
                1 -> showSetup(null)
                2 -> openStart()
                else -> finish()
            }
        }.show()
    }

    @RequiresApi(33)
    private fun registerBack() = onBackInvokedDispatcher.registerOnBackInvokedCallback(0) { backMenu() }

    @SuppressLint("GestureBackNavigation") // Android 13+ uses registerBack() instead
    @Deprecated("Used below Android 13")
    override fun onBackPressed() = backMenu()

    private fun keepClearOfSystemBars(root: View) = root.setOnApplyWindowInsetsListener { v, insets ->
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        } else v.onApplyWindowInsets(insets)
    }

    override fun onPause() { super.onPause(); web.onPause() } // no streaming in the background
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
