package com.linbox.apps.browser

import android.app.Activity
import android.content.Context

/** Connects browser-site permission prompts to the hosting Activity's Android permission flow. */
object BrowserActivityPermissionBridge {
    private const val REQUEST_CODE = 8431

    @JvmStatic fun install(activity: Activity) {
        BrowserPermissionBus.launchSystem = { permissions ->
            activity.requestPermissions(permissions, REQUEST_CODE)
        }
    }

    @JvmStatic fun onRequestPermissionsResult(context: Context, requestCode: Int) {
        if (requestCode == REQUEST_CODE) BrowserPermissionBus.onSystemResult(context)
    }
}
