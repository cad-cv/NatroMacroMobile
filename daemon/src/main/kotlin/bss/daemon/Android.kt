// Hidden Android APIs, reached by reflection from a plain app_process.
// FakeContext and prepareProcess() are derived from scrcpy (Apache-2.0, see NOTICE).
package bss.daemon

import android.annotation.SuppressLint
import android.app.Application
import android.app.Instrumentation
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.input.InputManager
import android.os.IBinder
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceControl

const val SHELL_UID = 2000
const val SHELL_PACKAGE = "com.android.shell"

private val activityThreadClass = Class.forName("android.app.ActivityThread")
private val activityThread: Any = activityThreadClass.getDeclaredConstructor().run { isAccessible = true; newInstance() }

private fun setThreadField(name: String, value: Any?) =
    activityThreadClass.getDeclaredField(name).run { isAccessible = true; set(activityThread, value) }

/** Gives this bare process just enough of an app environment for the managers to work. Call once, first. */
fun prepareProcess() {
    setThreadField("sCurrentActivityThread", activityThread)
    setThreadField("mSystemThread", true)
    val controller = Class.forName("android.app.ConfigurationController")
        .getDeclaredConstructor(Class.forName("android.app.ActivityThreadInternal"))
    controller.isAccessible = true
    setThreadField("mConfigurationController", controller.newInstance(activityThread))
    val bindData = Class.forName("android.app.ActivityThread\$AppBindData")
    val data = bindData.getDeclaredConstructor().run { isAccessible = true; newInstance() }
    bindData.getDeclaredField("appInfo").run {
        isAccessible = true
        set(data, ApplicationInfo().apply { packageName = SHELL_PACKAGE })
    }
    setThreadField("mBoundApplication", data)
    setThreadField("mInitialApplication", Instrumentation.newApplication(Application::class.java, FakeContext))
}

/** Presents the process as com.android.shell, which is what the system checks against uid 2000. */
@SuppressLint("StaticFieldLeak")
object FakeContext : ContextWrapper(
    activityThreadClass.getDeclaredMethod("getSystemContext").invoke(activityThread) as Context
) {
    override fun getPackageName() = SHELL_PACKAGE
    override fun getOpPackageName() = SHELL_PACKAGE
    override fun getAttributionSource(): AttributionSource =
        AttributionSource.Builder(SHELL_UID).setPackageName(SHELL_PACKAGE).build()
    override fun getDeviceId() = 0
    override fun getApplicationContext(): Context = this
    override fun createPackageContext(packageName: String, flags: Int): Context = this
}

object Hidden {
    private val input = FakeContext.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val inject = InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java)
    private val setDisplay = InputEvent::class.java.getMethod("setDisplayId", Int::class.java)
    private val setButton = MotionEvent::class.java.getMethod("setActionButton", Int::class.java)

    fun createDisplay(name: String, w: Int, h: Int, dpi: Int, surface: Surface, flags: Int): VirtualDisplay {
        val ctor = DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        return ctor.newInstance(FakeContext).createVirtualDisplay(name, w, h, dpi, surface, flags)
            ?: error("createVirtualDisplay returned null")
    }

    fun uniqueId(d: Display) = Display::class.java.getMethod("getUniqueId").invoke(d) as String

    fun associate(port: String, displayUniqueId: String) {
        InputManager::class.java.getMethod("addUniqueIdAssociationByPort", String::class.java, String::class.java)
            .invoke(input, port, displayUniqueId)
    }

    fun dissociate(port: String) {
        InputManager::class.java.getMethod("removeUniqueIdAssociationByPort", String::class.java).invoke(input, port)
    }

    /** The class that knows the built-in screens; since Android 14 it is only in the system server's own code. */
    private val screens by lazy {
        val loader = Class.forName("com.android.internal.os.ClassLoaderFactory").getDeclaredMethod("createClassLoader", String::class.java, String::class.java,
            String::class.java, ClassLoader::class.java, Int::class.java, Boolean::class.java, String::class.java)
            .invoke(null, System.getenv("SYSTEMSERVERCLASSPATH"), null, null, ClassLoader.getSystemClassLoader(), 0, true, null) as ClassLoader
        loader.loadClass("com.android.server.display.DisplayControl").also {
            Runtime::class.java.getDeclaredMethod("loadLibrary0", Class::class.java, String::class.java).apply { isAccessible = true }.invoke(Runtime.getRuntime(), it, "android_servers")
        }
    }

    /** Switches the built-in panels behind Android's back: it goes on thinking they are on. Derived from scrcpy.
        Not DisplayManager.requestDisplayPower: with that, every change of brightness switches them on again. */
    fun panels(on: Boolean) {
        val power = SurfaceControl::class.java.getMethod("setDisplayPowerMode", IBinder::class.java, Int::class.java)
        val ids = screens.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
        check(ids.isNotEmpty()) { "no built-in screen found" }
        for (id in ids) power.invoke(null, screens.getMethod("getPhysicalDisplayToken", Long::class.java).invoke(null, id) as IBinder, if (on) 2 else 0)
    }

    /** Display the system bound this keyboard to, or null while the device has not shown up yet. */
    fun boundDisplay(deviceName: String): Int? = input.inputDeviceIds.toList()
        .mapNotNull { input.getInputDevice(it) }.firstOrNull { it.name == deviceName }
        ?.let { InputDevice::class.java.getMethod("getAssociatedDisplayId").invoke(it) as Int }

    /** Injects without waiting for the app, so a slow game never delays our timing. */
    fun inject(e: InputEvent, displayId: Int, actionButton: Int = 0): Boolean {
        setDisplay.invoke(e, displayId)
        if (actionButton != 0) setButton.invoke(e, actionButton)
        return inject.invoke(input, e, 0) as Boolean
    }
}
