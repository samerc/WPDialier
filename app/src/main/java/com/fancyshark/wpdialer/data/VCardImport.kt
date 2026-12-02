package com.fancyshark.wpdialer.data

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads .vcf files (vCard 2.1 / 3.0 / 4.0, one or many cards) into new
 * contacts. Only the text fields a dialer cares about are taken: names,
 * numbers, emails, company/title, nickname, note, birthday, addresses, sites.
 */
object VCardImport {

    data class Card(
        val name: EditName,
        val phones: List<EditPhone>,
        val emails: List<EditEmail>,
        val company: String,
        val jobTitle: String,
        val nickname: String,
        val note: String,
        val birthday: String?,
        val addresses: List<EditAddress>,
        val websites: List<String>,
    ) {
        val usable: Boolean get() = !name.isBlank || phones.isNotEmpty() || emails.isNotEmpty()
    }

    /** Joins folded lines ("\n " continuation) and decodes quoted-printable soft breaks. */
    internal fun unfold(text: String): List<String> {
        val raw = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<String>()
        for (line in raw) {
            val prev = out.lastOrNull()
            when {
                line.isNotEmpty() && (line[0] == ' ' || line[0] == '\t') && prev != null ->
                    out[out.lastIndex] = prev + line.substring(1)
                // Quoted-printable soft line break: previous line ended with '='.
                prev != null && prev.endsWith("=") && prev.contains("QUOTED-PRINTABLE", ignoreCase = true) ->
                    out[out.lastIndex] = prev.dropLast(1) + line
                else -> out += line
            }
        }
        return out
    }

    private fun unescape(v: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                when (val n = v[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }

    private fun decodeQp(v: String, charset: String?): String {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '=' && i + 2 < v.length) {
                val h = v.substring(i + 1, i + 3).toIntOrNull(16)
                if (h != null) { bytes.write(h); i += 3; continue }
            }
            bytes.write(c.code and 0xFF); i++
        }
        return runCatching {
            String(bytes.toByteArray(), charset(charset ?: "UTF-8"))
        }.getOrElse { String(bytes.toByteArray(), Charsets.UTF_8) }
    }

    /** Splits on [sep] ignoring backslash-escaped ones. */
    private fun splitEscaped(v: String, sep: Char): List<String> {
        val parts = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) { cur.append(c).append(v[i + 1]); i += 2; continue }
            if (c == sep) { parts += cur.toString(); cur.clear() } else cur.append(c)
            i++
        }
        parts += cur.toString()
        return parts
    }

    private class Prop(val name: String, val types: Set<String>, val value: String)

    private fun parseLine(line: String): Prop? {
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        val head = line.substring(0, colon)
        var value = line.substring(colon + 1)
        val segs = head.split(';')
        var name = segs[0].substringAfterLast('.').uppercase() // drop "item1." group prefix
        val types = HashSet<String>()
        var qp = false
        var charset: String? = null
        for (s in segs.drop(1)) {
            val k = s.substringBefore('=', "").uppercase()
            val v = s.substringAfter('=', s)
            when {
                k == "ENCODING" && v.equals("QUOTED-PRINTABLE", true) -> qp = true
                s.equals("QUOTED-PRINTABLE", true) -> qp = true
                k == "CHARSET" -> charset = v
                k == "TYPE" -> v.split(',').forEach { types += it.trim().uppercase() }
                k.isEmpty() || !s.contains('=') -> types += s.trim().uppercase()
            }
        }
        if (qp) value = decodeQp(value, charset)
        if (name.isEmpty()) return null
        return Prop(name, types, value)
    }

    private fun phoneType(types: Set<String>): Pair<String, Int> = when {
        "CELL" in types || "MOBILE" in types -> "mobile" to Phone.TYPE_MOBILE
        "WORK" in types -> "work" to Phone.TYPE_WORK
        "HOME" in types -> "home" to Phone.TYPE_HOME
        "FAX" in types -> "other" to Phone.TYPE_OTHER
        else -> "mobile" to Phone.TYPE_MOBILE
    }

    private fun emailType(types: Set<String>): Int = when {
        "WORK" in types -> Email.TYPE_WORK
        "HOME" in types -> Email.TYPE_HOME
        else -> Email.TYPE_OTHER
    }

    /** "1990-05-17", "19900517", "--0517", "--05-17" -> "yyyy-MM-dd" / "--MM-dd". */
    internal fun birthday(v: String): String? {
        val s = v.trim().substringBefore('T')
        Regex("""^(\d{4})-?(\d{2})-?(\d{2})$""").find(s)?.let {
            val (y, m, d) = it.destructured
            return if (y == "0000" || y == "1604") "--$m-$d" else "$y-$m-$d"
        }
        Regex("""^--(\d{2})-?(\d{2})$""").find(s)?.let {
            val (m, d) = it.destructured
            return "--$m-$d"
        }
        return null
    }

    fun parse(text: String): List<Card> {
        val cards = ArrayList<Card>()
        var props: ArrayList<Prop>? = null
        for (line in unfold(text)) {
            val t = line.trim()
            if (t.equals("BEGIN:VCARD", true)) { props = ArrayList(); continue }
            if (t.equals("END:VCARD", true)) {
                props?.let { build(it)?.let(cards::add) }
                props = null
                continue
            }
            props?.let { p -> parseLine(line)?.let(p::add) }
        }
        return cards
    }

    private fun build(props: List<Prop>): Card? {
        var name = EditName()
        var fn = ""
        val phones = ArrayList<EditPhone>()
        val emails = ArrayList<EditEmail>()
        val addrs = ArrayList<EditAddress>()
        val sites = ArrayList<String>()
        var company = ""; var title = ""; var nick = ""; var note = ""; var bday: String? = null
        for (p in props) when (p.name) {
            "N" -> {
                val f = splitEscaped(p.value, ';').map { unescape(it).trim() }
                name = EditName(
                    family = f.getOrElse(0) { "" },
                    given = f.getOrElse(1) { "" },
                    middle = f.getOrElse(2) { "" },
                    prefix = f.getOrElse(3) { "" },
                    suffix = f.getOrElse(4) { "" },
                )
            }
            "FN" -> fn = unescape(p.value).trim()
            "TEL" -> {
                val num = unescape(p.value).trim().removePrefix("tel:")
                if (num.isNotBlank()) {
                    val (label, type) = phoneType(p.types)
                    phones += EditPhone(null, num, label, type)
                }
            }
            "EMAIL" -> unescape(p.value).trim().takeIf { it.isNotBlank() }
                ?.let { emails += EditEmail(null, it, emailType(p.types)) }
            "ORG" -> company = splitEscaped(p.value, ';').map { unescape(it).trim() }
                .filter { it.isNotEmpty() }.joinToString(", ")
            "TITLE" -> title = unescape(p.value).trim()
            "NICKNAME" -> nick = unescape(p.value).trim()
            "NOTE" -> note = unescape(p.value).trim()
            "BDAY" -> bday = birthday(p.value)
            "URL" -> unescape(p.value).trim().takeIf { it.isNotBlank() }?.let(sites::add)
            "ADR" -> {
                val f = splitEscaped(p.value, ';').map { unescape(it).trim() }
                // pobox;ext;street;city;region;zip;country
                val text = listOf(
                    f.getOrElse(2) { "" }, f.getOrElse(3) { "" }, f.getOrElse(4) { "" },
                    f.getOrElse(5) { "" }, f.getOrElse(6) { "" },
                ).filter { it.isNotEmpty() }.joinToString("\n")
                if (text.isNotBlank()) {
                    val type = when {
                        "WORK" in p.types -> StructuredPostal.TYPE_WORK
                        "HOME" in p.types -> StructuredPostal.TYPE_HOME
                        else -> StructuredPostal.TYPE_OTHER
                    }
                    addrs += EditAddress(null, text, type)
                }
            }
        }
        if (name.isBlank && fn.isNotEmpty()) name = EditName(display = fn, given = fn)
        val card = Card(name, phones, emails, company, title, nick, note, bday, addrs, sites)
        return card.takeIf { it.usable }
    }

    /** Result of an import run. */
    data class Outcome(val saved: Int, val failed: Int)

    suspend fun importFrom(context: Context, uri: Uri): Outcome = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return@withContext Outcome(0, 0)
        importText(context, text)
    }

    /** Creates a contact for every card in [text]. */
    suspend fun importText(context: Context, text: String): Outcome = withContext(Dispatchers.IO) {
        val cards = parse(text)
        if (cards.isEmpty()) return@withContext Outcome(0, 0)
        val accounts = ContactEditor.listAccounts(context)
        val account = ContactEditor.defaultAccount(context, accounts)
        var saved = 0
        var failed = 0
        for (c in cards) {
            val raw = ContactEditor.blankRaw(account).copy(
                name = c.name,
                phones = c.phones,
                emails = c.emails,
                company = c.company,
                jobTitle = c.jobTitle,
                nickname = c.nickname,
                note = c.note,
                events = listOfNotNull(c.birthday?.let { EditEvent(null, it, Event.TYPE_BIRTHDAY) }),
                addresses = c.addresses,
                websites = c.websites.map { EditValue(null, it, android.provider.ContactsContract.CommonDataKinds.Website.TYPE_OTHER) },
            )
            when (ContactEditor.create(context, raw)) {
                SaveResult.Saved -> saved++
                else -> failed++
            }
        }
        Repo.invalidateCaches()
        Outcome(saved, failed)
    }
}
