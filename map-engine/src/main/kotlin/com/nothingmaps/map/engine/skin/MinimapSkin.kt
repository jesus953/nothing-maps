package com.nothingmaps.map.engine.skin

import com.nothingmaps.map.data.GeomType
import com.nothingmaps.map.data.Mercator
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.VectorTile
import com.nothingmaps.map.engine.Geom
import com.nothingmaps.map.engine.MeshWriter
import com.nothingmaps.map.engine.PassSpec
import com.nothingmaps.map.engine.TileMesh
import com.nothingmaps.map.engine.TileMeshBuilder

/**
 * Skin «Minimapa» (brief de skins §4): mundo de colores planos, edificios muy bajos de esquinas redondeadas con
 * sombra suave, agua con borde difuminado y bruma en el horizonte.
 */
class MinimapSkin : MapSkin {
    override val id = "minimap"
    override val displayName = "Neon Coast"
    override val builder: TileMeshBuilder = Builder()
    override val litMaterials = 1 shl M_BLDG
    // Cámara del prototipo en reposo: altura 108, 52 por detrás y mirando 26 por delante → ~36° desde el cenit.
    override val defaultPitch = 72.0
    override val defaultFov = 38.0

    override fun frame(ctx: SkinContext): SkinFrame {
        val k = MinimapPalette.at(ctx.sunAltitudeDeg, ctx.sunRising).weathered(ctx.clouds, ctx.rain)
        val p = FloatArray(SkinFrame.MAX_MATERIALS * 4)
        // Como el minimapa de referencia: un fondo neutro y, encima, capas SEMITRANSPARENTES (manzanas, vegetación,
        // agua, calles) que se funden con él en vez de recortarse en colores planos.
        put(p, M_BASE, k.base, 1f)
        put(p, M_PARK, k.park, 0.9f)
        put(p, M_GROUND, k.ground, 0.88f)
        put(p, M_ROAD, k.road, 0.94f)
        put(p, M_EDGE, k.edge, 0.55f)
        put(p, M_LANE, k.edge, 0.7f)
        put(p, M_BLDG, k.bldg, 1f)
        put(p, M_WATER, k.water, 0.95f)
        put(p, M_SAND, k.sand, 0.7f)
        put(p, M_WATER_EDGE, k.water, 0.5f)
        put(p, M_SHADOW_BLDG, 0x000000, 0.07f)
        put(p, M_SHADOW_ROAD, 0x000000, 0.09f)
        // Con niebla, su color se aclara hacia un gris casi blanco (más apagado de noche).
        val pale = 0.35f + 0.65f * minOf(1f, k.light)
        val fw = ctx.fogginess * 0.55f
        val fog = floatArrayOf(
            ((k.fog shr 16) and 0xFF) / 255f * (1 - fw) + 0.9f * pale * fw,
            ((k.fog shr 8) and 0xFF) / 255f * (1 - fw) + 0.9f * pale * fw,
            (k.fog and 0xFF) / 255f * (1 - fw) + 0.92f * pale * fw,
        )
        // Distancia de dibujado larga (24-nov: «muy poca distancia de dibujado»): el mundo se va fundiendo
        // con la bruma poco a poco de 170 m a más de 1 km. Con niebla baja a 40–200 y la lluvia la acerca.
        val near = 170f + (40f - 170f) * ctx.fogginess - ctx.rain * 40f
        val far = 1150f + (200f - 1150f) * ctx.fogginess - ctx.rain * 450f
        // Prototipo: niebla de 150 a 330 con la cámara a ~133 del punto que mira.
        fun rgb(c: Int) = floatArrayOf(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
        return SkinFrame(
            p, fog, fogNear = near / CAMERA_DISTANCE, fogFar = far / CAMERA_DISTANCE, hazeTop = 0.38f,
            ambient = 0.86f * k.light, directional = 0.22f * k.light * (1f - ctx.clouds * 0.5f),
            bgA = rgb(k.bgA), bgB = rgb(k.bgB), routeGlow = k.routeGlow, rain = ctx.rain,
            // Acabado de cristal del panel: pleno de día, suave al amanecer y al atardecer y casi nada de noche.
            gloss = (0.22f + 0.5f * MinimapPalette.smooth((ctx.sunAltitudeDeg + 6f) / 14f)) * (1f - ctx.rain * 0.5f),
            // Desenfoque de cristal esmerilado, como el minimapa de referencia.
            // Muy leve: con 2,4 se veía «muy borroso» (24-nov). Solo quita el filo de los bordes.
            blur = 0.7f,
        )
    }

    private fun put(p: FloatArray, mat: Int, rgb: Int, alpha: Float) {
        p[mat * 4] = ((rgb shr 16) and 0xFF) / 255f
        p[mat * 4 + 1] = ((rgb shr 8) and 0xFF) / 255f
        p[mat * 4 + 2] = (rgb and 0xFF) / 255f
        p[mat * 4 + 3] = alpha
    }

    internal class Builder : TileMeshBuilder {
        override val layers = setOf("landcover", "landuse", "park", "water", "waterway", "transportation", "building", "poi")
        override val passes = listOf(
            PassSpec(), // P_GROUND
            PassSpec(blend = true), // P_LAND (manzanas)
            PassSpec(blend = true), // P_GREEN (vegetación y arena)
            PassSpec(blend = true), // P_WATER
            PassSpec(blend = true), // P_WATER_EDGE
            PassSpec(blend = true), // P_ROAD_SHADOW
            PassSpec(blend = true), // P_ROAD_EDGE
            PassSpec(blend = true), // P_ROAD
            PassSpec(blend = true), // P_LANE (rayas de carril)
            PassSpec(blend = true), // P_BLDG_SHADOW
            PassSpec(depth = true), // P_BLDG
        )

        override fun build(id: TileId, tile: VectorTile?): TileMesh = build(id, tile, null)

        /** [forceDetail] = nivel de detalle fijo (pruebas); null = el que quepa en el presupuesto de la tesela. */
        fun build(id: TileId, tile: VectorTile?, forceDetail: Int?): TileMesh {
            val w = MeshWriter(passes.size, MAX_TILE_VERTICES)
            val e = TileMesh.EXTENT
            w.quad(P_GROUND, 0f, 0f, e, e, 0f, M_BASE)
            if (tile == null) return w.build()

            // Unidades de tesela por metro real a la latitud de la tesela.
            val n = 1 shl id.z
            val tileMeters = Mercator.metersPerUnit((id.y + 0.5) / n) / n
            val upm = (e / tileMeters).toFloat()
            // Por debajo de z14 la calle a su ancho real no llega a un píxel: se ensancha para que se siga viendo.
            val widen = if (id.z >= 14) 1f else (1 shl (14 - id.z)) * 0.55f
            // Los vértices fuera de la tesela son del corte (margen de MVT), no esquinas de verdad.
            val cut: (Float, Float) -> Boolean = { x, y -> x <= 0f || y <= 0f || x >= e || y >= e }

            tile.layer("landuse")?.features?.forEach { f ->
                when (f.str("class")) {
                    "residential", "commercial", "industrial", "retail", "suburb", "neighbourhood", "quarter" -> Unit
                    else -> return@forEach
                }
                for (poly in f.polygons()) {
                    w.polygon(P_LAND, poly.map { Geom.roundCorners(it, PLATE_RADIUS_M * upm, 4, cut) }, 0f, M_GROUND)
                }
            }
            tile.layer("landcover")?.features?.forEach { f ->
                // El verde es SOLO la vegetación (bosque, hierba, humedal); el campo de cultivo se queda en el fondo.
                val mat = when (f.str("class")) {
                    "sand" -> M_SAND
                    "wood", "grass", "wetland" -> M_PARK
                    else -> return@forEach
                }
                for (poly in f.polygons()) w.polygon(P_GREEN, poly, 0f, mat)
            }
            tile.layer("park")?.features?.forEach { f ->
                for (poly in f.polygons()) w.polygon(P_GREEN, poly, 0f, M_PARK)
            }

            val waterEdge = WATER_EDGE_M / 2f * upm * widen
            tile.layer("water")?.features?.forEach { f ->
                for (poly in f.polygons()) {
                    w.polygon(P_WATER, poly, 0f, M_WATER)
                    for (ring in poly) edgeRibbon(w, ring, waterEdge, cut)
                }
            }
            tile.layer("waterway")?.features?.forEach { f ->
                if (f.type != GeomType.LINE) return@forEach
                val half = (if (f.str("class") == "river") 6f else 2f) * upm * widen
                for (line in f.parts) w.ribbon(P_WATER, line, half, 0f, M_WATER)
            }

            class Road(val width: Float, val line: FloatArray, val elevated: Boolean)
            val roads = ArrayList<Road>()
            tile.layer("transportation")?.features?.forEach { f ->
                if (f.type != GeomType.LINE) return@forEach
                val cls = f.str("class")
                val width = roadWidthMeters(cls) ?: return@forEach
                val layer = f.num("layer") ?: 0.0
                val elevated = f.str("brunnel") == "bridge" && (cls == "motorway" || cls == "trunk" || layer > 0)
                for (line in f.parts) roads.add(Road(width, line, elevated))
            }
            // Las calles anchas se pintan las últimas (encima de las estrechas) y las elevadas, encima de todas.
            roads.sortWith(compareBy<Road> { it.elevated }.thenBy { it.width })
            val edgeExtra = EDGE_EXTRA_M / 2f * upm * widen
            for (r in roads) {
                val half = r.width / 2f * upm * widen
                val z = if (r.elevated) ELEVATED_Z_M else 0f
                if (r.elevated) {
                    val off = ROAD_SHADOW_OFFSET_M * upm
                    w.ribbon(P_ROAD_SHADOW, r.line, half + edgeExtra, 0.02f, M_SHADOW_ROAD, off, off)
                }
                w.ribbon(P_ROAD_EDGE, r.line, half + edgeExtra, z, M_EDGE)
                w.ribbon(P_ROAD, r.line, half, z, M_ROAD)
                // Rayas de carril a lo largo de la calzada, como en el minimapa de referencia: dos en las calles y
                // cuatro en las vías anchas. Solo a z14 (de lejos no se distinguirían).
                if (id.z >= 14 && r.width >= 5.5f) {
                    val lw = 0.14f * upm
                    val offsets = if (r.width >= 8.5f) LANES_WIDE else LANES_NARROW
                    for (o in offsets) w.ribbon(P_LANE, r.line, lw, z, M_LANE, side = o * half)
                }
            }

            // Edificios. Primero se preparan (simplificados) para saber cuántos vértices saldrían: una tesela del centro
            // de una ciudad tiene miles (8.000 en Sol) y con todo el detalle pasaba de 4 millones de vértices (70 MB),
            // lo que agotaba la memoria y cerraba la app en Android Auto. Si no cabe, se baja el detalle SOLO de esa
            // tesela (menos tramos en las esquinas redondeadas, luego esquinas en pico); en un pueblo no cambia nada.
            class Bldg(val h: Float, val simple: List<FloatArray>, val serial: Int)
            val bldgs = ArrayList<Bldg>()
            var serial = 0
            var ringVerts = 0L
            var outerVerts = 0L
            tile.layer("building")?.features?.forEach { f ->
                // Altura al 35 % de la real, entre 1,5 y 18 m. El brief pedía edificios casi planos (12 %, tope 6 m), pero
                // con la cámara de persecución quedaban como losas y se pidieron con más volumen (24-nov).
                val h = ((f.num("render_height") ?: 6.0) * 0.35).toFloat().coerceIn(1.5f, 18f)
                for (poly in f.polygons()) {
                    serial++
                    val outer = poly[0]
                    if (Geom.ringArea(outer) < 6f * upm * upm) continue // menos de 6 m²: ruido
                    val simple = poly.map { Geom.simplifyRing(it, SIMPLIFY_M * upm) }
                    bldgs.add(Bldg(h, simple, serial))
                    for (r in simple) ringVerts += r.size / 2
                    outerVerts += simple[0].size / 2
                }
            }
            val detail = forceDetail ?: detailFor(w.total, ringVerts, outerVerts)
            val segments = CORNER_SEGMENTS[detail]
            val plateRibbon = detail < DETAIL_NO_PLATE_RIBBON
            for (b in bldgs) {
                val simple = b.simple
                val h = b.h
                // Radio de 1,2 a 3,4 m, fijo para cada edificio (sale igual en cada carga).
                val radius = (1.2f + 2.2f * hash01(id.x * 73856093 xor id.y * 19349663 xor b.serial * 83492791)) * upm
                val rings = if (segments == 0) simple else simple.map { Geom.roundCorners(it, radius, segments, cut, minCut = 0.5f * upm) }
                // Placa urbana de la manzana (brief §4.1 «manzanas con edificios»): OpenMapTiles no trae el
                // uso de suelo residencial a z14, así que la placa sale de engordar la huella de cada edificio.
                w.polygon(P_LAND, listOf(simple[0]), 0f, M_GROUND)
                if (plateRibbon) w.ribbon(P_LAND, simple[0], BLOCK_PLATE_M * upm, 0f, M_GROUND, closed = true)
                w.polygon(P_BLDG, rings, h, M_BLDG)
                for (ring in rings) w.walls(P_BLDG, ring, 0f, h, M_BLDG)
                // Sombra suave: la misma huella, plana, desplazada y un poco más grande.
                val off = (BLDG_SHADOW_OFFSET_M + h * 0.25f) * upm // la sombra se alarga con la altura
                w.polygon(P_BLDG_SHADOW, listOf(Geom.scaleAboutCenter(rings[0], 0.5f * upm)), 0.05f, M_SHADOW_BLDG, off, off)
            }
            // Sitios: los de la tabla del brief §6.1 llevan icono; el resto de sitios con nombre, un punto blanco.
            tile.layer("poi")?.features?.forEach { f ->
                if (f.type != GeomType.POINT) return@forEach
                val p = f.parts.firstOrNull() ?: return@forEach
                if (cut(p[0], p[1])) return@forEach // el margen lo pinta la tesela vecina
                val icon = com.nothingmaps.map.engine.PoiIcon.of(f.str("class"), f.str("subclass"))
                if (icon == null && f.str("name").isNullOrBlank()) return@forEach
                w.pois.add(com.nothingmaps.map.engine.TilePoi(p[0], p[1], icon, (f.num("rank") ?: 99.0).toInt()))
            }
            return w.build(detail)
        }

        /** Borde difuminado del agua: una cinta sobre la orilla, saltándose los tramos que son el corte de la tesela. */
        private fun edgeRibbon(w: MeshWriter, ring: FloatArray, half: Float, cut: (Float, Float) -> Boolean) {
            val n = ring.size / 2
            var run = ArrayList<Float>()
            fun flush() {
                if (run.size >= 4) w.ribbon(P_WATER_EDGE, run.toFloatArray(), half, 0f, M_WATER_EDGE)
                run = ArrayList()
            }
            for (i in 0..n) {
                val a = i % n
                val b = (i + 1) % n
                val ax = ring[a * 2]
                val ay = ring[a * 2 + 1]
                if (i < n && cut(ax, ay) && cut(ring[b * 2], ring[b * 2 + 1])) {
                    flush()
                    continue
                }
                run.add(ax); run.add(ay)
                if (i < n && cut(ax, ay) && run.size > 2) flush()
            }
            flush()
        }

        private fun hash01(v: Int): Float {
            var x = v
            x = x xor (x ushr 16)
            x *= 0x7feb352d
            x = x xor (x ushr 15)
            x *= -0x7b935975
            x = x xor (x ushr 16)
            return (x and 0xFFFF) / 65535f
        }
    }

    companion object {
        // Materiales (índices en la paleta).
        const val M_PARK = 0
        const val M_GROUND = 1
        const val M_ROAD = 2
        const val M_EDGE = 3
        const val M_BLDG = 4
        const val M_WATER = 5
        const val M_SAND = 6
        const val M_WATER_EDGE = 7
        const val M_SHADOW_BLDG = 8
        const val M_SHADOW_ROAD = 9
        const val M_BASE = 10
        const val M_LANE = 11

        /** Posición de las rayas de carril, en fracciones del semiancho de la calzada. */
        val LANES_NARROW = floatArrayOf(-0.36f, 0.36f)
        val LANES_WIDE = floatArrayOf(-0.62f, -0.21f, 0.21f, 0.62f)

        /**
         * Presupuesto de vértices de una tesela (16 bytes cada uno): con todo el detalle se busca no pasar de
         * [TARGET_TILE_VERTICES] (≈ 32 MB); [MAX_TILE_VERTICES] es el tope duro, lo que pase de ahí se descarta.
         */
        const val TARGET_TILE_VERTICES = 2_000_000
        const val MAX_TILE_VERTICES = 3_000_000

        /** Tramos de cada esquina redondeada de los edificios por nivel de detalle (0 = esquinas en pico). */
        internal val CORNER_SEGMENTS = intArrayOf(4, 2, 1, 0, 0)

        /** Desde este nivel, la placa de manzana es solo la huella del edificio, sin engordar. */
        internal const val DETAIL_NO_PLATE_RIBBON = 4

        /**
         * Vértices que saldrían de los edificios con el nivel [detail] (cota por arriba): [ringVerts] = vértices de
         * todos los anillos ya simplificados y [outerVerts] los de los exteriores. Cada esquina redondeada da
         * `tramos + 1` vértices; paredes 6 por vértice, tejado ≈ 3, sombra ≈ 3, placa ≈ 3 más 12 de su cinta.
         */
        internal fun buildingEstimate(detail: Int, ringVerts: Long, outerVerts: Long): Long {
            val k = CORNER_SEGMENTS[detail] + 1L
            val ribbon = if (detail < DETAIL_NO_PLATE_RIBBON) 12L else 0L
            return 9L * k * ringVerts + 3L * k * outerVerts + (3L + ribbon) * outerVerts
        }

        /** El nivel de más detalle con el que la tesela cabe en [TARGET_TILE_VERTICES] ([base] = lo ya escrito). */
        internal fun detailFor(base: Int, ringVerts: Long, outerVerts: Long): Int {
            for (d in CORNER_SEGMENTS.indices) {
                if (base + buildingEstimate(d, ringVerts, outerVerts) <= TARGET_TILE_VERTICES) return d
            }
            return CORNER_SEGMENTS.size - 1
        }

        // Pasadas, en orden de pintado.
        const val P_GROUND = 0
        const val P_LAND = 1
        const val P_GREEN = 2
        const val P_WATER = 3
        const val P_WATER_EDGE = 4
        const val P_ROAD_SHADOW = 5
        const val P_ROAD_EDGE = 6
        const val P_ROAD = 7
        const val P_LANE = 8
        const val P_BLDG_SHADOW = 9
        const val P_BLDG = 10

        // Medidas del brief §4.1, en metros.
        /** Borde de la calle: 1,5 por cada lado (prototipo: `hw + 1.5`). */
        const val EDGE_EXTRA_M = 3f

        /** Distancia de la cámara del prototipo en reposo al punto que mira: hypot(52 + 26, 108). */
        const val CAMERA_DISTANCE = 133.2f
        const val WATER_EDGE_M = 5f
        const val ELEVATED_Z_M = 1.6f
        const val ROAD_SHADOW_OFFSET_M = 1.6f
        const val BLDG_SHADOW_OFFSET_M = 1.2f
        const val SIMPLIFY_M = 0.8f
        const val PLATE_RADIUS_M = 6f
        const val BLOCK_PLATE_M = 7f

        /** Ancho de calzada por clase de OpenMapTiles (brief §4.1); null = no se dibuja. */
        fun roadWidthMeters(cls: String?): Float? = when (cls) {
            "motorway" -> 11f
            "trunk", "primary" -> 9f
            "secondary" -> 7f
            "tertiary", "minor", "busway" -> 6f
            "service" -> 4f
            "track", "path", "pedestrian" -> 2.5f
            else -> null // rail, ferry, transit, obras…
        }
    }
}

/** Paleta de la skin Minimapa por hora solar (brief §4.2). */
class MinimapPalette(
    val ground: Int, val road: Int, val edge: Int, val bldg: Int, val water: Int,
    val park: Int, val sand: Int, val fog: Int, val routeGlow: Float,
    val bgA: Int = 0x2F2B27, val bgB: Int = 0x5A5146, val light: Float = 1f,
    /** Fondo neutro del mapa (lo que no es manzana, vegetación, agua ni calle), tomado de las capturas de referencia. */
    val base: Int = 0xC4C0B8,
) {
    /**
     * Modificadores de clima del prototipo (`palette()`), sobre todos los colores menos la ruta: [clouds] mezcla un
     * 45 % hacia el gris de igual luminancia y oscurece un 8 %; [rain] oscurece un 22 % y tiñe de azul (#5A6A8A) un 18 %.
     */
    fun weathered(clouds: Float, rain: Float): MinimapPalette {
        if (clouds <= 0f && rain <= 0f) return this
        fun w(c: Int): Int {
            var r = ((c shr 16) and 0xFF) / 255f
            var g = ((c shr 8) and 0xFF) / 255f
            var b = (c and 0xFF) / 255f
            val l = r * 0.3f + g * 0.59f + b * 0.11f
            val mixGray = clouds * 0.45f
            val dark = 1f - clouds * 0.08f - rain * 0.22f
            r = (r + (l - r) * mixGray) * dark
            g = (g + (l - g) * mixGray) * dark
            b = (b + (l * 1.02f - b) * mixGray) * dark
            if (rain > 0f) {
                val t = rain * 0.18f
                val k = 0.4f + l * 0.8f
                r += (0x5A / 255f * k - r) * t
                g += (0x6A / 255f * k - g) * t
                b += (0x8A / 255f * k - b) * t
            }
            fun ch(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255)
            return (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
        return MinimapPalette(w(ground), w(road), w(edge), w(bldg), w(water), w(park), w(sand), w(fog), routeGlow, w(bgA), w(bgB), light, w(base))
    }

    companion object {
        // Tonos sacados de los vídeos de referencia (24-nov): mucho contraste entre capas — calzada muy
        // clara, manzanas oscuras, edificios en otro tono, vegetación verde azulada y agua azul viva, sobre un fondo
        // lavanda. Orden: manzana, calzada, borde, edificio, agua, vegetación, arena, bruma, glow, fondoA, fondoB, luz, base.
        val NIGHT = MinimapPalette(0x25264A, 0xB7B3E2, 0x8E8BC8, 0x5B72D8, 0x2D7BE0, 0x1E7F74, 0x5A5378, 0x3E3BA0, 0.6f, 0x0F0C1C, 0x2C2346, 0.95f, 0x4845B4)
        val DAWN = MinimapPalette(0x8B8FB0, 0xE6E3F2, 0xBDB9D6, 0x6670A8, 0x4A9ADC, 0x3A9080, 0xC0A690, 0xD8C4D6, 0.4f, 0x6A4F55, 0x3D405E, 1f, 0xBDB9D8)
        // Día: de la comparativa día/noche de referencia (24-nov) — gris cálido claro, calzadas algo más
        // claras, edificios gris azulado, vegetación verde apagada; suave y desenfocado, sin pasteles.
        val DAY = MinimapPalette(0xADABA8, 0xD6D3CD, 0xC6C3BD, 0xA7B2C8, 0x7FB3C4, 0x86AB92, 0xCDBB95, 0xD9D6D0, 0.28f, 0x2F2B27, 0x5A5146, 1f, 0xBCB9B3)
        val DUSK = MinimapPalette(0x8E84A6, 0xEBDDE6, 0xC6B3C6, 0x6B6C9E, 0x4C8ED0, 0x3E8878, 0xCE9E84, 0xE8BFC2, 0.45f, 0x3A2220, 0x2B2340, 1f, 0xC5B4CE)

        /**
         * Paleta para una altitud del sol (brief §4.2): noche por debajo de −6°, día por encima de +8° y, entre
         * medias, el crepúsculo (amanecer si el sol sube, atardecer si baja) con su color pleno a +1°.
         * Todo interpolado con smoothstep: no hay saltos.
         */
        fun at(sunAltitudeDeg: Float, rising: Boolean): MinimapPalette {
            val twilight = if (rising) DAWN else DUSK
            return when {
                sunAltitudeDeg <= -6f -> NIGHT
                sunAltitudeDeg >= 8f -> DAY
                sunAltitudeDeg < 1f -> mix(NIGHT, twilight, smooth((sunAltitudeDeg + 6f) / 7f))
                else -> mix(twilight, DAY, smooth((sunAltitudeDeg - 1f) / 7f))
            }
        }

        fun smooth(t: Float): Float {
            val x = t.coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        fun mix(a: MinimapPalette, b: MinimapPalette, t: Float) = MinimapPalette(
            mixRgb(a.ground, b.ground, t), mixRgb(a.road, b.road, t), mixRgb(a.edge, b.edge, t),
            mixRgb(a.bldg, b.bldg, t), mixRgb(a.water, b.water, t), mixRgb(a.park, b.park, t),
            mixRgb(a.sand, b.sand, t), mixRgb(a.fog, b.fog, t), a.routeGlow + (b.routeGlow - a.routeGlow) * t,
            mixRgb(a.bgA, b.bgA, t), mixRgb(a.bgB, b.bgB, t), a.light + (b.light - a.light) * t, mixRgb(a.base, b.base, t),
        )

        fun mixRgb(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int): Int {
                val x = (a shr shift) and 0xFF
                val y = (b shr shift) and 0xFF
                return (x + (y - x) * t + 0.5f).toInt().coerceIn(0, 255)
            }
            return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
