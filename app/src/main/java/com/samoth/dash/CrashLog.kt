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

    /**
     * Lit les arrêts enregistrés par Android depuis la dernière vérification.
     * Renvoie true si l'appli s'est arrêtée anormalement (plantage, mémoire, appli figée…).
     */
    fun checkExits(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        var abnormal = false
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
                // Le moteur web fermé parce que l'appli elle-même s'est arrêtée : conséquence, pas cause
                if (x.description?.contains("isolated not needed") == true) continue
                if (x.reason in ABNORMAL) abnormal = true
                // Les plantages Java sont déjà notés, avec plus de détails, par install()
                if (x.reason == ApplicationExitInfo.REASON_EXIT_SELF || x.reason == ApplicationExitInfo.REASON_CRASH) continue
                val mem = if (x.pss > 0) ", ${x.pss / 1024} Mo" else ""
                val desc = x.description?.take(60)?.replace("|", "/")?.let { ", $it" }.orEmpty()
                val native = if (x.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) nativeSummary(x) else ""
                prefs.logExit("$reason$mem$desc$native", at = x.timestamp)
            }
            prefs.lastExitCheck = System.currentTimeMillis()
        }
        return abnormal
    }

    private val ABNORMAL = setOf(
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
        ApplicationExitInfo.REASON_LOW_MEMORY,
        ApplicationExitInfo.REASON_SIGNALED,
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
    )

    /**
     * Android 12+ : le rapport du plantage natif (format binaire) contient le signal et les
     * bibliothèques en cause, ex. « SIGSEGV, libGLES_mali.so ». On en extrait le texte lisible.
     */
    private fun nativeSummary(x: ApplicationExitInfo): String {
        if (Build.VERSION.SDK_INT < 31) return ""
        return runCatching {
            val bytes = x.traceInputStream?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (out.size() < 3_000_000) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            } ?: return ""
            val words = ArrayList<String>()
            val sb = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 0x20..0x7E) sb.append(c.toChar())
                else { if (sb.length >= 4) words.add(sb.toString()); sb.setLength(0) }
            }
            val signal = words.firstOrNull { SIGNAL.matches(it) }
            val libs = words.asSequence()
                .mapNotNull { LIB.find(it)?.value }
                .filter { it !in GENERIC_LIBS }
                .distinct().take(3).toList()
            listOfNotNull(signal).plus(libs).joinToString(" ").let { if (it.isBlank()) "" else ", $it" }
        }.getOrDefault("")
    }

    private val SIGNAL = Regex("^SIG[A-Z]{3,6}$")
    private val LIB = Regex("[A-Za-z0-9_+.-]+\\.so")
    private val GENERIC_LIBS = setOf("libc.so", "libart.so", "libc++.so", "libbase.so", "libdl.so", "libm.so", "libutils.so", "libunwindstack.so")
}
