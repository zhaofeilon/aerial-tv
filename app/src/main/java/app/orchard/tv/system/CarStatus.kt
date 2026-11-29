package app.orchard.tv.system

import android.content.Context
import android.provider.Settings

/**
 * The car's health and service numbers, as the head unit's own "健康/能耗" panel shows them.
 *
 * That panel (`com.rightware.kanzi.c11smartcontrl`) computes the rest of its page itself — the
 * trip averages live in its own database — but it mirrors three things into Settings.Global
 * where anyone can read them: `C11CarFault` (0 when the car reports nothing wrong; `C11NapTireFault`
 * and `C11AdasCarFault` sit beside it for tyres and driver aids), and `maintainData`,
 * "date|km" for when the next service is due (on this car "2027-03-22|24635").
 *
 * Read-only, and nothing here writes: the panel is the one that keeps them up to date.
 */
object CarStatus {
    private const val KEY_HEALTH = "C11CarFault"
    private const val KEY_TYRE = "C11NapTireFault"
    private const val KEY_ADAS = "C11AdasCarFault"
    private const val KEY_MAINTAIN = "maintainData"

    /** What one read found: whether the car reports anything wrong, and the next service. */
    data class Reading(
        val healthy: Boolean? = null,
        val maintainDate: String? = null,
        val maintainKm: Int? = null,
    ) {
        val any: Boolean get() = healthy != null || maintainDate != null
    }

    fun read(context: Context): Reading {
        val resolver = context.contentResolver
        val health = runCatching { Settings.Global.getInt(resolver, KEY_HEALTH) }.getOrNull()
        val tyre = runCatching { Settings.Global.getInt(resolver, KEY_TYRE) }.getOrNull()
        val adas = runCatching { Settings.Global.getInt(resolver, KEY_ADAS) }.getOrNull()
        val healthy = when {
            health == null && tyre == null && adas == null -> null
            else -> listOfNotNull(health, tyre, adas).all { it == 0 }
        }
        val maintain = runCatching { Settings.Global.getString(resolver, KEY_MAINTAIN) }.getOrNull()
        val parts = maintain?.split('|')?.map { it.trim() }.orEmpty()
        return Reading(
            healthy = healthy,
            maintainDate = parts.getOrNull(0)?.takeIf { it.isNotEmpty() && it != "null" },
            maintainKm = parts.getOrNull(1)?.toIntOrNull(),
        )
    }
}
