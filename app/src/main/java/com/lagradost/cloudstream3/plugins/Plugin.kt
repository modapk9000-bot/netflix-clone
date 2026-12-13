package com.lagradost.cloudstream3.plugins

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorRegistry

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class CloudstreamPlugin

open class Plugin {
    val registeredMainApis = mutableListOf<MainAPI>()
    var openSettings: ((Context) -> Unit)? = null
    var filename: String? = null

    open fun load(context: Context) {
        AcraApplication.context = context.applicationContext
        load()
    }

    open fun load() {
    }

    fun registerMainAPI(api: MainAPI) {
        registeredMainApis.add(api)
        if (APIHolder.allProviders.none { it.name == api.name }) {
            APIHolder.allProviders.add(api)
            APIHolder.apis.add(api)
        }
    }

    fun registerExtractorAPI(extractor: ExtractorApi) {
        ExtractorRegistry.register(extractor)
    }
}

open class BasePlugin : Plugin() {
    var activity: Activity? = null

    override fun load(context: Context) {
        AcraApplication.context = context.applicationContext
        if (context is Activity) {
            activity = context
        }
        load()
    }

    override fun load() {
    }
}

