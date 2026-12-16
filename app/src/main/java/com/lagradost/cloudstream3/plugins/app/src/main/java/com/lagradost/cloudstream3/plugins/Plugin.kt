package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.content.res.Resources
import com.lagradost.api.setContext
import com.lagradost.cloudstream3.CloudStreamApp

abstract class Plugin : BasePlugin() {
    open fun load(context: Context) {
        CloudStreamApp.context = context.applicationContext
        setContext(context.applicationContext)
        load()
    }

    var resources: Resources? = null
    var openSettings: ((context: Context) -> Unit)? = null
}
