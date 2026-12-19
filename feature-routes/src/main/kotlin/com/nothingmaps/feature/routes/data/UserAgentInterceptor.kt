package com.nothingmaps.feature.routes.data

import okhttp3.Interceptor
import okhttp3.Response

/** User-Agent propio para los servidores publicos (D-25): `NothingMaps/<version>`. */
class UserAgentInterceptor(private val userAgent: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder().header("User-Agent", userAgent).build()
        return chain.proceed(request)
    }
}
