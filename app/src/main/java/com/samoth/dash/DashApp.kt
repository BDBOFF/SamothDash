package com.samoth.dash

import android.app.Application

/** Démarre avant tout le reste, pour noter les plantages de l'activité comme du service. */
class DashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        CrashLog.checkExits(this)
    }
}
