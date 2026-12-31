// Runs the token model with LiteRT (TensorFlow Lite). Only TokenModel uses it, through a class loader that knows where the native library is.
package bss.daemon

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.function.Function
import org.tensorflow.lite.Interpreter

/**
 * This process is started by app_process, not installed, so System.loadLibrary finds nothing in our APK. [open] therefore loads this class a second
 * time, with a loader that has the APK's library folder on its path. The two copies only share types of Android itself, such as Function.
 */
class LiteRt(model: File, threads: Int) : Function<ByteBuffer, ByteBuffer>, AutoCloseable {
    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(threads))
    private val answer = ByteBuffer.allocateDirect(interpreter.getOutputTensor(0).numBytes()).order(ByteOrder.nativeOrder())

    override fun apply(picture: ByteBuffer): ByteBuffer {
        picture.rewind()
        answer.rewind()
        interpreter.run(picture, answer)
        return answer.apply { rewind() }
    }

    override fun close() = interpreter.close()

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun open(model: File, threads: Int): Function<ByteBuffer, ByteBuffer> {
            val apk = System.getProperty("java.class.path")!!.split(":").first { it.endsWith(".apk") }
            val loader = dalvik.system.PathClassLoader(apk, "$apk!/lib/arm64-v8a", ClassLoader.getSystemClassLoader().parent)
            return try {
                loader.loadClass(LiteRt::class.java.name).getConstructor(File::class.java, Int::class.java).newInstance(model, threads) as Function<ByteBuffer, ByteBuffer>
            } catch (e: java.lang.reflect.InvocationTargetException) { throw e.targetException }
        }
    }
}
