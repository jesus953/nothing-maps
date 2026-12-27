package com.nothingmaps.map.data

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TileSlicingInterceptorTest {
    private val nijar = File("../map-engine/src/test/resources/teselas/nijar_14_8091_6379.pbf.gz").readBytes()
    private val base = "https://tiles.openfreemap.org/planet/20260101_pt"

    /** Servidor de mentira (un cliente OkHttp que no sale a la red): apunta qué se le pide y responde [answer]. */
    private class FakeServer(val answer: (Request) -> Response) : Call.Factory {
        val asked = ArrayList<String>()
        private val client = OkHttpClient.Builder().addInterceptor { chain ->
            synchronized(asked) { asked.add(chain.request().url.toString()) }
            answer(chain.request())
        }.build()

        override fun newCall(request: Request): Call = client.newCall(request)
    }

    private fun ok(request: Request, body: ByteArray, type: String = "application/vnd.mapbox-vector-tile") = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .header("Cache-Control", "max-age=315360000").header("Expires", "Fri, 19 Dec 2036 02:19:35 GMT").header("ETag", "\"abc\"")
        .body(body.toResponseBody(type.toMediaType())).build()

    private fun status(request: Request, code: Int) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("x").body(ByteArray(0).toResponseBody(null)).build()

    /** Pide [url] a través del interceptor; lo que este no corta sale por [upstream]. */
    private fun TileSlicingInterceptor.fetch(url: String, upstream: FakeServer): Response =
        OkHttpClient.Builder().addInterceptor(this).addInterceptor { upstream.newCall(it.request()).execute() }.build()
            .newCall(get(url)).execute()

    private fun get(url: String) = Request.Builder().url(url).header("User-Agent", "prueba").build()

    @Test
    fun `una tesela z17 se fabrica con su madre z14 y no se pide al servidor`() {
        val parents = FakeServer { ok(it, nijar) }
        val upstream = FakeServer { error("no debería salir nada por aquí: ${it.url}") }
        val slicer = TileSlicingInterceptor(parents)
        // z17 (64731, 51037) cuelga de z14 (8091, 6379): 64731 >> 3 = 8091, 51037 >> 3 = 6379.
        val response = slicer.fetch("$base/17/64731/51037.pbf", upstream)
        assertEquals(200, response.code)
        assertEquals(listOf("$base/14/8091/6379.pbf"), parents.asked)
        assertEquals("max-age=315360000", response.header("Cache-Control"))
        assertEquals(null, response.header("ETag"), "la hija no hereda el ETag de la madre")
        val expected = TileSlicer.slice(TileSlicer.parse(nijar), 3, 64731 and 7, 51037 and 7)
        assertTrue(expected.isNotEmpty())
        assertTrue(expected.contentEquals(response.body!!.bytes()))
    }

    @Test
    fun `las hijas de una misma madre la descargan una sola vez`() {
        val parents = FakeServer { ok(it, nijar) }
        val upstream = FakeServer { error("nada por aquí") }
        val slicer = TileSlicingInterceptor(parents)
        val threads = (0 until 16).map { i ->
            Thread { slicer.fetch("$base/16/${8091 * 4 + i % 4}/${6379 * 4 + i / 4}.pbf", upstream).close() }
        }
        threads.forEach(Thread::start); threads.forEach(Thread::join)
        assertEquals(1, parents.asked.size)
    }

    @Test
    fun `la madre pedida directamente sale por el cliente con cache y lo demas no se toca`() {
        val parents = FakeServer { ok(it, nijar) }
        val upstream = FakeServer { ok(it, ByteArray(3)) }
        val slicer = TileSlicingInterceptor(parents)
        slicer.fetch("$base/14/8091/6379.pbf", upstream).close()
        slicer.fetch("$base/9/252/199.pbf", upstream).close()
        slicer.fetch("$base/18/1/1.pbf", upstream).close()                       // por encima del tope: tal cual
        slicer.fetch("https://otro.example/tiles/16/1/1.pbf", upstream).close() // otro servidor: tal cual
        assertEquals(listOf("$base/14/8091/6379.pbf"), parents.asked)
        assertEquals(listOf("$base/9/252/199.pbf", "$base/18/1/1.pbf", "https://otro.example/tiles/16/1/1.pbf"), upstream.asked)
    }

    @Test
    fun `el TileJSON marcado se pide sin la marca y vuelve con el zoom maximo subido`() {
        val json = """{"tilejson":"3.0.0","tiles":["$base/{z}/{x}/{y}.pbf"],"maxzoom": 14,"minzoom":0}"""
        val upstream = FakeServer { ok(it, json.toByteArray(), "application/json") }
        val slicer = TileSlicingInterceptor(FakeServer { error("no") })
        val url = TileSlicingInterceptor.slicedTileJsonUrl("https://tiles.openfreemap.org/planet")
        assertEquals("https://tiles.openfreemap.org/planet?nm_maxzoom=17", url)
        val body = slicer.fetch(url, upstream).body!!.string()
        assertEquals(listOf("https://tiles.openfreemap.org/planet"), upstream.asked)
        assertTrue("\"maxzoom\":17" in body && "\"minzoom\":0" in body, body)
    }

    @Test
    fun `si el servidor ya no acaba en z14 el TileJSON se deja como viene`() {
        val json = """{"tiles":["$base/{z}/{x}/{y}.pbf"],"maxzoom":15}"""
        val upstream = FakeServer { ok(it, json.toByteArray(), "application/json") }
        val slicer = TileSlicingInterceptor(FakeServer { error("no") })
        val body = slicer.fetch("https://tiles.openfreemap.org/planet?nm_maxzoom=17", upstream).body!!.string()
        assertEquals(json, body)
    }

    @Test
    fun `sin red o sin madre el fallo llega al mapa tal cual`() {
        val upstream = FakeServer { error("nada por aquí") }
        val offline = TileSlicingInterceptor(FakeServer { throw IOException("sin red") })
        assertFailsWith<IOException> { offline.fetch("$base/16/32364/25516.pbf", upstream) }

        val missing = TileSlicingInterceptor(FakeServer { status(it, 404) })
        val response = missing.fetch("$base/16/32364/25516.pbf", upstream)
        assertEquals(404, response.code)
        assertEquals("$base/16/32364/25516.pbf", response.request.url.toString())
    }

    @Test
    fun `una madre vacia da hijas vacias y un trozo sin nada tambien`() {
        val slicer = TileSlicingInterceptor(FakeServer { ok(it, ByteArray(0)) })
        val response = slicer.fetch("$base/15/2/2.pbf", FakeServer { error("no") })
        assertEquals(200, response.code)
        assertEquals(0, assertNotNull(response.body).bytes().size)
    }
}
