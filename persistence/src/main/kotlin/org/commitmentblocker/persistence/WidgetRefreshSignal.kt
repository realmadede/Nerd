package org.commitmentblocker.persistence

import android.content.Context
import android.content.Intent
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, module-agnostic way for lower layers (`:usage`, `:scheduler`) to ask the
 * Home Screen widget — which lives in `:app` and can't be referenced from here — to redraw.
 *
 * The widget receiver is addressed explicitly by class name, so the broadcast never leaves
 * the app and no other app can observe or spoof it.
 */
object WidgetRefreshSignal {
    const val ACTION_REFRESH = "org.commitmentblocker.widget.ACTION_REFRESH"
    const val WIDGET_RECEIVER_CLASS = "org.commitmentblocker.widget.NerdWidgetProvider"

    /** Minimum gap between throttled refreshes, so usage ticks every few seconds stay cheap. */
    const val DEFAULT_MIN_INTERVAL_MS = 60_000L

    private val lastThrottledSentMs = AtomicLong(0L)

    /** Redraws the widget now (limit reached, midnight reset, etc.). Never throws. */
    fun send(context: Context) {
        try {
            val appContext = context.applicationContext
            val intent = Intent(ACTION_REFRESH).setClassName(appContext.packageName, WIDGET_RECEIVER_CLASS)
            appContext.sendBroadcast(intent)
        } catch (_: Exception) {
        }
    }

    /** Redraws at most once per [minIntervalMs]; cheap enough to call from a 5-second usage tick. */
    fun sendThrottled(
        context: Context,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        while (true) {
            val prev = lastThrottledSentMs.get()
            if (!shouldSend(prev, nowMs, minIntervalMs)) return
            if (lastThrottledSentMs.compareAndSet(prev, nowMs)) {
                send(context)
                return
            }
        }
    }

    /** Pure throttle rule (also tolerates the wall clock moving backwards). */
    fun shouldSend(lastSentMs: Long, nowMs: Long, minIntervalMs: Long): Boolean =
        lastSentMs <= 0L || nowMs < lastSentMs || nowMs - lastSentMs >= minIntervalMs
}
