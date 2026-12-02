package com.fancyshark.wpdialer.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.ui.graphics.toArgb
import com.fancyshark.wpdialer.MainActivity
import com.fancyshark.wpdialer.data.BirthdayPerson
import com.fancyshark.wpdialer.data.Birthdays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The daily birthday alarm (see [Birthdays]). Not exported: only our own
 * PendingIntent reaches it; boot re-arming rides on [ReminderReceiver]'s
 * BOOT_COMPLETED. The work is one contacts query plus a few notifications,
 * well inside the broadcast window.
 */
class BirthdayReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Birthdays.ACTION_FIRE) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Birthdays.runCheckIfDue(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        // Outside the call (1/2), missed (3), voicemail (6) and reminder (7) ids.
        const val NOTIFICATION_ID = 8
        private const val CHANNEL_ID = "birthdays"
        private const val MAX_INDIVIDUAL = 5
        private const val SUMMARY_TAG = "summary"

        fun post(context: Context, people: List<BirthdayPerson>) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (!nm.areNotificationsEnabled()) return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(com.fancyshark.wpdialer.R.string.notif_channel_birthdays),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
            com.fancyshark.wpdialer.ui.AccentStore.init(context)
            val accent = com.fancyshark.wpdialer.ui.AccentStore.accent.value.color.toArgb()
            if (people.size > MAX_INDIVIDUAL) {
                val open = PendingIntent.getActivity(
                    context, SUMMARY_TAG.hashCode(),
                    context.packageManager.getLaunchIntentForPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                notify(
                    nm, SUMMARY_TAG,
                    base(context, accent)
                        .setContentTitle(
                            context.getString(
                                com.fancyshark.wpdialer.R.string.notif_birthday_many, people.size,
                            ),
                        )
                        .setContentText(people.joinToString(", ") { it.name })
                        .setStyle(Notification.BigTextStyle().bigText(people.joinToString(", ") { it.name }))
                        .setContentIntent(open)
                        .build(),
                )
                return
            }
            people.forEach { person ->
                val tag = person.contactId.toString()
                val open = person.lookupKey?.let {
                    PendingIntent.getActivity(
                        context, person.contactId.hashCode(),
                        // The non-exported alias: only our own notification reaches it.
                        Intent(MainActivity.ACTION_OPEN_CONTACT)
                            .setClassName(context, MainActivity.SHORTCUT_LAUNCHER)
                            .setData(ContactsContract.Contacts.getLookupUri(person.contactId, it))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                }
                val builder = base(context, accent)
                    .setContentTitle(
                        context.getString(com.fancyshark.wpdialer.R.string.notif_birthday_title, person.name),
                    )
                    .setContentText(
                        person.years?.let {
                            context.getString(com.fancyshark.wpdialer.R.string.notif_birthday_text_age, it)
                        } ?: context.getString(com.fancyshark.wpdialer.R.string.notif_birthday_text),
                    )
                    .setAutoCancel(true)
                if (open != null) builder.setContentIntent(open)
                person.number?.let { number ->
                    val call = PendingIntent.getActivity(
                        context, person.contactId.hashCode() + 1,
                        Intent(MainActivity.ACTION_SHORTCUT_CALL)
                            .setClassName(context, MainActivity.SHORTCUT_LAUNCHER)
                            .setData(Uri.fromParts("tel", number, null))
                            .putExtra(MainActivity.EXTRA_CANCEL_BIRTHDAY_TAG, tag)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val text = PendingIntent.getActivity(
                        context, person.contactId.hashCode() + 2,
                        Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    builder.addAction(
                        Notification.Action.Builder(
                            null, context.getString(com.fancyshark.wpdialer.R.string.notif_birthday_call), call,
                        ).build(),
                    )
                    builder.addAction(
                        Notification.Action.Builder(
                            null, context.getString(com.fancyshark.wpdialer.R.string.notif_birthday_message), text,
                        ).build(),
                    )
                }
                notify(nm, tag, builder.build())
            }
        }

        private fun base(context: Context, accent: Int) =
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(
                    android.graphics.drawable.Icon.createWithResource(
                        context, com.fancyshark.wpdialer.R.drawable.ic_notification,
                    ),
                )
                .setColor(accent)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)

        private fun notify(nm: NotificationManager, tag: String, n: Notification) {
            runCatching { nm.notify(tag, NOTIFICATION_ID, n) }
        }
    }
}
