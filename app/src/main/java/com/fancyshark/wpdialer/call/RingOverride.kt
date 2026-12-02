package com.fancyshark.wpdialer.call

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.CallLog
import android.telecom.Call
import com.fancyshark.wpdialer.data.AppPrefs
import com.fancyshark.wpdialer.data.GroupRing
import com.fancyshark.wpdialer.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What this ring should do on top of (or instead of) the system's. */
data class RingPlan(
    /** Play this ringtone ourselves; null = the system ring is fine. */
    val play: Boolean,
    val uri: String?,
    /** Ring through Do Not Disturb (alarm audio usage). */
    val throughDnd: Boolean,
)

/**
 * Group ringtones and Do Not Disturb ring-through. Telecom already honors a
 * contact's own ringtone; for a caller without one, whose group has a
 * ringtone, we silence Telecom's ring and play the group's. When Do Not
 * Disturb would mute the call but the caller is in a ring-through group (or
 * rang within the last 3 minutes), we play the ringtone ourselves as alarm
 * audio, which DND's "alarms" exception lets through.
 */
object RingOverride {

    const val REPEAT_WINDOW_MS = 3 * 60_000L

    // ---- pure decision (unit tested) ----

    /**
     * [dndMutes]: DND is on and the ring would be silent. [alarmsAllowed]:
     * DND lets alarm audio through (not "total silence").
     */
    fun plan(
        contactRingtone: String?,
        groupRingtone: String?,
        dndMutes: Boolean,
        alarmsAllowed: Boolean,
        inRingThroughGroup: Boolean,
        repeatCaller: Boolean,
        repeatEnabled: Boolean,
    ): RingPlan {
        val through = dndMutes && alarmsAllowed &&
            (inRingThroughGroup || (repeatEnabled && repeatCaller))
        if (dndMutes) {
            return if (through) RingPlan(true, contactRingtone ?: groupRingtone, true) else RingPlan(false, null, false)
        }
        // Telecom plays a contact's own ringtone itself.
        if (contactRingtone == null && groupRingtone != null) return RingPlan(true, groupRingtone, false)
        return RingPlan(false, null, false)
    }

    // ---- playback ----

    private var ringtone: Ringtone? = null
    private var ringingCall: Call? = null

    /** Called when [call] starts ringing. Safe to call for any call. */
    suspend fun onRinging(context: Context, call: Call): Boolean {
        val app = context.applicationContext
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        if (number.isBlank()) return false
        val plan = runCatching { decide(app, number) }.getOrNull() ?: return false
        if (!plan.play) return false
        // The call may have been answered/ended while we looked things up.
        if (CallManager.stateOf(call) != Call.STATE_RINGING) return false
        start(app, call, plan)
        return plan.throughDnd
    }

    private suspend fun decide(context: Context, number: String): RingPlan {
        val contactId = Repo.contactIdFor(context, number)
        val contactRingtone = contactId?.let { Repo.contactRingtone(context, it) }
        val keys = contactId?.let { GroupRing.keysOf(context, it) }.orEmpty()
        val groupRingtone = GroupRing.ringtoneFor(
            GroupRing.order(context), GroupRing.ringtones(context), keys,
        )
        val nm = context.getSystemService(NotificationManager::class.java)
        val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        val dndMutes = filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
            filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
        val alarmsAllowed = when (filter) {
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
            NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
                nm?.notificationPolicy?.priorityCategories?.and(
                    NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS,
                ) != 0
            else -> false
        }
        // The system already rings an allowed caller (contacts/starred/repeat)
        // through priority DND — only act where it would stay silent.
        val repeatEnabled = AppPrefs.repeatRingThroughNow(context)
        val repeat = dndMutes && rangRecently(context, number)
        val starred = contactId != null && isStarred(context, contactId)
        val allowedBySystem = filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY &&
            systemAllows(nm, contactId != null, starred, repeat)
        return plan(
            contactRingtone = contactRingtone,
            groupRingtone = groupRingtone,
            dndMutes = dndMutes && !allowedBySystem,
            alarmsAllowed = alarmsAllowed,
            inRingThroughGroup = GroupRing.ringsThrough(GroupRing.through(context), keys),
            repeatCaller = repeat,
            repeatEnabled = repeatEnabled,
        )
    }

    private fun systemAllows(
        nm: NotificationManager?,
        isContact: Boolean,
        isStarred: Boolean,
        repeat: Boolean,
    ): Boolean {
        val policy = nm?.notificationPolicy ?: return false
        val cats = policy.priorityCategories
        if (repeat && cats and NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS != 0) return true
        if (cats and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS == 0) return false
        return when (policy.priorityCallSenders) {
            NotificationManager.Policy.PRIORITY_SENDERS_ANY -> true
            NotificationManager.Policy.PRIORITY_SENDERS_CONTACTS -> isContact
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED -> isStarred
            else -> false
        }
    }

    private suspend fun isStarred(context: Context, contactId: Long): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.query(
                    android.content.ContentUris.withAppendedId(
                        android.provider.ContactsContract.Contacts.CONTENT_URI, contactId,
                    ),
                    arrayOf(android.provider.ContactsContract.Contacts.STARRED),
                    null, null, null,
                )?.use { it.moveToFirst() && it.getInt(0) == 1 } ?: false
            }.getOrDefault(false)
        }

    private suspend fun rangRecently(context: Context, number: String): Boolean =
        withContext(Dispatchers.IO) {
            val key = Repo.numberKey(number)
            if (key.isBlank()) return@withContext false
            val since = System.currentTimeMillis() - REPEAT_WINDOW_MS
            runCatching {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER),
                    "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.NUMBER} LIKE ?",
                    arrayOf(since.toString(), "%$key%"),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        if (Repo.numbersMatch(c.getString(0).orEmpty(), number)) return@withContext true
                    }
                }
                false
            }.getOrDefault(false)
        }

    private fun start(context: Context, call: Call, plan: RingPlan) {
        stopAll()
        // Telecom is ringing already (outside DND): hand over.
        if (!plan.throughDnd) CallManager.silenceRinger(context)
        val uri = plan.uri?.let { Uri.parse(it) }
            ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
        val attrs = AudioAttributes.Builder()
            .setUsage(if (plan.throughDnd) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val r = runCatching {
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = attrs
                isLooping = true
                play()
            }
        }.getOrNull()
        ringtone = r
        ringingCall = call
        val mode = context.getSystemService(AudioManager::class.java)?.ringerMode
        if (plan.throughDnd || mode == AudioManager.RINGER_MODE_NORMAL || mode == AudioManager.RINGER_MODE_VIBRATE) {
            vibrate(context, attrs)
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate(context: Context, attrs: AudioAttributes) {
        runCatching {
            context.getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0), attrs,
            )
        }
        vibrating = context.applicationContext
    }

    private var vibrating: Context? = null

    /** Stops our ring if it belongs to [call] (or to nothing any more). */
    fun onCallEnded(call: Call) {
        if (ringingCall === call) stopAll()
    }

    fun stopAll() {
        runCatching { ringtone?.stop() }
        ringtone = null
        ringingCall = null
        vibrating?.let { runCatching { it.getSystemService(Vibrator::class.java)?.cancel() } }
        vibrating = null
    }
}
