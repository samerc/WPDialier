package com.fancyshark.wpdialer.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One group as the user sees it. Contacts providers keep a group per
 * account, so "Family" in Google and "Family" on the phone are two rows;
 * they are shown as ONE group (same title, case-insensitive) whose members
 * are the union. [groupIds] are all the provider rows behind it.
 */
data class GroupSummary(
    val key: String,
    val title: String,
    val groupIds: List<Long>,
    val members: Set<Long>,
)

/** Contact groups (labels): read, create, rename, delete and membership. */
object Groups {

    /** Merge key: same title in any account, any letter case. */
    fun keyOf(title: String): String = title.trim().lowercase()

    /**
     * One number per contact for "text everyone": the super-primary number,
     * else the primary one, else a mobile, else the first listed. [rows] are
     * (contactId, number, isSuperPrimary, isPrimary, isMobile) in provider
     * order. Duplicate numbers collapse (two contacts sharing a landline).
     */
    data class PhoneRow(
        val contactId: Long,
        val number: String,
        val superPrimary: Boolean,
        val primary: Boolean,
        val mobile: Boolean,
    )

    fun pickNumbers(rows: List<PhoneRow>): List<String> =
        rows.groupBy { it.contactId }.values
            .mapNotNull { list ->
                (
                    list.firstOrNull { it.superPrimary }
                        ?: list.firstOrNull { it.primary }
                        ?: list.firstOrNull { it.mobile }
                        ?: list.firstOrNull()
                    )?.number?.takeIf { it.isNotBlank() }
            }
            .distinct()

    private data class GroupRow(val id: Long, val title: String)

    suspend fun load(context: Context): List<GroupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val rows = mutableListOf<GroupRow>()
            context.contentResolver.query(
                ContactsContract.Groups.CONTENT_URI,
                arrayOf(
                    ContactsContract.Groups._ID,
                    ContactsContract.Groups.TITLE,
                    ContactsContract.Groups.ACCOUNT_NAME,
                    ContactsContract.Groups.ACCOUNT_TYPE,
                ),
                "${ContactsContract.Groups.DELETED} = 0" +
                    " AND ${ContactsContract.Groups.AUTO_ADD} = 0" +
                    " AND ${ContactsContract.Groups.FAVORITES} = 0" +
                    " AND ${ContactsContract.Groups.GROUP_IS_READ_ONLY} = 0",
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    // SIM cards have no groups worth showing.
                    if (ContactEditor.isSim(ContactAccount(c.getString(2), c.getString(3)))) continue
                    rows += GroupRow(c.getLong(0), title)
                }
            }
            if (rows.isEmpty()) return@runCatching emptyList()

            // group row id -> contacts holding it (aggregate contact ids).
            val byGroup = HashMap<Long, MutableSet<Long>>()
            context.contentResolver.query(
                Data.CONTENT_URI,
                arrayOf(GroupMembership.GROUP_ROW_ID, Data.CONTACT_ID),
                "${Data.MIMETYPE} = ?",
                arrayOf(GroupMembership.CONTENT_ITEM_TYPE),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    byGroup.getOrPut(c.getLong(0)) { mutableSetOf() } += c.getLong(1)
                }
            }

            rows.groupBy { keyOf(it.title) }.map { (key, list) ->
                GroupSummary(
                    key = key,
                    // The first spelling seen (providers return insertion order).
                    title = list.first().title,
                    groupIds = list.map { it.id },
                    members = list.flatMapTo(mutableSetOf()) { byGroup[it.id].orEmpty() },
                )
            }.sortedBy { it.title.lowercase() }
        }.getOrDefault(emptyList())
    }

    /** The provider row for [title] in [account], created when missing. */
    private suspend fun ensureGroup(context: Context, account: ContactAccount, title: String): Long? {
        val key = keyOf(title)
        ContactEditor.listGroups(context, account).firstOrNull { keyOf(it.title) == key }
            ?.let { return it.id }
        return withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(ContactsContract.Groups.TITLE, title.trim())
                    put(ContactsContract.Groups.GROUP_VISIBLE, 1)
                    if (account.type != null) {
                        put(ContactsContract.Groups.ACCOUNT_TYPE, account.type)
                        put(ContactsContract.Groups.ACCOUNT_NAME, account.name)
                    }
                }
                context.contentResolver.insert(ContactsContract.Groups.CONTENT_URI, values)
                    ?.let { ContentUris.parseId(it) }
            }.getOrNull()
        }
    }

    private data class RawRef(val id: Long, val account: ContactAccount)

    private suspend fun rawsOf(context: Context, contactId: Long): List<RawRef> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<RawRef>()
            runCatching {
                context.contentResolver.query(
                    RawContacts.CONTENT_URI,
                    arrayOf(RawContacts._ID, RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
                    "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.DELETED} = 0",
                    arrayOf(contactId.toString()),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        out += RawRef(c.getLong(0), ContactAccount(c.getString(1), c.getString(2)))
                    }
                }
            }
            out
        }

    /**
     * Puts [contactId] in the group titled [title] (creating it in the
     * contact's own account when that account has none), or takes it out of
     * every group with that title. Adding goes to ONE writable part of the
     * contact — the one whose account already has the group, else the first —
     * so a contact never sprouts memberships in every account it touches.
     */
    suspend fun setMember(
        context: Context,
        contactId: Long,
        title: String,
        member: Boolean,
        current: List<GroupSummary>,
    ): Boolean {
        val raws = rawsOf(context, contactId)
        if (raws.isEmpty()) return false
        val key = keyOf(title)
        if (!member) {
            val ids = current.firstOrNull { it.key == key }?.groupIds.orEmpty()
            if (ids.isEmpty()) return true
            return withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.delete(
                        Data.CONTENT_URI,
                        "${Data.MIMETYPE} = ? AND ${Data.RAW_CONTACT_ID} IN (${raws.joinToString { it.id.toString() }})" +
                            " AND ${GroupMembership.GROUP_ROW_ID} IN (${ids.joinToString()})",
                        arrayOf(GroupMembership.CONTENT_ITEM_TYPE),
                    )
                    true
                }.getOrDefault(false)
            }
        }
        val writable = ContactEditor.listAccounts(context).toSet()
        val candidates = raws.filter { it.account in writable }
        if (candidates.isEmpty()) return false
        // Matched by title, fresh from the provider, so a group created a
        // moment ago (a batch of adds) is found too.
        val target = candidates.firstOrNull { raw ->
            ContactEditor.listGroups(context, raw.account).any { keyOf(it.title) == key }
        } ?: candidates.first()
        val groupId = ensureGroup(context, target.account, title) ?: return false
        return withContext(Dispatchers.IO) {
            runCatching {
                val already = context.contentResolver.query(
                    Data.CONTENT_URI,
                    arrayOf(Data._ID),
                    "${Data.MIMETYPE} = ? AND ${Data.RAW_CONTACT_ID} = ? AND ${GroupMembership.GROUP_ROW_ID} = ?",
                    arrayOf(GroupMembership.CONTENT_ITEM_TYPE, target.id.toString(), groupId.toString()),
                    null,
                )?.use { it.moveToFirst() } == true
                if (!already) {
                    val values = ContentValues().apply {
                        put(Data.RAW_CONTACT_ID, target.id)
                        put(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE)
                        put(GroupMembership.GROUP_ROW_ID, groupId)
                    }
                    context.contentResolver.insert(Data.CONTENT_URI, values) != null
                } else {
                    true
                }
            }.getOrDefault(false)
        }
    }

    /** A new group (in the default account) holding [members]; false if anything failed. */
    suspend fun create(
        context: Context,
        title: String,
        members: Collection<Long>,
        current: List<GroupSummary>,
    ): Boolean {
        val name = title.trim()
        if (name.isEmpty()) return false
        val accounts = ContactEditor.listAccounts(context)
        if (accounts.isEmpty()) return false
        val account = ContactEditor.defaultAccount(context, accounts)
        if (current.none { it.key == keyOf(name) }) {
            ensureGroup(context, account, name) ?: return false
        }
        var ok = true
        // Each setMember re-reads nothing from `current` that the previous
        // call changed (adding only looks up ids), so one snapshot is enough.
        members.forEach { if (!setMember(context, it, name, true, current)) ok = false }
        return ok
    }

    suspend fun rename(context: Context, group: GroupSummary, newTitle: String): Boolean {
        val name = newTitle.trim()
        if (name.isEmpty()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                group.groupIds.forEach { id ->
                    context.contentResolver.update(
                        ContentUris.withAppendedId(ContactsContract.Groups.CONTENT_URI, id),
                        ContentValues().apply { put(ContactsContract.Groups.TITLE, name) },
                        null, null,
                    )
                }
                true
            }.getOrDefault(false)
        }
    }

    /** Deletes the group rows only; the people stay in the address book. */
    suspend fun delete(context: Context, group: GroupSummary): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                group.groupIds.forEach { id ->
                    context.contentResolver.delete(
                        ContentUris.withAppendedId(ContactsContract.Groups.CONTENT_URI, id),
                        null, null,
                    )
                }
                true
            }.getOrDefault(false)
        }

    /** One number per member, for a group text. */
    suspend fun numbersOf(context: Context, contactIds: Collection<Long>): List<String> {
        if (contactIds.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val rows = mutableListOf<PhoneRow>()
            runCatching {
                context.contentResolver.query(
                    Data.CONTENT_URI,
                    arrayOf(
                        Data.CONTACT_ID, Phone.NUMBER, Data.IS_SUPER_PRIMARY,
                        Data.IS_PRIMARY, Phone.TYPE,
                    ),
                    "${Data.MIMETYPE} = ? AND ${Data.CONTACT_ID} IN (${contactIds.joinToString()})",
                    arrayOf(Phone.CONTENT_ITEM_TYPE),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        rows += PhoneRow(
                            c.getLong(0), c.getString(1).orEmpty(),
                            c.getInt(2) != 0, c.getInt(3) != 0, c.getInt(4) == Phone.TYPE_MOBILE,
                        )
                    }
                }
            }
            pickNumbers(rows)
        }
    }
}
