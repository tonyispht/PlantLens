package com.plantlens

import android.content.Context
import android.os.SystemClock
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.sin
import kotlin.math.sqrt

/** Runs the vision model. Use from one thread only. */
class Engine(private val context: Context) {
    class Backend(val threads: Int, val nnapi: Boolean) {
        val name get() = if (nnapi) "Phone AI chip (NNAPI)" else "CPU, $threads threads"
    }

    private val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private val buffer = ByteBuffer.allocateDirect(3 * INPUT * INPUT * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** Set when the app leaves the screen, so a speed test does not carry on out of sight. */
    @Volatile var cancelled = false

    val cores = Runtime.getRuntime().availableProcessors()
    var backend = Backend(cores.coerceIn(2, 4), false)
        private set

    fun load() {
        // If the app died while trying the AI chip, never try it again.
        if (prefs.getBoolean("nnapiTrying", false)) {
            prefs.edit().putBoolean("nnapiBad", true).putBoolean("nnapiTrying", false).putBoolean("nnapi", false).commit()
        }
        backend = Backend(prefs.getInt("threads", backend.threads), prefs.getBoolean("nnapi", false))
        session = open(backend)
    }

    private fun open(b: Backend): OrtSession {
        // Map the model straight out of the APK, so it is not copied to storage a second time.
        val model = context.assets.openFd("model.onnx").use { fd ->
            fd.createInputStream().channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(b.threads)
            if (b.nnapi) options.addNnapi()
            return env.createSession(model, options)
        }
    }

    fun embed(input: FloatArray): FloatArray {
        val s = session ?: error("model not ready")
        buffer.rewind(); buffer.put(input); buffer.rewind()
        return OnnxTensor.createTensor(env, buffer, longArrayOf(1, 3, INPUT.toLong(), INPUT.toLong())).use { t ->
            s.run(mapOf("image" to t)).use { out ->
                @Suppress("UNCHECKED_CAST")
                (out[0].value as Array<FloatArray>)[0]
            }
        }
    }

    /** Times each way of running the model on this phone and keeps the fastest that gives the same answer. */
    fun speedTest(progress: (String) -> Unit): String {
        val input = FloatArray(3 * INPUT * INPUT) { sin(it * 0.0137f) + sin((it / INPUT) * 0.11f) }
        val choices = listOf(4, 2, 3, 6, 8).filter { it <= cores }.map { Backend(it, false) } +
            if (prefs.getBoolean("nnapiBad", false)) emptyList() else listOf(Backend(4.coerceAtMost(cores), true))
        var reference: FloatArray? = null
        var best = backend
        var bestMs = Long.MAX_VALUE
        val report = StringBuilder()
        session?.close(); session = null
        val before = backend
        for (b in choices) {
            if (cancelled) break
            progress(b.name)
            try {
                if (b.nnapi) prefs.edit().putBoolean("nnapiTrying", true).commit()
                session = open(b)
                var output = embed(input)   // warm-up
                val times = LongArray(3) {
                    val start = SystemClock.elapsedRealtime()
                    output = embed(input)
                    SystemClock.elapsedRealtime() - start
                }
                times.sort()
                val ref = reference ?: output.also { reference = it }
                if (similarity(ref, output) < 0.99f) {
                    report.append("${b.name}: wrong results, rejected\n")
                } else {
                    report.append("${b.name}: ${times[1]} ms\n")
                    if (times[1] < bestMs) { bestMs = times[1]; best = b }
                }
            } catch (t: Throwable) {
                Log.w("PlantLens", "backend failed: ${b.name}", t)
                report.append("${b.name}: not supported\n")
            } finally {
                if (b.nnapi) prefs.edit().putBoolean("nnapiTrying", false).commit()
                session?.close(); session = null
            }
        }
        if (cancelled) {
            session = open(before)
            return "Stopped because the app left the screen."
        }
        backend = best
        prefs.edit().putInt("threads", best.threads).putBoolean("nnapi", best.nnapi).apply()
        session = open(best)
        return report.append("\nNow using: ${best.name}").toString()
    }

    private fun similarity(a: FloatArray, b: FloatArray): Float {
        var ab = 0f; var aa = 0f; var bb = 0f
        for (i in a.indices) { ab += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i] }
        return ab / sqrt(aa * bb)
    }

    fun close() { session?.close(); session = null }
}
