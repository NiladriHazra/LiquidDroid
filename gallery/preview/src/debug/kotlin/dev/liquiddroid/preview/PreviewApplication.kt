package dev.liquiddroid.preview

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** The disposable emulator viewer is wired exclusively by the debug manifest. */
class PreviewApplication : Application(), Application.ActivityLifecycleCallbacks {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity !is PreviewActivity) return
        PreviewBridge.attach(activity, activity.intent)
        activity.addOnNewIntentListener { intent -> PreviewBridge.attach(activity, intent) }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (activity is PreviewActivity) PreviewBridge.detach(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
