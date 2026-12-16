package com.lagradost.cloudstream3

import android.app.Activity
import com.lagradost.cloudstream3.utils.Event
import java.lang.ref.WeakReference

class MainActivity {
    companion object {
        val afterPluginsLoadedEvent = Event<Boolean>()
        val afterRepositoryLoadedEvent = Event<Boolean>()
        val reloadHomeEvent = Event<Boolean>()
        val bookmarksUpdatedEvent = Event<Boolean>()
        var activity: WeakReference<Activity>? = null
    }
}
