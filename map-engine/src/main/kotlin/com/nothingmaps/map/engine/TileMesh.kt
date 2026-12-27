package com.nothingmaps.map.engine

import com.nothingmaps.map.data.Earcut
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.VectorTile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Geometría ya lista de una tesela, generada en un hilo de fondo. Vértices de 16 bytes:
 * - posición: 3 float. X e Y en unidades de tesela (0..[EXTENT], Y hacia el sur), Z en metros;
 * - normal: 3 bytes con signo (en el mismo sistema que la posición);
 * - material: 1 byte, índice en la paleta de la skin (así cambiar la paleta no obliga a regenerar teselas).
 *
 * Son triángulos sueltos, agrupados por pasada: el motor pinta la pasada 0 de todas las teselas, luego la 1, etc.
 * (un draw call por pasada y tesela).
 *
 * Los vértices van en trozos ([chunks], ya en el orden final: pasada 0, pasada 1…) y se suben a la GPU uno tras
 * otro: así no hace falta un búfer único del tamaño de toda la tesela además de los trozos (en una ciudad eran
 * decenas de MB repetidos en el montón de Java, y eso cerraba la app).
 */
class TileMesh(
    /** Trozos de vértices, cada uno con su `limit()` = bytes útiles. */
    val chunks: List<ByteBuffer>,
    /** Primer vértice de cada pasada. */
    val passStart: IntArray,
    /** Número de vértices de cada pasada. */
    val passCount: IntArray,
    /** Sitios de la tesela para los iconos y puntos del mapa. */
    val pois: List<TilePoi> = emptyList(),
    /** Nivel de detalle con el que se ha generado (0 = completo; más = simplificada por ser muy densa). */
    val detail: Int = 0,
    /** true si se llegó al tope de vértices y se dejó geometría fuera. */
    val truncated: Boolean = false,
) {
    val vertexCount: Int = passCount.sum()
    val bytes: Int get() = vertexCount * BYTES_PER_VERTEX

    companion object {
        const val BYTES_PER_VERTEX = 16
        const val EXTENT = 4096f
    }
}

/**
 * Un sitio de la tesela: posición en unidades de tesela, su icono (null = punto blanco de lugar secundario) y el
 * `rank` de OpenMapTiles (menor = más relevante).
 */
class TilePoi(val x: Float, val y: Float, val icon: PoiIcon?, val rank: Int)

/** Cómo pinta el motor una pasada. */
class PassSpec(
    /** Mezcla alfa. Las pasadas con mezcla pintan cada píxel una sola vez (stencil): dos sombras no se suman. */
    val blend: Boolean = false,
    /** Prueba y escribe profundidad (volúmenes). */
    val depth: Boolean = false,
)

/** Convierte una tesela vectorial en geometría. Se llama en hilos de fondo: tiene que ser seguro entre hilos. */
interface TileMeshBuilder {
    /** Capas de la tesela que hacen falta; las demás no se decodifican. */
    val layers: Set<String>

    /** Las pasadas que genera [build], en el orden en que se pintan. */
    val passes: List<PassSpec>

    /** [tile] puede ser null (tesela sin datos: mar abierto): se devuelve al menos el fondo. */
    fun build(id: TileId, tile: VectorTile?): TileMesh
}

/**
 * Acumula triángulos por pasada y los empaqueta en un [TileMesh]. No es seguro entre hilos: uno por tesela.
 *
 * Con [maxVertices] la tesela tiene un tope duro: lo que no quepa se descarta por primitivas enteras (nunca medio
 * triángulo) y [truncated] queda a true. Es la última red: la skin debe elegir antes un nivel de detalle que quepa.
 */
class MeshWriter(private val passes: Int, val maxVertices: Int = Int.MAX_VALUE) {
    // Por pasada, trozos de vértices ya en su formato final (16 bytes). Crecer no copia nada ni reserva el doble.
    private val chunks = Array(passes) { ArrayList<ByteBuffer>() }
    private val count = IntArray(passes)

    /** Vértices escritos en todas las pasadas. */
    var total = 0
        private set

    /** true si alguna primitiva no cupo en [maxVertices]. */
    var truncated = false
        private set

    /** ¿Caben [n] vértices más? Si no, se marca la malla como recortada. */
    fun room(n: Int): Boolean {
        if (total.toLong() + n <= maxVertices) return true
        truncated = true
        return false
    }

    fun vertex(pass: Int, x: Float, y: Float, z: Float, mat: Int, nx: Float = 0f, ny: Float = 0f, nz: Float = 1f) {
        if (total >= maxVertices) { truncated = true; return }
        val list = chunks[pass]
        var c = list.lastOrNull()
        if (c == null || !c.hasRemaining()) {
            val verts = if (c == null) FIRST_CHUNK else minOf(c.capacity() / TileMesh.BYTES_PER_VERTEX * 2, MAX_CHUNK)
            c = ByteBuffer.allocateDirect(verts * TileMesh.BYTES_PER_VERTEX).order(ByteOrder.nativeOrder())
            list.add(c)
        }
        c!!.putFloat(x).putFloat(y).putFloat(z)
        c.put(b(nx).toByte()).put(b(ny).toByte()).put(b(nz).toByte()).put((mat and 0x7F).toByte())
        count[pass]++
        total++
    }

    private fun b(v: Float): Int = (v * 127f).toInt().coerceIn(-127, 127)

    fun triangle(pass: Int, ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, z: Float, mat: Int) {
        if (!room(3)) return
        vertex(pass, ax, ay, z, mat)
        vertex(pass, bx, by, z, mat)
        vertex(pass, cx, cy, z, mat)
    }

    fun quad(pass: Int, x0: Float, y0: Float, x1: Float, y1: Float, z: Float, mat: Int) {
        triangle(pass, x0, y0, x1, y0, x1, y1, z, mat)
        triangle(pass, x0, y0, x1, y1, x0, y1, z, mat)
    }

    /** Polígono con huecos (el primer anillo es el exterior), plano a la altura [z], desplazado ([dx], [dy]). */
    fun polygon(pass: Int, rings: List<FloatArray>, z: Float, mat: Int, dx: Float = 0f, dy: Float = 0f) {
        if (truncated && total >= maxVertices) return
        val idx = Earcut.triangulate(rings)
        if (idx.isEmpty() || !room(idx.size)) return
        val flat = if (rings.size == 1) rings[0] else FloatArray(rings.sumOf { it.size }).also { f ->
            var o = 0
            for (r in rings) { r.copyInto(f, o); o += r.size }
        }
        for (i in idx) vertex(pass, flat[i * 2] + dx, flat[i * 2 + 1] + dy, z, mat)
    }

    /**
     * Paredes de un anillo entre [z0] y [z1], con la normal de cada vértice promediada entre sus dos tramos para
     * que las esquinas redondeadas se sombreen de forma continua. Vale para exteriores y huecos: la normal se
     * orienta hacia fuera del sólido según el sentido del anillo.
     */
    fun walls(pass: Int, ring: FloatArray, z0: Float, z1: Float, mat: Int) {
        val n = ring.size / 2
        if (n < 3 || !room(n * 6)) return
        // Área con signo positiva (exterior en MVT) → el exterior queda a la izquierda del avance... se resuelve
        // con el signo: la normal (dy, −dx) apunta hacia fuera cuando el área es positiva.
        var area = 0.0
        var j = n - 1
        for (i in 0 until n) {
            area += ring[j * 2].toDouble() * ring[i * 2 + 1] - ring[i * 2].toDouble() * ring[j * 2 + 1]
            j = i
        }
        val sgn = if (area >= 0) 1f else -1f
        val enx = FloatArray(n)
        val eny = FloatArray(n)
        for (i in 0 until n) {
            val k = (i + 1) % n
            val dx = ring[k * 2] - ring[i * 2]
            val dy = ring[k * 2 + 1] - ring[i * 2 + 1]
            val len = sqrt(dx * dx + dy * dy)
            if (len > 1e-4f) {
                enx[i] = dy / len * sgn
                eny[i] = -dx / len * sgn
            }
        }
        for (i in 0 until n) {
            val k = (i + 1) % n
            val prev = (i + n - 1) % n
            // Normal del vértice i = media de los tramos (prev→i) e (i→k); la del k, de (i→k) y (k→k+1).
            var ax = enx[prev] + enx[i]
            var ay = eny[prev] + eny[i]
            var bx = enx[i] + enx[k]
            var by = eny[i] + eny[k]
            val al = sqrt(ax * ax + ay * ay)
            val bl = sqrt(bx * bx + by * by)
            if (al > 1e-4f) { ax /= al; ay /= al } else { ax = enx[i]; ay = eny[i] }
            if (bl > 1e-4f) { bx /= bl; by /= bl } else { bx = enx[i]; by = eny[i] }
            val x0 = ring[i * 2]
            val y0 = ring[i * 2 + 1]
            val x1 = ring[k * 2]
            val y1 = ring[k * 2 + 1]
            vertex(pass, x0, y0, z0, mat, ax, ay, 0f)
            vertex(pass, x1, y1, z0, mat, bx, by, 0f)
            vertex(pass, x1, y1, z1, mat, bx, by, 0f)
            vertex(pass, x0, y0, z0, mat, ax, ay, 0f)
            vertex(pass, x1, y1, z1, mat, bx, by, 0f)
            vertex(pass, x0, y0, z1, mat, ax, ay, 0f)
        }
    }

    /**
     * Cinta de semiancho [half] a lo largo de [line] ([x0, y0, x1, y1, …]): un cuadrilátero por tramo y un par de
     * triángulos en cada vértice interior para tapar el hueco del giro (unión en bisel). [dx]/[dy] la desplazan.
     */
    fun ribbon(
        pass: Int, line: FloatArray, half: Float, z: Float, mat: Int, dx: Float = 0f, dy: Float = 0f, closed: Boolean = false,
        /** Desplazamiento lateral de la cinta respecto a la línea (rayas de carril). */
        side: Float = 0f,
    ) {
        val n = line.size / 2
        if (n < 2) return
        var pnx = 0f
        var pny = 0f
        var hasPrev = false
        var firstNx = 0f
        var firstNy = 0f
        var hasFirst = false
        val segs = if (closed) n else n - 1
        for (i in 0 until segs) {
            val k = (i + 1) % n
            val ax0 = line[i * 2] + dx
            val ay0 = line[i * 2 + 1] + dy
            val bx0 = line[k * 2] + dx
            val by0 = line[k * 2 + 1] + dy
            val ddx = bx0 - ax0
            val ddy = by0 - ay0
            val len = sqrt(ddx * ddx + ddy * ddy)
            if (len < 1e-3f) continue
            val nx = -ddy / len * half
            val ny = ddx / len * half
            val ox = -ddy / len * side
            val oy = ddx / len * side
            val ax = ax0 + ox
            val ay = ay0 + oy
            val bx = bx0 + ox
            val by = by0 + oy
            triangle(pass, ax + nx, ay + ny, bx + nx, by + ny, bx - nx, by - ny, z, mat)
            triangle(pass, ax + nx, ay + ny, bx - nx, by - ny, ax - nx, ay - ny, z, mat)
            if (hasPrev) {
                triangle(pass, ax, ay, ax + pnx, ay + pny, ax + nx, ay + ny, z, mat)
                triangle(pass, ax, ay, ax - pnx, ay - pny, ax - nx, ay - ny, z, mat)
            }
            if (!hasFirst) { firstNx = nx; firstNy = ny; hasFirst = true }
            pnx = nx
            pny = ny
            hasPrev = true
        }
        if (closed && hasPrev && hasFirst) {
            val ax = line[0] + dx
            val ay = line[1] + dy
            triangle(pass, ax, ay, ax + pnx, ay + pny, ax + firstNx, ay + firstNy, z, mat)
            triangle(pass, ax, ay, ax - pnx, ay - pny, ax - firstNx, ay - firstNy, z, mat)
        }
    }

    val pois = ArrayList<TilePoi>()

    /** Empaqueta lo escrito. [detail] = nivel de detalle con el que la skin lo generó (solo informativo). */
    fun build(detail: Int = 0): TileMesh {
        val start = IntArray(passes)
        val out = ArrayList<ByteBuffer>()
        var s = 0
        for (p in 0 until passes) {
            start[p] = s
            for (c in chunks[p]) {
                c.flip()
                out.add(c)
            }
            s += count[p]
        }
        return TileMesh(out, start, count.copyOf(), pois, detail, truncated)
    }

    private companion object {
        /** El primer trozo de cada pasada es pequeño (casi todas las teselas de campo tienen poco) y luego dobla. */
        const val FIRST_CHUNK = 256
        /** 16 384 vértices = 256 KB por trozo como mucho. */
        const val MAX_CHUNK = 16384
    }
}
