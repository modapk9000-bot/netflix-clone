package com.lagradost.cloudstream3.network

import android.util.Log
import android.webkit.CookieManager
import androidx.annotation.AnyThread
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mvvm.safe
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.cookies
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.net.URI

private val DEFAULT_HEADERS = mapOf("user-agent" to USER_AGENT)

fun getHeaders(headers: Map<String, String>, cookie: Map<String, String>): Headers {
    val cookieMap = if (cookie.isNotEmpty()) {
        mapOf("Cookie" to cookie.entries.joinToString(" ") { "${it.key}=${it.value};" })
    } else emptyMap()
    return (DEFAULT_HEADERS + headers + cookieMap).toHeaders()
}

@AnyThread
class CloudflareKiller : Interceptor {
    companion object {
        const val TAG = "CloudflareKiller"
        private val ERROR_CODES = listOf(403, 503)
        private val CLOUDFLARE_SERVERS = listOf("cloudflare-nginx", "cloudflare")

        fun parseCookieMap(cookie: String): Map<String, String> =
            cookie.split(";").associate {
                val split = it.split("=")
                (split.getOrNull(0)?.trim() ?: "") to (split.getOrNull(1)?.trim() ?: "")
            }.filter { it.key.isNotBlank() && it.value.isNotBlank() }
    }

    init {
        safe { CookieManager.getInstance().removeAllCookies(null) }
    }

    val savedCookies: MutableMap<String, Map<String, String>> = mutableMapOf()

    fun getCookieHeaders(url: String): Headers {
        val ua = WebViewResolver.webViewUserAgent?.let { mapOf("user-agent" to it) } ?: emptyMap()
        return getHeaders(ua, savedCookies[URI(url).host] ?: emptyMap())
    }

    override fun intercept(chain: Interceptor.Chain): Response = runBlocking {
        val request = chain.request()
        when (val cookies = savedCookies[request.url.host]) {
            null -> {
                val response = chain.proceed(request)
                if (!(response.header("Server") in CLOUDFLARE_SERVERS && response.code in ERROR_CODES)) {
                    return@runBlocking response
                }
                response.close()
                bypassCloudflare(request)?.let {
                    Log.d(TAG, "Succeeded bypassing cloudflare: ${request.url}")
                    return@runBlocking it
                }
            }
            else -> return@runBlocking proceed(request, cookies)
        }
        return@runBlocking chain.proceed(request)
    }

    private fun getWebViewCookie(url: String): String? = safe { CookieManager.getInstance()?.getCookie(url) }

    private fun trySolveWithSavedCookies(request: Request): Boolean =
        getWebViewCookie(request.url.toString())?.let { cookie ->
            cookie.contains("cf_clearance").also { solved ->
                if (solved) savedCookies[request.url.host] = parseCookieMap(cookie)
            }
        } ?: false

    private suspend fun proceed(request: Request, cookies: Map<String, String>): Response {
        val ua = WebViewResolver.getWebViewUserAgent()?.let { mapOf("user-agent" to it) } ?: emptyMap()
        val headers = getHeaders(request.headers.toMap() + ua, cookies + request.cookies)
        return app.baseClient.newCall(request.newBuilder().headers(headers).build()).execute()
    }

    private suspend fun bypassCloudflare(request: Request): Response? {
        val url = request.url.toString()
        if (!trySolveWithSavedCookies(request)) {
            WebViewResolver(
                interceptUrl = Regex(".^"),
                additionalUrls = listOf(Regex(".")),
                userAgent = null,
                useOkhttp = false
            ).resolveUsingWebView(url) { trySolveWithSavedCookies(request) }
        }
        val cookies = savedCookies[request.url.host] ?: return null
        return proceed(request, cookies)
    }
}

@AnyThread
class DdosGuardKiller(private val alwaysBypass: Boolean = false) : Interceptor {
    val savedCookiesMap = mutableMapOf<String, Map<String, String>>()
    private var ddosBypassPath: String? = null

    override fun intercept(chain: Interceptor.Chain): Response = runBlocking {
        val request = chain.request()
        if (alwaysBypass) return@runBlocking bypassDdosGuard(request)
        val response = chain.proceed(request)
        return@runBlocking if (response.code == 403) bypassDdosGuard(request) else response
    }

    private suspend fun bypassDdosGuard(request: Request): Response {
        ddosBypassPath = ddosBypassPath ?: Regex("'(.*?)'").find(
            app.get("https://check.ddos-guard.net/check.js").text
        )?.groupValues?.get(1)
        val cookies = savedCookiesMap[request.url.host]
            ?: (request.url.scheme + "://" + request.url.host + (ddosBypassPath ?: "")).let {
                Requests().get(it).cookies.also { c -> savedCookiesMap[request.url.host] = c }
            }
        val headers = getHeaders(request.headers.toMap(), cookies + request.cookies)
        return app.baseClient.newCall(request.newBuilder().headers(headers).build()).execute()
    }
}
