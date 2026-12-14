package com.lagradost.cloudstream3

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
            AcraApplication.context = act.applicationContext
        }
    }

    fun showToast(message: String?, duration: Int? = Toast.LENGTH_SHORT) {
        showToast(activity, message, duration)
    }

    fun showToast(act: Activity?, message: String?, duration: Int? = Toast.LENGTH_SHORT) {
        if (message.isNullOrBlank()) return
        val ctx = act ?: AcraApplication.context ?: return
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(ctx, message, duration ?: Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {
            }
        }
    }

    fun showToast(message: Int, duration: Int? = Toast.LENGTH_SHORT) {
        val ctx = activity ?: AcraApplication.context ?: return
        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(ctx, message, duration ?: Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {
            }
        }
    }
}
