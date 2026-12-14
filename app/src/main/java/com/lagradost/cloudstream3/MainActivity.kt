package com.lagradost.cloudstream3

import android.app.Activity
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.Event
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass

const val API_VERSION = 1
var lastError: String? = null

private val jacksonResponseParser = object : ResponseParser {
    override fun <T : Any> parse(text: String, kClass: KClass<T>): T {
        return AppUtils.mapper.readValue(text, kClass.java)
    }

    override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? {
        return try {
            AppUtils.mapper.readValue(text, kClass.java)
        } catch (_: Throwable) {
            null
        }
    }

    override fun writeValueAsString(obj: Any): String {
        return AppUtils.mapper.writeValueAsString(obj)
    }
}

var app = Requests(
    baseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    defaultHeaders = mapOf("User-Agent" to USER_AGENT),
    responseParser = jacksonResponseParser
)

class MainActivity {
    companion object {
        val afterPluginsLoadedEvent = Event<Boolean>()
        val afterRepositoryLoadedEvent = Event<Boolean>()
        val reloadHomeEvent = Event<Boolean>()
        val bookmarksUpdatedEvent = Event<Boolean>()
        var activity: WeakReference<Activity>? = null
    }
}
