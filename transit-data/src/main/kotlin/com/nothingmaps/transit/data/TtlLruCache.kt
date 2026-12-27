package com.nothingmaps.transit.data

/**
 * Caché en memoria con tope de entradas (la menos usada sale primero) y caducidad. Sin disco ni refrescos: una
 * entrada caducada simplemente deja de servirse y la siguiente petición del usuario va a la red.
 */
internal class TtlLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val ttlMs: Long,
    private val now: () -> Long,
) {
    private class Entry<V>(val value: V, val storedAt: Long)

    private val map = object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(key: K): V? {
        val e = map[key] ?: return null
        if (now() - e.storedAt > ttlMs) {
            map.remove(key)
            return null
        }
        return e.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        map[key] = Entry(value, now())
    }

    @Synchronized
    fun remove(key: K) {
        map.remove(key)
    }

    @get:Synchronized
    val size: Int get() = map.size

    companion object {
        /** Sin caducidad: dura lo que la sesión (el proceso). */
        const val SESSION = Long.MAX_VALUE / 2
    }
}
