package com.fancyshark.wpdialer.call

import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager

/** The three call-screening toggles from Settings (all default off). */
data class ScreeningSettings(
    val blockHidden: Boolean = false,
    val silenceUnknown: Boolean = false,
    val blockSpoofed: Boolean = false,
    /** ISO region codes whose callers are rejected (saved contacts still ring). */
    val blockedRegions: Set<String> = emptySet(),
) {
    val any: Boolean get() = blockHidden || silenceUnknown || blockSpoofed || blockedRegions.isNotEmpty()
}

enum class ScreeningVerdict { ALLOW, SILENCE, REJECT }

/**
 * Pure screening decision, kept free of Telecom objects so it can be unit
 * tested. Every doubt resolves to ALLOW: a dialer that drops a real call
 * because a lookup hiccuped is far worse than one that lets spam ring.
 */
object ScreeningPolicy {

    /** Withheld caller ID: no number, or the network marked it private/unknown. */
    fun isHidden(number: String?, presentation: Int): Boolean =
        number.isNullOrBlank() ||
            presentation == TelecomManager.PRESENTATION_RESTRICTED ||
            presentation == TelecomManager.PRESENTATION_UNKNOWN

    /**
     * [isKnown] is only consulted when "silence unknown" is on or the caller
     * is from a blocked [region] (it costs a provider query); it returns null
     * when the lookup failed or timed out, which allows the call to ring
     * normally. [region] is the caller's foreign region, resolved by the
     * caller of this function (never the user's own country).
     */
    fun decide(
        settings: ScreeningSettings,
        direction: Int,
        number: String?,
        presentation: Int,
        verificationStatus: Int,
        region: String? = null,
        isKnown: () -> Boolean?,
    ): ScreeningVerdict {
        // Outgoing (and unknown-direction) calls are never screened.
        if (direction != Call.Details.DIRECTION_INCOMING || !settings.any) {
            return ScreeningVerdict.ALLOW
        }
        val hidden = isHidden(number, presentation)
        // Asked at most once, and only when a rule needs it.
        val known: Boolean? by lazy(LazyThreadSafetyMode.NONE) { runCatching(isKnown).getOrNull() }
        if (settings.blockHidden && hidden) return ScreeningVerdict.REJECT
        if (settings.blockSpoofed &&
            verificationStatus == Connection.VERIFICATION_STATUS_FAILED
        ) {
            return ScreeningVerdict.REJECT
        }
        // A blocked country rejects only callers KNOWN not to be saved
        // contacts: a friend abroad still rings, and a failed lookup allows.
        if (region != null && region in settings.blockedRegions && !hidden && known == false) {
            return ScreeningVerdict.REJECT
        }
        if (settings.silenceUnknown) {
            // A withheld number can't be in the contacts — no lookup needed.
            if (hidden) return ScreeningVerdict.SILENCE
            return when (known) {
                false -> ScreeningVerdict.SILENCE
                else -> ScreeningVerdict.ALLOW
            }
        }
        return ScreeningVerdict.ALLOW
    }
}
