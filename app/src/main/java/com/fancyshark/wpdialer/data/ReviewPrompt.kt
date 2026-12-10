package com.fancyshark.wpdialer.data

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Google Play's in-app rating sheet, asked for once and only after the app has
 * been in real use for a while. Play decides whether anything is shown (it has
 * a quota, and shows nothing on installs that did not come from Play).
 */
object ReviewPrompt {

    private const val MIN_DAYS = 7
    private const val MIN_OPENS = 8

    fun shouldAsk(now: Long, firstSeen: Long, opens: Int, asked: Boolean): Boolean =
        !asked && firstSeen > 0 && now - firstSeen >= MIN_DAYS * 86_400_000L && opens >= MIN_OPENS

    /** Counts one launch from the home screen; true when it is time to ask. */
    fun recordOpen(context: Context): Boolean {
        val p = context.getSharedPreferences("wp", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val first = p.getLong("review_first_seen", 0L).takeIf { it > 0 } ?: now
        val opens = p.getInt("review_opens", 0) + 1
        p.edit().putLong("review_first_seen", first).putInt("review_opens", opens).apply()
        return shouldAsk(now, first, opens, p.getBoolean("review_asked", false))
    }

    fun show(activity: Activity) {
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (!request.isSuccessful || activity.isFinishing) return@addOnCompleteListener
            activity.getSharedPreferences("wp", Context.MODE_PRIVATE)
                .edit().putBoolean("review_asked", true).apply()
            manager.launchReviewFlow(activity, request.result)
        }
    }
}
