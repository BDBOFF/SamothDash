package com.samoth.dash

import android.app.Application

/** Démarre avant tout le reste, pour noter les plantages de l'activité comme du service. */
class DashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        relaunch = CrashLog.checkExits(this)
    }

    companion object {
        /** Vrai si l'appli vient de redémarrer après un arrêt anormal : le service rouvre le tableau de bord. */
        @Volatile
        var relaunch = false
    }
}
