package com.pisces312.todogit.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pisces312.todogit.location.RegisterGeofencesWork
import timber.log.Timber

class MyPackageReplacedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Timber.d("Package replaced, re-registering geofences")
        RegisterGeofencesWork.enqueue(context)
    }
}
