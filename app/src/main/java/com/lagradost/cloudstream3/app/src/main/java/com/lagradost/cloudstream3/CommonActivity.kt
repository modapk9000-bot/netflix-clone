package com.lagradost.cloudstream3

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.lagradost.api.setContext
import java.lang.ref.WeakReference

object CommonActivity {
    private var activityRef: WeakReference<Activity>? = null

    var activity: Activity?
        get() = activityRef?.get()
        set(value) {
            activityRef = if (value != null) WeakReference(value) else null
        }

    fun init(act: Activity?) {
        if (act != null) {
            activityRef = WeakReference(act)
            MainActivity.activity = WeakReference(act)
            CloudStreamApp.context = act.applicationContext
            setContext(act.applicationContext)
        }
    }

    fun showToast(message: String?, duration: Int? = Toast.LENGTH_SHORT) {
        showToast(activity, message, duration)
    }

    fun showToast(act: Activity?, message: String?, duration: Int? = Toast.LENGTH_SHORT) {
        if (message.isNullOrBlank()) return
        val ctx = act ?: CloudStreamApp.context ?: return
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(ctx, message, duration ?: Toast.LENGTH_SHORT).show() }
        }
    }

    fun showToast(message: Int, duration: Int? = Toast.LENGTH_SHORT) {
        val ctx = activity ?: CloudStreamApp.context ?: return
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(ctx, message, duration ?: Toast.LENGTH_SHORT).show() }
        }
    }
}
