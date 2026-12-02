package com.fancyshark.wpdialer.data

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Calendar
import java.util.TimeZone

/** A contact whose birthday is today. [years] = the age turned, when the year is known. */
data class BirthdayPerson(
    val contactId: Long,
    val lookupKey: String?,
    val name: String,
    val years: Int?,
    val number: String?,
)

/**
 * Birthday notifications (Settings toggle, off by default): one daily
 * inexact alarm at 09:00 looks through the contacts' birthday dates and
 * posts a notification per person born that day, with call / text actions.
 *
 * The alarm is re-armed on every app start, after boot and after each fire;
 * a stored "last notified" date makes the check idempotent, so a reboot at
 * 09:05, a phone that was off at 09:00, or repeated arming can neither
 * double-post nor skip the day. The date is bookkeeping only — it is in the
 * settings backup's skip list.
 */
object Birthdays {

    const val HOUR = 9
    const val ACTION_FIRE = "com.fancyshark.wpdialer.BIRTHDAY_FIRE"
    internal const val KEY_LAST = "birthday_last_notified"
    private const val REQUEST_CODE = 9001

    // ---- pure helpers (unit tested) ----

    /** True when the provider date [rawDate] ("1990-03-04", "--03-04") falls on [today]. Feb 29 is Feb 28 in common years. */
    fun isBirthdayOn(rawDate: String, today: LocalDate): Boolean {
        val (_, month, day) = ProfileFacts.parseDate(rawDate) ?: return false
        return ProfileFacts.occurrence(today.year, month, day) == today
    }

    /** The age turned on [today], when [rawDate] carries a birth year. */
    fun ageOn(rawDate: String, today: LocalDate): Int? =
        ProfileFacts.parseDate(rawDate)?.first?.let { today.year - it }?.takeIf { it > 0 }

    private fun at9(now: Long, zone: TimeZone, plusDays: Int): Long =
        Calendar.getInstance(zone).run {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, plusDays)
            set(Calendar.HOUR_OF_DAY, HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            timeInMillis
        }

    /** The next 09:00: today's if it is still ahead, else tomorrow's. */
    fun nextFire(now: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val today = at9(now, zone, 0)
        return if (now < today) today else at9(now, zone, 1)
    }

    fun dayKey(now: Long, zone: TimeZone = TimeZone.getDefault()): String =
        Calendar.getInstance(zone).run {
            timeInMillis = now
            "%04d-%02d-%02d".format(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
        }

    /** Past 09:00 and today not yet notified. */
    fun due(now: Long, lastNotified: String?, zone: TimeZone = TimeZone.getDefault()): Boolean =
        now >= at9(now, zone, 0) && lastNotified != dayKey(now, zone)

    // ---- contacts ----

    /**
     * Everyone with a birthday on [today]: Event rows of type birthday plus
     * Outlook-style "birthday = ..." note dumps (only notes mentioning the
     * word are fetched). One entry per aggregate contact.
     */
    suspend fun todays(context: Context, today: LocalDate): List<BirthdayPerson> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<Long, BirthdayPerson>()
            runCatching {
                context.contentResolver.query(
                    Data.CONTENT_URI,
                    arrayOf(Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME_PRIMARY, Data.MIMETYPE, Data.DATA1),
                    "(${Data.MIMETYPE} = ? AND ${Data.DATA2} = ?) OR (${Data.MIMETYPE} = ? AND ${Data.DATA1} LIKE ?)",
                    arrayOf(
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString(),
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                        "%birthday%",
                    ),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        if (id in found) continue
                        val name = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                        val data = c.getString(4) ?: continue
                        val dates = if (c.getString(3) == ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE) {
                            listOf(data)
                        } else {
                            ProfileFacts.noteEvents(data)
                                .filter { it.first == ProfileFacts.EVENT_BIRTHDAY }.map { it.second }
                        }
                        val date = dates.firstOrNull { isBirthdayOn(it, today) } ?: continue
                        found[id] = BirthdayPerson(id, c.getString(1), name, ageOn(date, today), null)
                    }
                }
            }
            if (found.isEmpty()) return@withContext emptyList()
            val numbers = HashMap<Long, String>()
            runCatching {
                context.contentResolver.query(
                    Phone.CONTENT_URI,
                    arrayOf(Phone.CONTACT_ID, Phone.NUMBER),
                    "${Phone.CONTACT_ID} IN (${found.keys.take(50).joinToString(",")})",
                    null,
                    "${Phone.IS_SUPER_PRIMARY} DESC",
                )?.use { c ->
                    while (c.moveToNext()) {
                        val n = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                        numbers.putIfAbsent(c.getLong(0), n)
                    }
                }
            }
            found.values.map { it.copy(number = numbers[it.contactId]) }
        }

    /**
     * Days until [contactId]'s next birthday when it is today (0) or
     * tomorrow (1), else null. For the incoming-call screen.
     */
    suspend fun soonFor(context: Context, contactId: Long, today: LocalDate): Int? =
        withContext(Dispatchers.IO) {
            val events = ArrayList<Pair<Int, String>>()
            runCatching {
                context.contentResolver.query(
                    Data.CONTENT_URI,
                    arrayOf(Data.MIMETYPE, Data.DATA1, Data.DATA2),
                    "${Data.CONTACT_ID} = ? AND (${Data.MIMETYPE} = ? OR ${Data.MIMETYPE} = ?)",
                    arrayOf(
                        contactId.toString(),
                        ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                    ),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val data = c.getString(1) ?: continue
                        if (c.getString(0) == ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE) {
                            events += (c.getString(2)?.toIntOrNull() ?: 0) to data
                        } else {
                            events += ProfileFacts.noteEvents(data)
                        }
                    }
                }
            }
            ProfileFacts.upcoming(
                events.filter { it.first == ProfileFacts.EVENT_BIRTHDAY }, today, window = 1,
            )?.daysUntil
        }

    // ---- scheduling ----

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("wp", Context.MODE_PRIVATE)

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(ACTION_FIRE).setClass(context, com.fancyshark.wpdialer.call.BirthdayReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Idempotent: re-arming replaces the pending alarm. Inexact, so no exact-alarm permission. */
    fun arm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching {
            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, nextFire(System.currentTimeMillis()), alarmIntent(context),
            )
        }
    }

    fun disarm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(alarmIntent(context)) }
    }

    /**
     * Arms the next alarm and, if today's 09:00 has passed without a
     * notification, posts today's now. Safe from any trigger: toggle, app
     * start, boot, alarm. Does nothing when the feature is off.
     */
    suspend fun runCheckIfDue(context: Context) {
        val app = context.applicationContext
        if (!AppPrefs.birthdayRemindersNow(app)) return
        arm(app)
        val now = System.currentTimeMillis()
        val p = prefs(app)
        val last = runCatching { p.getString(KEY_LAST, null) }.getOrNull()
        if (!due(now, last)) return
        if (app.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        // Marked before posting: a crash then loses a day rather than doubling it.
        p.edit().putString(KEY_LAST, dayKey(now)).commit()
        val people = todays(app, LocalDate.now())
        if (people.isNotEmpty()) com.fancyshark.wpdialer.call.BirthdayReceiver.post(app, people)
    }

    /** App start / toggle on: arm now and catch up in the background. */
    fun ensureArmed(context: Context) {
        val app = context.applicationContext
        if (!AppPrefs.birthdayRemindersNow(app)) return
        CoroutineScope(Dispatchers.IO).launch { runCatching { runCheckIfDue(app) } }
    }

    fun cancelAll(context: Context) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.activeNotifications
                ?.filter { it.id == com.fancyshark.wpdialer.call.BirthdayReceiver.NOTIFICATION_ID }
                ?.forEach {
                    context.getSystemService(NotificationManager::class.java)?.cancel(it.tag, it.id)
                }
        }
    }
}
