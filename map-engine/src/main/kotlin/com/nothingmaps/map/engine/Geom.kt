package com.nothingmaps.map.engine

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Operaciones sobre anillos y líneas planas ([x0, y0, x1, y1, …]). Puras: se prueban en la JVM. */
object Geom {
    /** Douglas-Peucker sobre un anillo cerrado (sin repetir el primer vértice). Nunca baja de 3 vértices. */
    fun simplifyRing(ring: FloatArray, tolerance: Float): FloatArray {
        val n = ring.size / 2
        if (n <= 4 || tolerance <= 0f) return ring
        // Se parte por los dos vértices más alejados entre sí (aprox.: el más lejano del primero) y se simplifica
        // cada mitad como línea abierta.
        var far = 1
        var best = -1f
        for (i in 1 until n) {
            val dx = ring[i * 2] - ring[0]
            val dy = ring[i * 2 + 1] - ring[1]
            val d = dx * dx + dy * dy
            if (d > best) { best = d; far = i }
        }
        val keep = BooleanArray(n)
        keep[0] = true
        keep[far] = true
        dp(ring, n, 0, far, tolerance * tolerance, keep)
        dp(ring, n, far, n, tolerance * tolerance, keep) // n ≡ vértice 0
        val count = keep.count { it }
        if (count < 3) return ring
        val out = FloatArray(count * 2)
        var o = 0
        for (i in 0 until n) if (keep[i]) { out[o++] = ring[i * 2]; out[o++] = ring[i * 2 + 1] }
        return out
    }

    private fun dp(r: FloatArray, n: Int, a: Int, b: Int, tol2: Float, keep: BooleanArray) {
        if (b - a < 2) return
        val ax = r[(a % n) * 2]
        val ay = r[(a % n) * 2 + 1]
        val bx = r[(b % n) * 2]
        val by = r[(b % n) * 2 + 1]
        var worst = -1f
        var wi = -1
        for (i in a + 1 until b) {
            val d = distSqToSegment(r[i * 2], r[i * 2 + 1], ax, ay, bx, by)
            if (d > worst) { worst = d; wi = i }
        }
        if (worst > tol2 && wi >= 0) {
            keep[wi] = true
            dp(r, n, a, wi, tol2, keep)
            dp(r, n, wi, b, tol2, keep)
        }
    }

    fun distSqToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 < 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        val cx = ax + dx * t - px
        val cy = ay + dy * t - py
        return cx * cx + cy * cy
    }

    /**
     * Redondea las esquinas de un anillo cerrado: cada esquina se recorta a una distancia que da un arco de radio
     * ≈ [radius] (limitada a la mitad del lado más corto) y se une con una Bézier cuadrática de [segments] tramos.
     * Los vértices para los que [skip] devuelve true se dejan tal cual (p. ej. los del corte de la tesela).
     */
    fun roundCorners(
        ring: FloatArray,
        radius: Float,
        segments: Int = 4,
        skip: ((x: Float, y: Float) -> Boolean)? = null,
        /** Recorte mínimo: por debajo, la esquina es tan pequeña que se deja en pico (ahorra vértices). */
        minCut: Float = 0f,
    ): FloatArray {
        val n = ring.size / 2
        if (n < 3 || radius <= 0f) return ring
        val out = ArrayList<Float>(n * 2 * (segments + 1))
        for (i in 0 until n) {
            val px = ring[i * 2]
            val py = ring[i * 2 + 1]
            val ax = ring[((i + n - 1) % n) * 2]
            val ay = ring[((i + n - 1) % n) * 2 + 1]
            val bx = ring[((i + 1) % n) * 2]
            val by = ring[((i + 1) % n) * 2 + 1]
            var ux = ax - px
            var uy = ay - py
            var vx = bx - px
            var vy = by - py
            val lu = sqrt(ux * ux + uy * uy)
            val lv = sqrt(vx * vx + vy * vy)
            if (lu < 1e-3f || lv < 1e-3f || (skip != null && skip(px, py))) {
                out.add(px); out.add(py)
                continue
            }
            ux /= lu; uy /= lu; vx /= lv; vy /= lv
            val cos = (ux * vx + uy * vy).coerceIn(-1f, 1f)
            if (cos < -0.985f) { // casi recto: nada que redondear
                out.add(px); out.add(py)
                continue
            }
            // Distancia de recorte para un arco de radio r en una esquina de ángulo θ: r / tan(θ/2).
            val tanHalf = sqrt((1f - cos) / (1f + cos + 1e-6f))
            val d = min(radius / (tanHalf + 1e-4f), min(lu, lv) * 0.5f)
            if (d < 0.05f * radius || d < minCut) {
                out.add(px); out.add(py)
                continue
            }
            val sx = px + ux * d
            val sy = py + uy * d
            val ex = px + vx * d
            val ey = py + vy * d
            for (s in 0..segments) {
                val t = s.toFloat() / segments
                val it = 1f - t
                out.add(it * it * sx + 2f * it * t * px + t * t * ex)
                out.add(it * it * sy + 2f * it * t * py + t * t * ey)
            }
        }
        return out.toFloatArray()
    }

    /** Agranda (o encoge) un anillo alrededor de su centro de masas aproximado: suficiente para una sombra. */
    fun scaleAboutCenter(ring: FloatArray, grow: Float): FloatArray {
        val n = ring.size / 2
        if (n == 0) return ring
        var cx = 0f
        var cy = 0f
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (i in 0 until n) {
            val x = ring[i * 2]
            val y = ring[i * 2 + 1]
            cx += x; cy += y
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        cx /= n; cy /= n
        val size = maxOf(maxX - minX, maxY - minY, 1e-3f)
        val k = 1f + 2f * grow / size
        val out = FloatArray(ring.size)
        for (i in 0 until n) {
            out[i * 2] = cx + (ring[i * 2] - cx) * k
            out[i * 2 + 1] = cy + (ring[i * 2 + 1] - cy) * k
        }
        return out
    }

    fun ringArea(ring: FloatArray): Float {
        var sum = 0.0
        val n = ring.size / 2
        var j = n - 1
        for (i in 0 until n) {
            sum += ring[j * 2].toDouble() * ring[i * 2 + 1] - ring[i * 2].toDouble() * ring[j * 2 + 1]
            j = i
        }
        return abs(sum / 2.0).toFloat()
    }
}
