package dev.onebar.app

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window

/**
 * Счётчик кадров для скоростной ветки: сводку раз в секунду пишем в logcat с тегом OneBarPerf.
 * Колбэк FrameMetrics приходит на отдельном фоновом потоке и переподписывается с другого, так
 * что слушатель не трогает ни главный поток, ни отрисовку. В колбэке нет аллокаций: только
 * чтение счётчиков и суммирование в предвыделенные массивы.
 */
object PerfStats {
    private const val TAG = "OneBarPerf"
    private const val REPORT_PERIOD_MS = 1_000L
    /** Кадр дольше двух экранов (60 Гц) — заметный глазу дроп; хуже 100 мс — серьёзный. */
    private const val JANK_NS = 33_333_333L
    private const val SEVERE_NS = 100_000_000L

    private val phaseKeys = intArrayOf(
        FrameMetrics.UNKNOWN_DELAY_DURATION,
        FrameMetrics.INPUT_HANDLING_DURATION,
        FrameMetrics.ANIMATION_DURATION,
        FrameMetrics.LAYOUT_MEASURE_DURATION,
        FrameMetrics.DRAW_DURATION,
        FrameMetrics.SYNC_DURATION,
        FrameMetrics.COMMAND_ISSUE_DURATION,
        FrameMetrics.SWAP_BUFFERS_DURATION,
    )
    private val phaseNames = arrayOf("unknown", "input", "anim", "layout", "draw", "sync", "cmd", "swap")
    private val phaseSums = LongArray(phaseKeys.size)

    private var window: Window? = null
    private var callbackThread: HandlerThread? = null
    private var reportThread: HandlerThread? = null
    private var listener: Window.OnFrameMetricsAvailableListener? = null

    private var frames = 0L
    private var jank = 0L
    private var severe = 0L
    private var totalNs = 0L
    private var worstNs = 0L
    private var worstPhase = ""
    private var firstFrameLogged = false
    private val lock = Any()

    fun attach(target: Window) {
        if (listener != null) return
        val startUptime = Process.getStartUptimeMillis()
        val cb = HandlerThread("OneBarPerfCb").also { it.start() }
        val rep = HandlerThread("OneBarPerfReport").also { it.start() }
        callbackThread = cb
        reportThread = rep
        val cbHandler = Handler(cb.looper)
        val repHandler = Handler(rep.looper)
        val l = Window.OnFrameMetricsAvailableListener { w, m, _ ->
            val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
            synchronized(lock) {
                frames++
                totalNs += total
                if (total >= JANK_NS) jank++
                if (total >= SEVERE_NS) severe++
                if (total > worstNs) {
                    worstNs = total
                    worstPhase = dominantPhase(m)
                }
                for (i in phaseKeys.indices) phaseSums[i] += m.getMetric(phaseKeys[i])
            }
            if (!firstFrameLogged) {
                firstFrameLogged = true
                Log.i(TAG, "first frame: ${SystemClock.uptimeMillis() - startUptime} ms since process start")
            }
            // Новый кадр придёт, только если подписаться снова; с колбэк-потока этот метод
            // вызывать запрещено, поэтому переподписываемся потоком отчётов.
            listener?.let { w.removeOnFrameMetricsAvailableListener(it) }
            repHandler.post {
                val current = listener
                window?.let { it.addOnFrameMetricsAvailableListener(current!!, cbHandler) }
            }
        }
        listener = l
        window = target
        target.addOnFrameMetricsAvailableListener(l, cbHandler)
        repHandler.postDelayed({ reportLoop(repHandler) }, REPORT_PERIOD_MS)
        Log.i(TAG, "perf stats attached")
    }

    fun detach() {
        listener?.let { l -> window?.removeOnFrameMetricsAvailableListener(l) }
        callbackThread?.quitSafely()
        reportThread?.quitSafely()
        callbackThread = null
        reportThread = null
        listener = null
        window = null
    }

    private fun reportLoop(handler: Handler) {
        val f: Long
        val j: Long
        val s: Long
        val t: Long
        val w: Long
        val wp: String
        val phases: String
        synchronized(lock) {
            f = frames
            j = jank
            s = severe
            t = totalNs
            w = worstNs
            wp = worstPhase
            frames = 0; jank = 0; severe = 0; totalNs = 0; worstNs = 0; worstPhase = ""
            val sb = StringBuilder(96)
            if (f > 0) {
                for (i in phaseKeys.indices) {
                    val avg = phaseSums[i] / f / 1_000_000.0
                    if (avg >= 0.1) sb.append(phaseNames[i]).append(String.format("=%.1f ", avg))
                }
            }
            phaseSums.fill(0L)
            phases = sb.toString().trim()
        }
        if (f > 0) {
            Log.i(
                TAG,
                String.format(
                    "frames=%d avg=%.1fms jank=%d(%.1f%%) severe=%d worst=%.0fms[%s] %s",
                    f, t / f / 1e6, j, 100.0 * j / f, s, w / 1e6, wp, phases,
                ),
            )
        }
        handler.postDelayed({ reportLoop(handler) }, REPORT_PERIOD_MS)
    }

    private fun dominantPhase(m: FrameMetrics): String {
        var best = 0
        var bestNs = -1L
        for (i in phaseKeys.indices) {
            val v = m.getMetric(phaseKeys[i])
            if (v > bestNs) {
                bestNs = v
                best = i
            }
        }
        return phaseNames[best]
    }
}
