package com.fancyshark.wpdialer.data

import android.content.Context
import android.telephony.TelephonyManager
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

data class Region(val code: String, val name: String, val callingCode: Int) {
    val label: String get() = "$name (+$callingCode)"
}

object Countries {

    fun all(): List<Region> {
        val util = PhoneNumberUtil.getInstance()
        return util.supportedRegions
            .mapNotNull { code ->
                val name = Locale("", code).displayCountry
                if (name.isBlank()) null
                else Region(code, name, util.getCountryCodeForRegion(code))
            }
            .sortedBy { it.name.lowercase() }
    }

    // Cached: this is read per list row during composition, and the two
    // TelephonyManager getters are cross-process binder calls. SIM region
    // changes are rare enough that process lifetime staleness is fine.
    @Volatile
    private var cachedRegion: String? = null

    fun defaultRegionCode(context: Context): String {
        cachedRegion?.let { return it }
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val region = telephony?.simCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
            ?: telephony?.networkCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
            ?: Locale.getDefault().country.ifBlank { "US" }
        cachedRegion = region
        return region
    }

    /**
     * Normalizes a number to international E.164 using [regionCode] when it
     * has no explicit country prefix. Falls back to the raw input.
     */
    fun toInternational(number: String, regionCode: String): String {
        if (number.isBlank()) return number
        return runCatching {
            val util = PhoneNumberUtil.getInstance()
            val parsed = util.parse(number, regionCode)
            if (util.isValidNumber(parsed)) {
                util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
            } else number
        }.getOrDefault(number)
    }

    /**
     * The country [number] belongs to, unless that is [home] (national forms
     * parse into the home region, so it can't tell a local caller from a
     * blocked one) or the number is invalid / has no region.
     */
    fun foreignRegionOf(number: String, home: String): String? = runCatching {
        val util = PhoneNumberUtil.getInstance()
        util.getRegionCodeForNumber(util.parse(number, home))
    }.getOrNull()?.takeIf { it != "ZZ" && it != home }

    /**
     * Strict E.164 ("+9613039056") when [number] parses to a valid number
     * (national forms resolve via [regionCode]); null otherwise — unlike
     * [toInternational], never echoes the input back.
     */
    fun e164OrNull(number: String, regionCode: String): String? {
        if (number.isBlank()) return null
        return runCatching {
            val util = PhoneNumberUtil.getInstance()
            val parsed = util.parse(number, regionCode)
            if (util.isValidNumber(parsed)) {
                util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
            } else null
        }.getOrNull()
    }
}
