package com.samoth.dash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/**
 * Note pourquoi l'appli s'est arrêtée : plantage (avec l'endroit du code) et, sur Android 11+,
 * la raison donnée par Android (manque de mémoire, appli figée, arrêt forcé…).
 * Le résultat s'affiche dans les réglages et part dans Home Assistant (capteur « Dernier arrêt »).
 */
object CrashLog {
    fun install(context: Context) {
        val prefs = Prefs(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val where = e.stackTrace.firstOrNull { it.className.startsWith("com.samoth.dash") }
                    ?: e.stackTrace.firstOrNull()
                val place = where?.let { " (${it.fileName}:${it.lineNumber})" }.orEmpty()
                prefs.logExit("plantage ${e.javaClass.simpleName}: ${e.message?.take(80)?.replace("|", "/") ?: ""}$place [${t.name}]", now = true)
            }
            previous?.uncaughtException(t, e)
        }
    }

    /** Lit les arrêts enregistrés par Android depuis la dernière vérification. */
    fun checkExits(context: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching {
            val prefs = Prefs(context)
            val am = context.getSystemService(ActivityManager::class.java)
            val since = prefs.lastExitCheck
            val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
                .filter { it.timestamp > since }
                .sortedBy { it.timestamp }
            for (x in exits) {
                val reason = when (x.reason) {
                    ApplicationExitInfo.REASON_CRASH -> "plantage"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "plantage natif"
                    ApplicationExitInfo.REASON_ANR -> "appli figée (ANR)"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "manque de mémoire"
                    ApplicationExitInfo.REASON_SIGNALED -> "fermée par Android"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "trop de ressources"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "arrêt forcé"
                    ApplicationExitInfo.REASON_USER_STOPPED -> "arrêtée par l'utilisateur"
                    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "moteur web disparu"
                    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "autorisation changée"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "arrêt normal"
                    else -> "autre (${x.reason})"
                }
                // Les plantages Java sont déjà notés, avec plus de détails, par install()
                if (x.reason == ApplicationExitInfo.REASON_EXIT_SELF || x.reason == ApplicationExitInfo.REASON_CRASH) continue
                val mem = if (x.pss > 0) ", ${x.pss / 1024} Mo" else ""
                val desc = x.description?.take(60)?.replace("|", "/")?.let { ", $it" }.orEmpty()
                prefs.logExit("$reason$mem$desc", at = x.timestamp)
            }
            prefs.lastExitCheck = System.currentTimeMillis()
        }
    }
}
