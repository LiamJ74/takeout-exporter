package com.liam.takeout.app.settings

import android.content.Context

/**
 * Tiny persistent record for the home dashboard: when the last transfer finished, how many photos it
 * moved, and the running total of bytes moved off the phone ("espace économisé"). SharedPreferences —
 * no secrets, so no Keystore needed (rule 4).
 */
class History(context: Context) {
    private val p = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    val lastAt: Long get() = p.getLong("last_at", 0)        // epoch ms, 0 = never
    val lastPhotos: Int get() = p.getInt("last_photos", 0)
    val spaceSavedBytes: Long get() = p.getLong("saved_bytes", 0)

    /** Call once when a transfer completes. [bytes] is the export size moved to the destinations. */
    fun recordTransfer(photos: Int, bytes: Long) = p.edit()
        .putLong("last_at", System.currentTimeMillis())
        .putInt("last_photos", photos)
        .putLong("saved_bytes", spaceSavedBytes + bytes)
        .apply()
}
