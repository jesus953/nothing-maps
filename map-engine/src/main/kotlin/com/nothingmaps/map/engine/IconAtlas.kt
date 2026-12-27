package com.nothingmaps.map.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.core.graphics.PathParser

/**
 * Pack de iconos por defecto de la skin Minimapa (brief de skins §6.1): 23 iconos PROPIOS (los 18 del prototipo
 * más los 5 de transporte público del 27-dic, al final: el atlas se coloca por `ordinal`) — cuadrado redondeado de
 * 32 con radio 8, relleno del color de su categoría, glifo oscuro #1B1B20 y borde blanco de 2,5; los importantes
 * llevan además un anillo rojo #E0605E. Los glifos son los del prototipo (objeto `ICONS` de minimapa/app.js), en un
 * lienzo de 24. Aquí no hay ni habrá iconos ni logos de terceros: esos solo entran por los packs que importe el
 * usuario en su móvil (§6.3).
 */
enum class PoiIcon(
    /** Nombre de archivo de los packs del usuario (`gasolinera.png`…). */
    val file: String,
    val color: Int,
    val important: Boolean,
    private val fills: List<String>,
    private val strokes: List<String> = emptyList(),
    /** Elipses rellenas [cx, cy, rx, ry] y círculos de trazo [cx, cy, r]. */
    private val ellipses: List<FloatArray> = emptyList(),
    private val rings: List<FloatArray> = emptyList(),
) {
    RESTAURANTE("restaurante", FOOD, false, listOf("M6 2v7a2.2 2.2 0 0 0 1.6 2.1V22h2.2V11.1A2.2 2.2 0 0 0 11.4 9V2H10v6H9V2H8.2v6h-1V2zM17.5 2c-1.9 1.3-2.8 3.8-2.8 7v5.2h2V22h2.2V2z")),
    COMIDA_RAPIDA("comida-rapida", FOOD, false, listOf("M4 10.5C4 6.9 7.6 4 12 4s8 2.9 8 6.5zM3 12.5h18v2.2H3zM4 16.5h16V18a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z")),
    CAFETERIA("cafeteria", FOOD, false, listOf("M3.5 7h12.5v6a5 5 0 0 1-5 5H8.5a5 5 0 0 1-5-5zM16 8.5h1.8a3.2 3.2 0 0 1 0 6.4H15.5l.5-2.1h1.8a1.1 1.1 0 0 0 0-2.2H16zM3 20h15v2H3z"), strokes = listOf("M8 2.5c1 1 1 2 0 3M11.5 2.5c1 1 1 2 0 3")),
    BAR("bar", NIGHT, false, listOf("M3.5 3h17L13.2 11.4V18.5H17V21H7v-2.5h3.8v-7.1z")),
    DISCOTECA("discoteca", NIGHT, false, listOf("M12 3a9 9 0 0 0-9 9v6.5A2.5 2.5 0 0 0 5.5 21H8v-8H5.2v-1a6.8 6.8 0 0 1 13.6 0v1H16v8h2.5a2.5 2.5 0 0 0 2.5-2.5V12a9 9 0 0 0-9-9z")),
    ROPA("ropa", SHOP, false, listOf("M8.5 3 3 6.2l2.2 5L7 10.3V21h10V10.3l1.8.9 2.2-5L15.5 3c-.4 1.8-1.8 3-3.5 3s-3.1-1.2-3.5-3z")),
    ZAPATERIA("zapateria", SHOP, false, listOf("M2 16.5c0-2.6.7-6.3 2.4-7.6l3.9 3 2.9-1.3 3.4 3.1c2.5.6 7.4 1.3 7.4 4.2V20H2z")),
    SUPERMERCADO("supermercado", SHOP, false, listOf("M3 9.5h18l-2.2 11H5.2z"), strokes = listOf("M7.5 9.5 11 3.5M16.5 9.5 13 3.5")),
    GASOLINERA("gasolinera", CAR, true, listOf("M4.5 3h9.5v18H4.5zM6.8 5.4v4.8h5V5.4z"), strokes = listOf("M14 8.5h2l2.3 2.3V18a1.3 1.3 0 0 0 2.6 0V8.6L18 5.8")),
    TALLER("taller", CAR, false, listOf("M21.3 6.8a5.4 5.4 0 0 1-7.1 5.1L5.6 20.5 3.5 18.4l8.6-8.6A5.4 5.4 0 0 1 17.2 2.7L14 5.9l.9 3.2 3.2.9z")),
    APARCAMIENTO("aparcamiento", CAR, false, listOf("M6 3h7.3a5.2 5.2 0 0 1 0 10.4H10V21H6zm4 3.8v2.8h3.2a1.4 1.4 0 0 0 0-2.8z")),
    HOSPITAL("hospital", HEALTH, true, listOf("M9 3h6v6h6v6h-6v6H9v-6H3V9h6z")),
    GIMNASIO("gimnasio", SPORT, false, listOf("M1.5 10H3V8h3.2v8H3v-2H1.5zM22.5 10H21V8h-3.2v8H21v-2h1.5zM7 6.5h2.5v11H7zM14.5 6.5H17v11h-2.5zM9.5 11h5v2h-5z")),
    GOLF("golf", SPORT, false, listOf("M7 2h2.2v17H7zM9.2 2.6 18 6.5l-8.8 3.9z"), ellipses = listOf(floatArrayOf(8f, 20.5f, 5f, 1.6f), floatArrayOf(16.5f, 18.5f, 1.8f, 1.8f))),
    PUERTO("puerto", TRAVEL, true, listOf("M12 2a3 3 0 0 1 1.1 5.8V10H17v2h-3.9v7.8a7 7 0 0 0 5.7-4.8H16l3.5-4 3.5 4h-2.1A9 9 0 0 1 3.1 15H1l3.5-4L8 15H5.2a7 7 0 0 0 5.7 4.8V12H7v-2h3.9V7.8A3 3 0 0 1 12 2zm0 2a1 1 0 1 0 0 2 1 1 0 0 0 0-2z")),
    AEROPUERTO("aeropuerto", TRAVEL, true, listOf("M21 16v-2l-8-5V3.5a1.5 1.5 0 0 0-3 0V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5z")),
    CASA("casa", HOME, true, listOf("M12 3 2 11.2h3V21h5.2v-6h3.6v6H19v-9.8h3z")),
    PELUQUERIA("peluqueria", BEAUTY, false, emptyList(), strokes = listOf("M8 15.6 18.5 3M16 15.6 5.5 3"), rings = listOf(floatArrayOf(6f, 18f, 3f), floatArrayOf(18f, 18f, 3f))),
    // Transporte público: los mismos dibujos que iconos/poi (metro, tren, tranvia, ferry, teleferico). El relleno es
    // por sentido de giro (no par-impar): los huecos van en sentido contrario al contorno.
    METRO("metro", TRAVEL, false, listOf(
        "M3 21V11A9 9 0 0 1 21 11V21H18.8V11A6.8 6.8 0 0 0 5.2 11V21Z",
        "M10.3 8.2H13.7A2.6 2.6 0 0 1 16.3 10.8V17.5A1.5 1.5 0 0 1 14.8 19H9.2A1.5 1.5 0 0 1 7.7 17.5V10.8A2.6 2.6 0 0 1 10.3 8.2ZM9.5 10.8V14H14.5V10.8ZM9.5 15.6V17.2H11.1V15.6ZM12.9 15.6V17.2H14.5V15.6Z",
    )),
    TREN("tren", TRAVEL, false, listOf(
        "M9 2.5H15A3.5 3.5 0 0 1 18.5 6V15A3 3 0 0 1 15.5 18H8.5A3 3 0 0 1 5.5 15V6A3.5 3.5 0 0 1 9 2.5ZM7.8 6V10.6H16.2V6ZM8.9 12.9A1.3 1.3 0 1 0 8.9 15.5 1.3 1.3 0 0 0 8.9 12.9ZM15.1 12.9A1.3 1.3 0 1 0 15.1 15.5 1.3 1.3 0 0 0 15.1 12.9Z",
        "M8.2 19H10.7L8.5 22H6ZM15.8 19H13.3L15.5 22H18Z",
    )),
    TRANVIA("tranvia", TRAVEL, false, listOf(
        "M7 2H17V3.6H7ZM8.6 3.6H10.5L11.9 7H10ZM15.4 3.6H13.5L12.1 7H14Z",
        "M7 7H17A2.5 2.5 0 0 1 19.5 9.5V16.5A1.5 1.5 0 0 1 18 18H6A1.5 1.5 0 0 1 4.5 16.5V9.5A2.5 2.5 0 0 1 7 7ZM6.6 9.3V13H11V9.3ZM13 9.3V13H17.4V9.3ZM6.6 14.6V16.2H8.8V14.6ZM15.2 14.6V16.2H17.4V14.6Z",
        "M7 18H9.2V20.2H7ZM14.8 18H17V20.2H14.8ZM3.5 20.2H20.5V21.8H3.5Z",
    )),
    FERRY("ferry", TRAVEL, false, listOf(
        "M10.5 3.5H14V7.5H17V13H21.5L18.7 18H5.3L2.5 13H7V7.5H10.5ZM8.8 9.3V11.5H11.2V9.3ZM12.8 9.3V11.5H15.2V9.3Z",
        // La ola, rellena (el trazo del pack es de 2,4 y se comería el casco).
        "M2.6 20.3C4.3 19 6 19 7.7 20.3S10.3 21.6 12 20.3 15.3 19 17 20.3 19.7 21.6 21.4 20.3V22.2C19.7 23.5 18.7 23.5 17 22.2S13.7 20.9 12 22.2 9.4 23.5 7.7 22.2 4.3 20.9 2.6 22.2Z",
    )),
    TELEFERICO("teleferico", TRAVEL, false, listOf(
        "M2.6 5.3 21 1.9 21.4 3.7 13 5.3V9H16.5A2.5 2.5 0 0 1 19 11.5V17.5A2.5 2.5 0 0 1 16.5 20H7.5A2.5 2.5 0 0 1 5 17.5V11.5A2.5 2.5 0 0 1 7.5 9H11V5.6L3 7.1ZM7.2 11.4V15.4H11V11.4ZM13 11.4V15.4H16.8V11.4Z",
    ));

    /** Dibuja el glifo en un lienzo de 24 × 24 (ya escalado por quien llama). */
    internal fun drawGlyph(canvas: Canvas, paint: Paint) {
        paint.style = Paint.Style.FILL
        for (d in fills) canvas.drawPath(PathParser.createPathFromPathData(d), paint)
        for (e in ellipses) canvas.drawOval(RectF(e[0] - e[2], e[1] - e[3], e[0] + e[2], e[1] + e[3]), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        for (d in strokes) canvas.drawPath(PathParser.createPathFromPathData(d), paint)
        for (r in rings) canvas.drawCircle(r[0], r[1], r[2], paint)
        paint.style = Paint.Style.FILL
    }

    companion object {
        /**
         * Etiqueta de OpenStreetMap (capa `poi` de OpenMapTiles: `class` y `subclass`) → icono; null si ese sitio no
         * tiene icono propio (se pinta como punto blanco). Tabla del brief §6.1.
         */
        fun of(cls: String?, subclass: String?): PoiIcon? = when (subclass) {
            "restaurant" -> RESTAURANTE
            "fast_food" -> COMIDA_RAPIDA
            "cafe" -> CAFETERIA
            "bar", "pub" -> BAR
            "nightclub" -> DISCOTECA
            "clothes" -> ROPA
            "shoes" -> ZAPATERIA
            "supermarket", "convenience" -> SUPERMERCADO
            "fuel" -> GASOLINERA
            "car_repair" -> TALLER
            "parking" -> APARCAMIENTO
            "hospital" -> HOSPITAL
            "fitness_centre" -> GIMNASIO
            "golf_course" -> GOLF
            "marina" -> PUERTO
            "aerodrome" -> AEROPUERTO
            "hairdresser" -> PELUQUERIA
            // Transporte público (lo que ya traen las teselas). El metro llega como railway/subway; `station` es de
            // dos clases. Las paradas de autobús y los accesos siguen como punto: hay demasiados para un minimapa.
            "subway" -> METRO
            "station", "halt" -> when (cls) { "railway" -> TREN; "aerialway" -> TELEFERICO; else -> null }
            "tram_stop" -> TRANVIA
            "ferry_terminal" -> FERRY
            else -> if (cls == "airport") AEROPUERTO else null
        }
    }
}

// Colores de categoría (brief §6.1).
private const val FOOD = 0xFFFFB35C.toInt()
private const val NIGHT = 0xFFC49BFF.toInt()
private const val SHOP = 0xFFFF7CC0.toInt()
private const val CAR = 0xFF4FD3C4.toInt()
private const val HEALTH = 0xFFFF6B6B.toInt()
private const val SPORT = 0xFF9FE06A.toInt()
private const val TRAVEL = 0xFF8FB4FF.toInt()
private const val HOME = 0xFF3FBF8F.toInt()
private const val BEAUTY = 0xFFFFD75E.toInt()

/** Dibuja el pack por defecto y el logo propio en mapas de bits que el motor sube a la GPU como texturas. */
internal object IconAtlas {
    /** Lado de la celda en píxeles lógicos del prototipo: el icono de 32 más borde, anillo y sombra. */
    const val CELL = 48f
    const val COLUMNS = 6
    const val ROWS = 4

    /** Tamaño lógico del icono que sale al parar. */
    const val LOGO_W = 44f
    const val LOGO_H = 44f

    /** Atlas con todos los iconos de [PoiIcon], a [pxPerUnit] píxeles por píxel lógico. */
    fun icons(pxPerUnit: Float): Bitmap {
        val cell = (CELL * pxPerUnit).toInt()
        val bmp = Bitmap.createBitmap(cell * COLUMNS, cell * ROWS, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (icon in PoiIcon.entries) {
            val i = icon.ordinal
            canvas.save()
            canvas.translate((i % COLUMNS) * cell.toFloat(), (i / COLUMNS) * cell.toFloat())
            canvas.scale(pxPerUnit, pxPerUnit)
            val c = CELL / 2f
            // Sombra corta y pegada al icono: tiene que apagarse del todo antes del borde de la celda (con la de
            // 6 px del prototipo se cortaba ahí y dejaba un recuadro oscuro alrededor del icono).
            paint.color = Color.TRANSPARENT
            paint.setShadowLayer(1.6f * pxPerUnit, 0f, 1f * pxPerUnit, Color.argb(0x40, 0, 0, 0))
            canvas.drawRoundRect(RectF(c - 18f, c - 18f, c + 18f, c + 18f), 10f, 10f, paint)
            paint.clearShadowLayer()
            if (icon.important) {
                paint.color = 0xFFE0605E.toInt()
                canvas.drawRoundRect(RectF(c - 20.5f, c - 20.5f, c + 20.5f, c + 20.5f), 12.5f, 12.5f, paint)
            }
            paint.color = Color.WHITE
            canvas.drawRoundRect(RectF(c - 18.5f, c - 18.5f, c + 18.5f, c + 18.5f), 10.5f, 10.5f, paint)
            paint.color = icon.color
            canvas.drawRoundRect(RectF(c - 16f, c - 16f, c + 16f, c + 16f), 8f, 8f, paint)
            // Glifo al 74 % del cuadrado, centrado.
            val g = 32f * 0.74f / 24f
            canvas.translate(c - 12f * g, c - 12f * g)
            canvas.scale(g, g)
            paint.color = 0xFF1B1B20.toInt()
            icon.drawGlyph(canvas, paint)
            canvas.restore()
        }
        return bmp
    }

    /**
     * Icono que sale al parar (brief §6.3; 24-nov: pequeño, arriba a la izquierda y translúcido, como el del
     * minimapa de referencia). El de fábrica es una fruta PROPIA dibujada aquí, blanca al 62 %. Si el usuario deja su
     * propio `logo.png` en la carpeta de packs de su móvil ([userLogo]), se usa ese tal cual: es la única vía para
     * logos de terceros, que nunca van en el repositorio.
     */
    fun logo(pxPerUnit: Float, userLogo: Bitmap?): Bitmap {
        val w = (LOGO_W * pxPerUnit).toInt()
        val h = (LOGO_H * pxPerUnit).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (userLogo != null) {
            val k = minOf(w.toFloat() / userLogo.width, h.toFloat() / userLogo.height)
            val dw = userLogo.width * k
            val dh = userLogo.height * k
            canvas.drawBitmap(userLogo, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), paint)
            return bmp
        }
        canvas.scale(pxPerUnit * LOGO_W / 24f, pxPerUnit * LOGO_H / 24f)
        paint.color = Color.argb(0x9E, 255, 255, 255)
        // Fruta redonda de dos lóbulos con su hoja (dibujo propio, lienzo de 24).
        canvas.drawPath(PathParser.createPathFromPathData("M12 7.4c-1.7-1.4-4.8-1.1-6.1 1.4-1.5 2.9-.6 7.7 2 10.1 1.3 1.2 2.7 1 4.1.3 1.4.7 2.8.9 4.1-.3 2.6-2.4 3.5-7.2 2-10.1-1.3-2.5-4.4-2.8-6.1-1.4z"), paint)
        canvas.drawPath(PathParser.createPathFromPathData("M12.4 6.3c0-2 1.3-3.6 3.5-3.9.2 2.1-1.3 3.7-3.5 3.9z"), paint)
        return bmp
    }
}
