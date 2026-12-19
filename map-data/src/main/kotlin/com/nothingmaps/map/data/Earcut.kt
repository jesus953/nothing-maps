package com.nothingmaps.map.data

import kotlin.math.abs

/**
 * Triangulación de polígonos con huecos por recorte de orejas (algoritmo de «earcut» de Mapbox, licencia ISC,
 * sin el índice de curva Z: los polígonos de una tesela son pequeños y esto corre en un hilo de fondo).
 *
 * Port de https://github.com/mapbox/earcut — Copyright (c) 2016, Mapbox. ISC License: se permite usar, copiar,
 * modificar y distribuir con o sin pago siempre que se mantengan este aviso de copyright y el de permiso. Texto
 * completo de la licencia en THIRD_PARTY_NOTICES.md.
 */
object Earcut {
    private class Node(val i: Int, val x: Double, val y: Double) {
        lateinit var prev: Node
        lateinit var next: Node
        var steiner = false
    }

    /**
     * [rings]: el primero es el exterior y el resto huecos, cada uno [x0, y0, x1, y1, …] sin repetir el primer
     * vértice. Devuelve índices de vértice (tres por triángulo) sobre la concatenación de los anillos en orden.
     */
    fun triangulate(rings: List<FloatArray>): IntArray {
        if (rings.isEmpty() || rings[0].size < 6) return IntArray(0)
        val out = IntList()
        var outer = linkedList(rings[0], 0, true) ?: return IntArray(0)
        if (outer.next === outer.prev) return IntArray(0)
        if (rings.size > 1) outer = eliminateHoles(rings, outer)
        earcutLinked(outer, out, 0)
        return out.toArray()
    }

    private class IntList {
        var data = IntArray(64)
        var size = 0
        fun add(a: Int, b: Int, c: Int) {
            if (size + 3 > data.size) data = data.copyOf(data.size * 2)
            data[size++] = a; data[size++] = b; data[size++] = c
        }
        fun toArray(): IntArray = data.copyOf(size)
    }

    private fun ringArea(r: FloatArray): Double {
        var sum = 0.0
        val n = r.size / 2
        var j = n - 1
        for (i in 0 until n) {
            sum += (r[j * 2].toDouble() - r[i * 2]) * (r[i * 2 + 1].toDouble() + r[j * 2 + 1])
            j = i
        }
        return sum
    }

    private fun linkedList(r: FloatArray, base: Int, clockwise: Boolean): Node? {
        val n = r.size / 2
        var last: Node? = null
        if (clockwise == (ringArea(r) > 0)) {
            for (i in 0 until n) last = insertNode(base + i, r[i * 2].toDouble(), r[i * 2 + 1].toDouble(), last)
        } else {
            for (i in n - 1 downTo 0) last = insertNode(base + i, r[i * 2].toDouble(), r[i * 2 + 1].toDouble(), last)
        }
        if (last != null && equal(last, last.next)) {
            removeNode(last)
            last = last.next
        }
        return last
    }

    private fun insertNode(i: Int, x: Double, y: Double, last: Node?): Node {
        val p = Node(i, x, y)
        if (last == null) {
            p.prev = p
            p.next = p
        } else {
            p.next = last.next
            p.prev = last
            last.next.prev = p
            last.next = p
        }
        return p
    }

    private fun removeNode(p: Node) {
        p.next.prev = p.prev
        p.prev.next = p.next
    }

    private fun filterPoints(start: Node, endIn: Node? = null): Node {
        var end = endIn ?: start
        var p = start
        var again: Boolean
        do {
            again = false
            if (!p.steiner && (equal(p, p.next) || area(p.prev, p, p.next) == 0.0)) {
                removeNode(p)
                end = p.prev
                p = end
                if (p === p.next) break
                again = true
            } else {
                p = p.next
            }
        } while (again || p !== end)
        return end
    }

    private fun earcutLinked(earIn: Node?, out: IntList, pass: Int) {
        var ear = earIn ?: return
        var stop = ear
        while (ear.prev !== ear.next) {
            val prev = ear.prev
            val next = ear.next
            if (isEar(ear)) {
                out.add(prev.i, ear.i, next.i)
                removeNode(ear)
                ear = next.next
                stop = next.next
                continue
            }
            ear = next
            if (ear === stop) {
                when (pass) {
                    0 -> earcutLinked(filterPoints(ear), out, 1)
                    1 -> earcutLinked(cureLocalIntersections(filterPoints(ear), out), out, 2)
                    else -> splitEarcut(ear, out)
                }
                break
            }
        }
    }

    private fun isEar(ear: Node): Boolean {
        val a = ear.prev
        val b = ear
        val c = ear.next
        if (area(a, b, c) >= 0) return false
        var p = c.next
        while (p !== a) {
            if (pointInTriangle(a.x, a.y, b.x, b.y, c.x, c.y, p.x, p.y) && area(p.prev, p, p.next) >= 0) return false
            p = p.next
        }
        return true
    }

    private fun cureLocalIntersections(startIn: Node, out: IntList): Node {
        var start = startIn
        var p = start
        do {
            val a = p.prev
            val b = p.next.next
            if (!equal(a, b) && intersects(a, p, p.next, b) && locallyInside(a, b) && locallyInside(b, a)) {
                out.add(a.i, p.i, b.i)
                removeNode(p)
                removeNode(p.next)
                start = b
                p = b
            }
            p = p.next
        } while (p !== start)
        return filterPoints(p)
    }

    private fun splitEarcut(start: Node, out: IntList) {
        var a = start
        do {
            var b = a.next.next
            while (b !== a.prev) {
                if (a.i != b.i && isValidDiagonal(a, b)) {
                    var c = splitPolygon(a, b)
                    val a2 = filterPoints(a, a.next)
                    c = filterPoints(c, c.next)
                    earcutLinked(a2, out, 0)
                    earcutLinked(c, out, 0)
                    return
                }
                b = b.next
            }
            a = a.next
        } while (a !== start)
    }

    private fun eliminateHoles(rings: List<FloatArray>, outerIn: Node): Node {
        var outer = outerIn
        val queue = ArrayList<Node>()
        var base = rings[0].size / 2
        for (h in 1 until rings.size) {
            val r = rings[h]
            if (r.size >= 2) {
                val list = linkedList(r, base, false)
                if (list != null) {
                    if (list === list.next) list.steiner = true
                    queue.add(leftmost(list))
                }
            }
            base += r.size / 2
        }
        queue.sortBy { it.x }
        for (hole in queue) outer = eliminateHole(hole, outer)
        return outer
    }

    private fun eliminateHole(hole: Node, outer: Node): Node {
        val bridge = findHoleBridge(hole, outer) ?: return outer
        val bridgeReverse = splitPolygon(bridge, hole)
        filterPoints(bridgeReverse, bridgeReverse.next)
        return filterPoints(bridge, bridge.next)
    }

    private fun findHoleBridge(hole: Node, outer: Node): Node? {
        var p = outer
        val hx = hole.x
        val hy = hole.y
        var qx = Double.NEGATIVE_INFINITY
        var m: Node? = null
        do {
            if (hy <= p.y && hy >= p.next.y && p.next.y != p.y) {
                val x = p.x + (hy - p.y) * (p.next.x - p.x) / (p.next.y - p.y)
                if (x <= hx && x > qx) {
                    qx = x
                    m = if (p.x < p.next.x) p else p.next
                    if (x == hx) return m
                }
            }
            p = p.next
        } while (p !== outer)
        var best = m ?: return null
        val stop = best
        val mx = best.x
        val my = best.y
        var tanMin = Double.POSITIVE_INFINITY
        p = best
        do {
            if (hx >= p.x && p.x >= mx && hx != p.x &&
                pointInTriangle(if (hy < my) hx else qx, hy, mx, my, if (hy < my) qx else hx, hy, p.x, p.y)
            ) {
                val tan = abs(hy - p.y) / (hx - p.x)
                if (locallyInside(p, hole) &&
                    (tan < tanMin || (tan == tanMin && (p.x > best.x || (p.x == best.x && sectorContainsSector(best, p)))))
                ) {
                    best = p
                    tanMin = tan
                }
            }
            p = p.next
        } while (p !== stop)
        return best
    }

    private fun sectorContainsSector(m: Node, p: Node): Boolean =
        area(m.prev, m, p.prev) < 0 && area(p.next, m, m.next) < 0

    private fun leftmost(start: Node): Node {
        var p = start
        var left = start
        do {
            if (p.x < left.x || (p.x == left.x && p.y < left.y)) left = p
            p = p.next
        } while (p !== start)
        return left
    }

    private fun pointInTriangle(
        ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double, px: Double, py: Double,
    ): Boolean = (cx - px) * (ay - py) >= (ax - px) * (cy - py) &&
        (ax - px) * (by - py) >= (bx - px) * (ay - py) &&
        (bx - px) * (cy - py) >= (cx - px) * (by - py)

    private fun isValidDiagonal(a: Node, b: Node): Boolean =
        a.next.i != b.i && a.prev.i != b.i && !intersectsPolygon(a, b) &&
            (
                (locallyInside(a, b) && locallyInside(b, a) && middleInside(a, b) &&
                    (area(a.prev, a, b.prev) != 0.0 || area(a, b.prev, b) != 0.0)) ||
                    (equal(a, b) && area(a.prev, a, a.next) > 0 && area(b.prev, b, b.next) > 0)
                )

    private fun area(p: Node, q: Node, r: Node): Double = (q.y - p.y) * (r.x - q.x) - (q.x - p.x) * (r.y - q.y)

    private fun equal(a: Node, b: Node): Boolean = a.x == b.x && a.y == b.y

    private fun sign(v: Double): Int = if (v > 0) 1 else if (v < 0) -1 else 0

    private fun onSegment(p: Node, q: Node, r: Node): Boolean =
        q.x <= maxOf(p.x, r.x) && q.x >= minOf(p.x, r.x) && q.y <= maxOf(p.y, r.y) && q.y >= minOf(p.y, r.y)

    private fun intersects(p1: Node, q1: Node, p2: Node, q2: Node): Boolean {
        val o1 = sign(area(p1, q1, p2))
        val o2 = sign(area(p1, q1, q2))
        val o3 = sign(area(p2, q2, p1))
        val o4 = sign(area(p2, q2, q1))
        if (o1 != o2 && o3 != o4) return true
        if (o1 == 0 && onSegment(p1, p2, q1)) return true
        if (o2 == 0 && onSegment(p1, q2, q1)) return true
        if (o3 == 0 && onSegment(p2, p1, q2)) return true
        if (o4 == 0 && onSegment(p2, q1, q2)) return true
        return false
    }

    private fun intersectsPolygon(a: Node, b: Node): Boolean {
        var p = a
        do {
            if (p.i != a.i && p.next.i != a.i && p.i != b.i && p.next.i != b.i && intersects(p, p.next, a, b)) return true
            p = p.next
        } while (p !== a)
        return false
    }

    private fun locallyInside(a: Node, b: Node): Boolean =
        if (area(a.prev, a, a.next) < 0) {
            area(a, b, a.next) >= 0 && area(a, a.prev, b) >= 0
        } else {
            area(a, b, a.prev) < 0 || area(a, a.next, b) < 0
        }

    private fun middleInside(a: Node, b: Node): Boolean {
        var p = a
        var inside = false
        val px = (a.x + b.x) / 2
        val py = (a.y + b.y) / 2
        do {
            if (((p.y > py) != (p.next.y > py)) && p.next.y != p.y &&
                (px < (p.next.x - p.x) * (py - p.y) / (p.next.y - p.y) + p.x)
            ) {
                inside = !inside
            }
            p = p.next
        } while (p !== a)
        return inside
    }

    private fun splitPolygon(a: Node, b: Node): Node {
        val a2 = Node(a.i, a.x, a.y)
        val b2 = Node(b.i, b.x, b.y)
        val an = a.next
        val bp = b.prev
        a.next = b
        b.prev = a
        a2.next = an
        an.prev = a2
        b2.next = a2
        a2.prev = b2
        bp.next = b2
        b2.prev = bp
        return b2
    }
}
