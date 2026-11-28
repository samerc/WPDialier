package com.fancyshark.wpdialer.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * The dialpad's "paste number" chip: finds a phone number on the clipboard
 * without the clipboard-read toast Android 12+ shows on every
 * getPrimaryClip(). Whether a number is there is judged from the clip's
 * DESCRIPTION (no toast); the text itself is only read when the user taps.
 */
object ClipboardNumber {

    // Layout-only characters a copied number may carry (or that Repo.pretty
    // wraps it in): bidi isolates / marks.
    private val BIDI = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val SHAPE = Regex("""^\+?[0-9 ()\-./]+$""")

    /** A copied phone number as digits (+ a leading plus), or null. */
    fun extract(text: CharSequence?): String? {
        val t = text?.toString()?.replace(BIDI, "")?.trim() ?: return null
        if (t.length > 32 || !SHAPE.matches(t)) return null
        val digits = t.count { it.isDigit() }
        // Shorter is a code or price; longer than E.164 is not a number.
        if (digits !in 5..15) return null
        return (if (t.startsWith("+")) "+" else "") + t.filter { it.isDigit() }
    }

    /**
     * Cheap, toast-free check that a number may be on the clipboard. On
     * Android 12+ it asks the system's text classification for the clip;
     * before that, reads the clip (no toast there).
     */
    fun mayHoldNumber(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        if (!cm.hasPrimaryClip()) return false
        val desc = cm.primaryClipDescription ?: return false
        if (!desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)) return false
        if (isSensitive(desc)) return false
        if (Build.VERSION.SDK_INT >= 31) {
            Classified.looksLikePhone(desc)
        } else {
            read(context) != null
        }
    }.getOrDefault(false)

    /**
     * Copies [number] verbatim (never the formatted display text, whose
     * bidi isolates would travel with it). Android 13+ confirms the copy
     * itself; the caller toasts on older versions.
     */
    fun copy(context: Context, label: String, number: String): Boolean = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, number))
        true
    }.getOrDefault(false)

    /** The number on the clipboard, or null. Call on a user tap only. */
    fun read(context: Context): String? = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        if (isSensitive(clip.description)) return null
        extract(clip.getItemAt(0).coerceToText(context))
    }.getOrNull()

    // ClipDescription.EXTRA_IS_SENSITIVE (API 33) — read by key so lint's
    // NewApi stays quiet on older phones, where the extras simply lack it.
    private fun isSensitive(desc: ClipDescription): Boolean =
        desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true

    // Kept in its own type: R8/ART resolve it eagerly on Android 10/11.
    @RequiresApi(31)
    private object Classified {
        fun looksLikePhone(desc: ClipDescription): Boolean {
            if (desc.classificationStatus != ClipDescription.CLASSIFICATION_COMPLETE) return false
            return desc.getConfidenceScore(android.view.textclassifier.TextClassifier.TYPE_PHONE) >= 0.5f
        }
    }
}
