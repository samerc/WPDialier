package com.fancyshark.wpdialer.data

import android.content.Context

/**
 * Per-group ringing settings: a group ringtone and "ring through Do Not
 * Disturb", plus the user's own priority order for when a caller sits in
 * several groups (the first group in that order that has a ringtone wins).
 *
 * Groups are identified by [Groups.keyOf] (lowercased title), the same key
 * that merges same-named groups across accounts. Stored in the "wp" prefs
 * file (so the settings backup carries them) and always read fresh — the
 * call service may run without any init.
 */
object GroupRing {

    const val KEY_RINGTONES = "group_ringtones"
    const val KEY_THROUGH = "group_ring_through"
    const val KEY_ORDER = "group_order"

    private const val ITEM_SEP = "\u0001"
    private const val FIELD_SEP = "\u0002"

    // ---- pure helpers (unit tested) ----

    internal fun encodeList(list: Collection<String>): String =
        list.filter { it.isNotBlank() }.joinToString(ITEM_SEP) { it.replace(ITEM_SEP, " ") }

    internal fun decodeList(flat: String?): List<String> =
        flat.orEmpty().split(ITEM_SEP).filter { it.isNotBlank() }

    internal fun encodeMap(map: Map<String, String>): String =
        map.entries.joinToString(ITEM_SEP) { "${it.key.replace(FIELD_SEP, " ")}$FIELD_SEP${it.value}" }

    internal fun decodeMap(flat: String?): Map<String, String> =
        decodeList(flat).mapNotNull { entry ->
            val parts = entry.split(FIELD_SEP, limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()

    /** [keys] in the user's [order]; groups not in the order follow, alphabetically. */
    fun ranked(order: List<String>, keys: Collection<String>): List<String> =
        keys.distinct().sortedWith(
            compareBy<String>({ k -> order.indexOf(k).let { if (it < 0) Int.MAX_VALUE else it } }, { it }),
        )

    /** The ringtone of the highest-ranked group in [memberKeys] that has one. */
    fun ringtoneFor(order: List<String>, ringtones: Map<String, String>, memberKeys: Collection<String>): String? =
        ranked(order, memberKeys).firstNotNullOfOrNull { ringtones[it] }

    fun ringsThrough(through: Set<String>, memberKeys: Collection<String>): Boolean =
        memberKeys.any { it in through }

    /**
     * The full order after moving [key] by [delta] (-1 up, +1 down) within
     * the currently displayed [displayed] keys. Out-of-range moves keep it.
     */
    fun moved(order: List<String>, displayed: List<String>, key: String, delta: Int): List<String> {
        val current = ranked(order, displayed).toMutableList()
        val from = current.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in current.indices) return current
        current.removeAt(from)
        current.add(to, key)
        return current
    }

    // ---- storage ----

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("wp", Context.MODE_PRIVATE)

    private fun read(context: Context, key: String): String? =
        runCatching { prefs(context).getString(key, null) }.getOrNull()

    private fun write(context: Context, key: String, flat: String) {
        prefs(context).edit().apply { if (flat.isEmpty()) remove(key) else putString(key, flat) }.apply()
    }

    fun ringtones(context: Context): Map<String, String> = decodeMap(read(context, KEY_RINGTONES))
    fun through(context: Context): Set<String> = decodeList(read(context, KEY_THROUGH)).toSet()
    fun order(context: Context): List<String> = decodeList(read(context, KEY_ORDER))

    fun setRingtone(context: Context, key: String, uri: String?) {
        val map = ringtones(context).toMutableMap()
        if (uri.isNullOrBlank()) map.remove(key) else map[key] = uri
        write(context, KEY_RINGTONES, encodeMap(map))
    }

    fun setThrough(context: Context, key: String, on: Boolean) {
        val set = through(context).toMutableSet()
        if (on) set.add(key) else set.remove(key)
        write(context, KEY_THROUGH, encodeList(set))
    }

    fun saveOrder(context: Context, order: List<String>) = write(context, KEY_ORDER, encodeList(order))

    /** A group was renamed: its settings follow it. */
    fun renamed(context: Context, oldKey: String, newKey: String) {
        if (oldKey == newKey) return
        ringtones(context)[oldKey]?.let { setRingtone(context, newKey, it) }
        if (oldKey in through(context)) setThrough(context, newKey, true)
        saveOrder(context, order(context).map { if (it == oldKey) newKey else it })
        removed(context, oldKey)
    }

    /** A group was deleted: forget its settings. */
    fun removed(context: Context, key: String) {
        setRingtone(context, key, null)
        setThrough(context, key, false)
        saveOrder(context, order(context).filterNot { it == key })
    }

    /** Group keys the contact [contactId] belongs to. */
    suspend fun keysOf(context: Context, contactId: Long): List<String> =
        Groups.load(context).filter { contactId in it.members }.map { it.key }
}
