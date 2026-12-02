package com.fancyshark.wpdialer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** App-level user preferences beyond accent/font/haptics. */
object AppPrefs {

    // A control char can't be typed or pasted from normal text, so entries
    // can never synthesize a separator at a join boundary (the old "|;|"
    // could: "a|;" + "|b" round-tripped as corrupt entries).
    private const val SEPARATOR = "\u0001"
    private const val LEGACY_SEPARATOR = "|;|"

    private fun decodeList(flat: String?): List<String>? = flat
        ?.let { s ->
            if (s.contains(SEPARATOR)) s.split(SEPARATOR) else s.split(LEGACY_SEPARATOR)
        }
        ?.filter { it.isNotBlank() }
        ?.takeIf { it.isNotEmpty() }

    val DEFAULT_REJECT_MESSAGES = listOf(
        "I'll call you back.",
        "Can't talk right now — text me.",
        "I'm on my way.",
    )

    private val _rejectMessages = MutableStateFlow(DEFAULT_REJECT_MESSAGES)
    val rejectMessages: StateFlow<List<String>> = _rejectMessages

    private val _globalSim = MutableStateFlow<String?>(null)
    val globalSim: StateFlow<String?> = _globalSim

    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    const val THEME_SYSTEM = "system"
    private val THEME_MODES = setOf(THEME_DARK, THEME_LIGHT, THEME_SYSTEM)

    /** dark / light / follow the system night mode. */
    private val _themeMode = MutableStateFlow(THEME_DARK)
    val themeMode: StateFlow<String> = _themeMode

    // Call screening (all default off): see call/ScreeningPolicy.
    private val _screenHidden = MutableStateFlow(false)
    val screenHidden: StateFlow<Boolean> = _screenHidden
    private val _screenUnknown = MutableStateFlow(false)
    val screenUnknown: StateFlow<Boolean> = _screenUnknown
    private val _screenSpoofed = MutableStateFlow(false)
    val screenSpoofed: StateFlow<Boolean> = _screenSpoofed

    /** ISO region codes whose callers the screening service rejects. */
    private val _blockedRegions = MutableStateFlow<Set<String>>(emptySet())
    val blockedRegions: StateFlow<Set<String>> = _blockedRegions

    private val _tilt = MutableStateFlow(true)
    val tilt: StateFlow<Boolean> = _tilt

    /** true = "2 hours ago" style; false = WP "Sat 01:06" style. */
    private val _relativeTimes = MutableStateFlow(false)
    val relativeTimes: StateFlow<Boolean> = _relativeTimes

    /** One-handed: history and search results anchor to the bottom, within thumb reach. */
    private val _oneHandedLists = MutableStateFlow(false)
    val oneHandedLists: StateFlow<Boolean> = _oneHandedLists

    /** One-handed: swipe down on the app bar slides the screen down (WP10M-style). */
    private val _reachGesture = MutableStateFlow(false)
    val reachGesture: StateFlow<Boolean> = _reachGesture

    /** History shows only missed calls; kept across launches (QOL). */
    private val _missedOnly = MutableStateFlow(false)
    val missedOnly: StateFlow<Boolean> = _missedOnly

    /** Daily 09:00 notification for contacts' birthdays (default off). */
    private val _birthdayReminders = MutableStateFlow(false)
    val birthdayReminders: StateFlow<Boolean> = _birthdayReminders

    /** Short double buzz when the far end answers an outgoing call (default off). */
    // Lock-screen answer by dragging the tile up (pocket-answer safety).
    private val _swipeToAnswer = MutableStateFlow(false)
    val swipeToAnswer: StateFlow<Boolean> = _swipeToAnswer

    // A caller who rang within the last 3 minutes rings through Do Not Disturb.
    private val _repeatRingThrough = MutableStateFlow(false)
    val repeatRingThrough: StateFlow<Boolean> = _repeatRingThrough

    private val _vibrateOnAnswer = MutableStateFlow(false)
    val vibrateOnAnswer: StateFlow<Boolean> = _vibrateOnAnswer

    /** Home-screen live tiles flip between faces (WP "peek"). */
    private val _animateTiles = MutableStateFlow(true)
    val animateTiles: StateFlow<Boolean> = _animateTiles

    /** Live tiles paint the accent semi-transparent (WP8.1 see-through Start). */
    private val _transparentTiles = MutableStateFlow(false)
    val transparentTiles: StateFlow<Boolean> = _transparentTiles

    /** First-run wizard completed (or grandfathered by an existing install). */
    private val _setupDone = MutableStateFlow(false)
    val setupDone: StateFlow<Boolean> = _setupDone

    /** The wizard has been shown at least once — distinguishes a pre-wizard
     *  install (grandfather it) from a user killed mid-wizard (resume it). */
    @Volatile
    var wizardSeen = false
        private set

    private val _speedDialNumbers = MutableStateFlow<List<String>>(emptyList())
    val speedDialNumbers: StateFlow<List<String>> = _speedDialNumbers

    /** Duplicate groups the user marked "not duplicates" (DuplicateFinder signatures). */
    private val _dupDismissed = MutableStateFlow<Set<String>>(emptySet())
    val dupDismissed: StateFlow<Set<String>> = _dupDismissed

    const val KEY_DUP_DISMISSED = "dup_dismissed"

    private fun prefs(context: Context) =
        context.getSharedPreferences("wp", Context.MODE_PRIVATE)

    // A wrong-typed stored value (hand-edited backup, older build) makes the
    // typed getters throw ClassCastException — fall back to the default
    // instead of crashing on every launch.
    private fun android.content.SharedPreferences.bool(key: String, def: Boolean): Boolean =
        runCatching { getBoolean(key, def) }.getOrDefault(def)

    private fun android.content.SharedPreferences.str(key: String): String? =
        runCatching { getString(key, null) }.getOrNull()

    fun init(context: Context) {
        val p = prefs(context)
        _rejectMessages.value = decodeList(p.str("reject_msgs"))
            ?: DEFAULT_REJECT_MESSAGES
        _globalSim.value = p.str("sim_global")
        _themeMode.value = themeModeFrom(
            p.str("theme_mode"),
            if (p.contains("theme_light")) p.bool("theme_light", false) else null,
        )
        _screenHidden.value = p.bool(KEY_SCREEN_HIDDEN, false)
        _screenUnknown.value = p.bool(KEY_SCREEN_UNKNOWN, false)
        _screenSpoofed.value = p.bool(KEY_SCREEN_SPOOFED, false)
        _blockedRegions.value = decodeRegions(p.str(KEY_BLOCKED_REGIONS))
        _tilt.value = p.bool("tilt", true)
        _relativeTimes.value = p.bool("relative_times", false)
        _oneHandedLists.value = p.bool("one_handed_lists", false)
        _reachGesture.value = p.bool("reach_gesture", false)
        _missedOnly.value = p.bool(KEY_MISSED_ONLY, false)
        _vibrateOnAnswer.value = p.bool(KEY_VIBRATE_ANSWER, false)
        _swipeToAnswer.value = p.bool(KEY_SWIPE_ANSWER, false)
        _repeatRingThrough.value = p.bool(KEY_REPEAT_RING, false)
        _birthdayReminders.value = p.bool(KEY_BIRTHDAYS, false)
        _animateTiles.value = p.bool(KEY_TILES_ANIMATE, true)
        _transparentTiles.value = p.bool(KEY_TILES_TRANSPARENT, false)
        _setupDone.value = p.bool("setup_done", false)
        wizardSeen = p.bool("wizard_seen", false)
        _speedDialNumbers.value = decodeList(p.str("speed_dial")) ?: emptyList()
        _dupDismissed.value = p.str(KEY_DUP_DISMISSED)
            ?.split(SEPARATOR)?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    fun dismissDuplicate(context: Context, signature: String) {
        if (signature.isBlank()) return
        setDupDismissed(context, _dupDismissed.value + signature.replace(SEPARATOR, " "))
    }

    fun clearDismissedDuplicates(context: Context) = setDupDismissed(context, emptySet())

    private fun setDupDismissed(context: Context, set: Set<String>) {
        _dupDismissed.value = set
        prefs(context).edit().apply {
            if (set.isEmpty()) remove(KEY_DUP_DISMISSED)
            else putString(KEY_DUP_DISMISSED, set.joinToString(SEPARATOR))
        }.apply()
    }

    fun setRelativeTimes(context: Context, on: Boolean) {
        _relativeTimes.value = on
        prefs(context).edit().putBoolean("relative_times", on).apply()
    }

    fun setOneHandedLists(context: Context, on: Boolean) {
        _oneHandedLists.value = on
        prefs(context).edit().putBoolean("one_handed_lists", on).apply()
    }

    fun setReachGesture(context: Context, on: Boolean) {
        _reachGesture.value = on
        prefs(context).edit().putBoolean("reach_gesture", on).apply()
    }

    const val KEY_MISSED_ONLY = "history_missed_only"
    const val KEY_VIBRATE_ANSWER = "vibrate_on_answer"
    const val KEY_BIRTHDAYS = "birthday_reminders"

    fun setBirthdayReminders(context: Context, on: Boolean) {
        _birthdayReminders.value = on
        prefs(context).edit().putBoolean(KEY_BIRTHDAYS, on).commit()
        if (on) {
            Birthdays.ensureArmed(context)
        } else {
            Birthdays.disarm(context)
            Birthdays.cancelAll(context)
        }
    }

    /** Fresh read for the alarm receiver, where [init] may not have run. */
    fun birthdayRemindersNow(context: Context): Boolean =
        prefs(context).bool(KEY_BIRTHDAYS, false)

    const val KEY_SWIPE_ANSWER = "swipe_to_answer"
    const val KEY_REPEAT_RING = "repeat_ring_through"

    fun setSwipeToAnswer(context: Context, on: Boolean) {
        _swipeToAnswer.value = on
        prefs(context).edit().putBoolean(KEY_SWIPE_ANSWER, on).apply()
    }

    fun setRepeatRingThrough(context: Context, on: Boolean) {
        _repeatRingThrough.value = on
        prefs(context).edit().putBoolean(KEY_REPEAT_RING, on).apply()
    }

    /** Fresh reads for the incoming-call UI/service, where [init] may not have run. */
    fun swipeToAnswerNow(context: Context): Boolean = prefs(context).bool(KEY_SWIPE_ANSWER, false)
    fun repeatRingThroughNow(context: Context): Boolean = prefs(context).bool(KEY_REPEAT_RING, false)

    fun setVibrateOnAnswer(context: Context, on: Boolean) {
        _vibrateOnAnswer.value = on
        prefs(context).edit().putBoolean(KEY_VIBRATE_ANSWER, on).apply()
    }

    /** Fresh read for the in-call service, where [init] may not have run. */
    fun vibrateOnAnswerNow(context: Context): Boolean =
        prefs(context).bool(KEY_VIBRATE_ANSWER, false)

    fun setMissedOnly(context: Context, on: Boolean) {
        _missedOnly.value = on
        prefs(context).edit().putBoolean(KEY_MISSED_ONLY, on).apply()
    }

    const val KEY_TILES_ANIMATE = "tiles_animate"
    const val KEY_TILES_TRANSPARENT = "tiles_transparent"

    fun setAnimateTiles(context: Context, on: Boolean) {
        _animateTiles.value = on
        prefs(context).edit().putBoolean(KEY_TILES_ANIMATE, on).apply()
        com.fancyshark.wpdialer.widget.TileWidget.updateAll(context)
    }

    fun setTransparentTiles(context: Context, on: Boolean) {
        _transparentTiles.value = on
        prefs(context).edit().putBoolean(KEY_TILES_TRANSPARENT, on).apply()
        com.fancyshark.wpdialer.widget.TileWidget.updateAll(context)
    }

    /**
     * Fresh read for the widget providers, which run in receiver processes
     * where [init] may never have happened.
     */
    fun tileStyle(context: Context): TileStyle {
        val p = prefs(context)
        return TileStyle(
            animate = p.bool(KEY_TILES_ANIMATE, true),
            transparent = p.bool(KEY_TILES_TRANSPARENT, false),
        )
    }

    fun setSetupDone(context: Context, done: Boolean) {
        _setupDone.value = done
        prefs(context).edit().putBoolean("setup_done", done).apply()
    }

    fun markWizardSeen(context: Context) {
        if (wizardSeen) return
        wizardSeen = true
        prefs(context).edit().putBoolean("wizard_seen", true).apply()
    }

    fun addSpeedDial(context: Context, number: String) {
        if (number.isBlank() || number in _speedDialNumbers.value) return
        setSpeedDial(context, _speedDialNumbers.value + number)
    }

    fun removeSpeedDial(context: Context, number: String) {
        setSpeedDial(context, _speedDialNumbers.value - number)
    }

    private fun setSpeedDial(context: Context, numbers: List<String>) {
        // Same separator sanitation as reject messages — a pasted entry
        // containing the separator would round-trip as corrupt entries.
        val cleaned = numbers.map { it.replace(SEPARATOR, " ") }.filter { it.isNotBlank() }
        _speedDialNumbers.value = cleaned
        prefs(context).edit().putString("speed_dial", cleaned.joinToString(SEPARATOR)).apply()
    }

    fun setRejectMessages(context: Context, messages: List<String>) {
        val cleaned = messages.map { it.replace(SEPARATOR, " ") }.filter { it.isNotBlank() }
        _rejectMessages.value = cleaned
        prefs(context).edit()
            .putString("reject_msgs", cleaned.joinToString(SEPARATOR)).apply()
    }

    fun setGlobalSim(context: Context, flat: String?) {
        _globalSim.value = flat
        prefs(context).edit().apply {
            if (flat == null) remove("sim_global") else putString("sim_global", flat)
        }.apply()
    }

    /**
     * The stored mode; pre-1.2 installs only have the theme_light boolean,
     * which stays the fallback so their choice carries over untouched.
     */
    internal fun themeModeFrom(stored: String?, legacyLight: Boolean?): String = when {
        stored in THEME_MODES -> stored!!
        legacyLight == true -> THEME_LIGHT
        else -> THEME_DARK
    }

    /** Whether the Metro light palette applies for [mode]. */
    fun resolveLight(mode: String, systemDark: Boolean): Boolean = when (mode) {
        THEME_LIGHT -> true
        THEME_SYSTEM -> !systemDark
        else -> false
    }

    /** [resolveLight] against [context]'s current configuration (activity onCreate). */
    fun isLight(context: Context): Boolean {
        val night = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return resolveLight(
            themeMode.value, night == android.content.res.Configuration.UI_MODE_NIGHT_YES,
        )
    }

    fun setThemeMode(context: Context, mode: String) {
        if (mode !in THEME_MODES) return
        _themeMode.value = mode
        // theme_light is still written so a downgrade keeps a sane choice.
        prefs(context).edit()
            .putString("theme_mode", mode)
            .putBoolean("theme_light", mode == THEME_LIGHT)
            .apply()
    }

    const val KEY_SCREEN_HIDDEN = "screen_hidden"
    const val KEY_SCREEN_UNKNOWN = "screen_unknown"
    const val KEY_SCREEN_SPOOFED = "screen_spoofed"
    const val KEY_BLOCKED_REGIONS = "blocked_regions"

    private fun decodeRegions(flat: String?): Set<String> =
        flat?.split(SEPARATOR)?.map { it.trim().uppercase() }?.filter { it.length == 2 }?.toSet()
            ?: emptySet()

    fun addBlockedRegion(context: Context, code: String) =
        setBlockedRegions(context, _blockedRegions.value + code.uppercase())

    fun removeBlockedRegion(context: Context, code: String) =
        setBlockedRegions(context, _blockedRegions.value - code.uppercase())

    private fun setBlockedRegions(context: Context, set: Set<String>) {
        _blockedRegions.value = set
        prefs(context).edit().apply {
            if (set.isEmpty()) remove(KEY_BLOCKED_REGIONS)
            else putString(KEY_BLOCKED_REGIONS, set.sorted().joinToString(SEPARATOR))
        }.apply()
    }

    fun setScreenHidden(context: Context, on: Boolean) {
        _screenHidden.value = on
        prefs(context).edit().putBoolean(KEY_SCREEN_HIDDEN, on).apply()
    }

    fun setScreenUnknown(context: Context, on: Boolean) {
        _screenUnknown.value = on
        prefs(context).edit().putBoolean(KEY_SCREEN_UNKNOWN, on).apply()
    }

    fun setScreenSpoofed(context: Context, on: Boolean) {
        _screenSpoofed.value = on
        prefs(context).edit().putBoolean(KEY_SCREEN_SPOOFED, on).apply()
    }

    /** Fresh read for the screening service (may run in a cold process). */
    fun screeningSettings(context: Context): com.fancyshark.wpdialer.call.ScreeningSettings {
        val p = prefs(context)
        return com.fancyshark.wpdialer.call.ScreeningSettings(
            blockHidden = p.bool(KEY_SCREEN_HIDDEN, false),
            silenceUnknown = p.bool(KEY_SCREEN_UNKNOWN, false),
            blockSpoofed = p.bool(KEY_SCREEN_SPOOFED, false),
            blockedRegions = decodeRegions(p.str(KEY_BLOCKED_REGIONS)),
        )
    }

    fun setTilt(context: Context, on: Boolean) {
        _tilt.value = on
        prefs(context).edit().putBoolean("tilt", on).apply()
    }
}

/** Live-tile look, read fresh by the widget providers. */
data class TileStyle(val animate: Boolean, val transparent: Boolean)
