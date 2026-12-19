package com.nothingmaps.map.engine

/** Tiempos de los últimos fotogramas (intervalo entre intercambios de buffer) para medir p50/p95 y fps. */
class FrameStats(private val capacity: Int = 240) {
    private val ms = FloatArray(capacity)
    private var n = 0
    private var next = 0

    /** Total de fotogramas pintados desde que arrancó el motor. */
    @Volatile var frames = 0L
        private set

    @Synchronized
    fun add(frameMs: Float) {
        ms[next] = frameMs
        next = (next + 1) % capacity
        if (n < capacity) n++
        frames++
    }

    @Synchronized
    fun reset() {
        n = 0
        next = 0
    }

    data class Summary(val count: Int, val p50: Float, val p95: Float, val max: Float) {
        val fps: Float get() = if (p50 > 0f) 1000f / p50 else 0f
    }

    @Synchronized
    fun summary(): Summary {
        if (n == 0) return Summary(0, 0f, 0f, 0f)
        val s = ms.copyOf(n)
        s.sort()
        return Summary(n, s[n / 2], s[minOf(n - 1, (n * 95) / 100)], s[n - 1])
    }
}
