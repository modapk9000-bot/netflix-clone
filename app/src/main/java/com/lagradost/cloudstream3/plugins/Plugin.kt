package com.lagradost.cloudstream3.plugins

import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorRegistry

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class CloudstreamPlugin

open class Plugin {
    val registeredMainApis = mutableListOf<MainAPI>()
    var openSettings: ((Context) -> Unit)? = null

    open fun load(context: Context) {
        load()
    }

    open fun load() {
    }

    fun registerMainAPI(api: MainAPI) {
        registeredMainApis.add(api)
    }

    fun registerExtractorAPI(extractor: ExtractorApi) {
        ExtractorRegistry.register(extractor)
    }
}
