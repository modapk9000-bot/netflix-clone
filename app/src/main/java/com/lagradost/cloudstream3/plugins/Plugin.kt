package com.lagradost.cloudstream3.plugins

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorRegistry

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class CloudstreamPlugin

open class Plugin {
    val registeredMainApis = mutableListOf<MainAPI>()
    var openSettings: ((Context) -> Unit)? = null
    var resources: Resources? = null
    var filename: String? = null
    var __filename: String? = null

    open fun load(context: Context) {
        AcraApplication.context = context.applicationContext
        if (resources == null) resources = context.resources
        load()
    }

    open fun load() {
    }

    open fun beforeUnload() {
    }

    fun registerMainAPI(api: MainAPI) {
        if (registeredMainApis.none { it.javaClass.name == api.javaClass.name && it.name == api.name }) {
            registeredMainApis.add(api)
        }
        synchronized(APIHolder) {
            if (APIHolder.allProviders.none { it.javaClass.name == api.javaClass.name && it.name == api.name }) {
                APIHolder.allProviders.add(api)
                APIHolder.apis.add(api)
            }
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
        if (resources == null) resources = context.resources
        activity = (context as? Activity) ?: CommonActivity.activity
        load()
    }

    override fun load() {
    }
}
