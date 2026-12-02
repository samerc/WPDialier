package com.fancyshark.wpdialer.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fancyshark.wpdialer.R
import com.fancyshark.wpdialer.data.ContactItem
import com.fancyshark.wpdialer.data.GroupRing
import com.fancyshark.wpdialer.data.Groups
import com.fancyshark.wpdialer.data.GroupSummary
import com.fancyshark.wpdialer.ui.AppBarAction
import com.fancyshark.wpdialer.ui.ContactTile
import com.fancyshark.wpdialer.ui.Metro
import com.fancyshark.wpdialer.ui.MetroAppBar
import com.fancyshark.wpdialer.ui.MetroButton
import com.fancyshark.wpdialer.ui.MetroConfirm
import com.fancyshark.wpdialer.ui.MetroDialog
import com.fancyshark.wpdialer.ui.MetroEmptyState
import com.fancyshark.wpdialer.ui.MetroOverlay
import com.fancyshark.wpdialer.ui.MetroProgressDots
import com.fancyshark.wpdialer.ui.MetroTextBox
import com.fancyshark.wpdialer.ui.MetroToast
import com.fancyshark.wpdialer.ui.hiddenFromAccessibility
import kotlinx.coroutines.launch

/*
 * Contact groups: the "groups" pivot page (tiles), one group's page, the
 * new-group form, the per-contact "add to groups" overlay, and the shared
 * multi-select people picker. Data lives in data/Groups.kt.
 */

/** Square tick box: filled accent when on. */
@Composable
private fun CheckBox(checked: Boolean, accent: Color) {
    Box(
        Modifier
            .size(24.dp)
            .then(
                if (checked) Modifier.background(accent)
                else Modifier.border(2.dp, Metro.Foreground),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check, contentDescription = null,
                tint = Metro.onAccent(accent), modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * The groups pivot page: a "new group" row, then one accent tile per group,
 * in the user's own priority order (long-press a group to move it — the
 * order decides which group's ringtone wins for someone in several).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupsPage(
    groupsLoaded: List<GroupSummary>?,
    accent: Color,
    onOpen: (GroupSummary) -> Unit,
    onNew: () -> Unit,
) {
    if (groupsLoaded == null) {
        MetroProgressDots(Modifier.padding(top = 12.dp))
        return
    }
    val context = LocalContext.current
    var order by remember { mutableStateOf(GroupRing.order(context)) }
    var moving by remember { mutableStateOf<String?>(null) }
    val groups = remember(groupsLoaded, order) {
        GroupRing.ranked(order, groupsLoaded.map { it.key })
            .mapNotNull { k -> groupsLoaded.firstOrNull { it.key == k } }
    }
    moving?.let { key ->
        val position = GroupRing.ranked(order, groups.map { it.key }).indexOf(key)
        val title = groups.firstOrNull { it.key == key }?.title.orEmpty()
        MetroDialog(onDismiss = { moving = null }) {
            Text(title, color = Metro.Foreground, style = Metro.Type.SubHeader, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.groups_priority_hint),
                color = Metro.Subtle,
                style = Metro.Type.Small,
                fontWeight = FontWeight.Light,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
            listOf(
                R.string.groups_move_up to -1,
                R.string.groups_move_down to 1,
            ).forEach { (label, delta) ->
                val enabled = position + delta in groups.indices
                Text(
                    stringResource(label),
                    color = if (enabled) Metro.textAccent(accent) else Metro.Subtle.copy(alpha = 0.5f),
                    style = Metro.Type.Large,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled, role = Role.Button) {
                            val next = GroupRing.moved(order, groups.map { it.key }, key, delta)
                            GroupRing.saveOrder(context, next)
                            order = next
                        }
                        .padding(vertical = 10.dp),
                )
            }
            MetroButton(
                stringResource(R.string.groups_done),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) { moving = null }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "new") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onNew() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(72.dp).border(2.dp, Metro.Foreground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Add, null, tint = Metro.Foreground, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    stringResource(R.string.groups_new),
                    color = Metro.textAccent(accent),
                    style = Metro.Type.SubHeader,
                )
            }
        }
        if (groups.isEmpty()) {
            item(key = "empty") {
                MetroEmptyState(
                    stringResource(R.string.groups_empty),
                    hint = stringResource(R.string.groups_empty_hint),
                )
            }
        }
        items(groups, key = { it.groupIds.first() }) { g ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { onOpen(g) },
                        onLongClick = { moving = g.key },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(72.dp).background(accent), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Group, null,
                        tint = Metro.onAccent(accent), modifier = Modifier.size(32.dp),
                    )
                    Text(
                        g.members.size.toString(),
                        color = Metro.onAccent(accent),
                        style = Metro.Type.Small,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = 2.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        g.title,
                        color = Metro.Foreground,
                        style = Metro.Type.SubHeader,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pluralStringResource(R.plurals.groups_people, g.members.size, g.members.size),
                        color = Metro.Subtle,
                        style = Metro.Type.Small,
                    )
                }
            }
        }
        item(key = "footer") {
            Text(
                stringResource(R.string.groups_footer),
                color = Metro.Subtle,
                style = Metro.Type.Small,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Multi-select list of [contacts] (minus [excluded]). Returns the picked ids
 * through [onDone]; back / cancel returns nothing.
 */
@Composable
fun PeoplePickerOverlay(
    contacts: List<ContactItem>,
    excluded: Set<Long>,
    initiallyPicked: Set<Long>,
    accent: Color,
    onDone: (Set<Long>) -> Unit,
    onCancel: () -> Unit,
) {
    val candidates = remember(contacts, excluded) { contacts.filter { it.id !in excluded } }
    var picked by remember { mutableStateOf(initiallyPicked) }
    MetroOverlay(onBack = onCancel) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)) {
                Text(
                    stringResource(R.string.groups_header),
                    color = Metro.Foreground,
                    style = Metro.Type.AppTitle,
                )
                Text(
                    stringResource(R.string.groups_add_people),
                    color = Metro.Foreground,
                    style = Metro.Type.PageTitle,
                )
            }
            if (candidates.isEmpty()) {
                MetroEmptyState(stringResource(R.string.groups_nobody_to_add), Modifier.weight(1f))
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(candidates, key = { it.id }) { c ->
                        val on = c.id in picked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Checkbox) {
                                    picked = if (on) picked - c.id else picked + c.id
                                }
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CheckBox(on, accent)
                            Spacer(Modifier.width(14.dp))
                            ContactTile(c.name, c.photoUri, accent, 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                c.name,
                                color = Metro.Foreground,
                                style = Metro.Type.Large,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetroButton(
                    stringResource(R.string.groups_done),
                    Modifier.weight(1f),
                    onClick = { onDone(picked) },
                )
                MetroButton(stringResource(R.string.groups_cancel), Modifier.weight(1f), onClick = onCancel)
            }
        }
    }
}

/** A small name prompt (rename, or a new group named from a contact page). */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    accent: Color,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    MetroDialog(onDismiss = onCancel) {
        Text(title, color = Metro.Foreground, style = Metro.Type.SubHeader)
        Spacer(Modifier.height(14.dp))
        MetroTextBox(
            name, { name = it }, accent,
            placeholder = stringResource(R.string.groups_name_hint),
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(
                stringResource(R.string.groups_save),
                Modifier.weight(1f),
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim()) },
            )
            MetroButton(stringResource(R.string.groups_cancel), Modifier.weight(1f), onClick = onCancel)
        }
    }
}

/** A group's ringtone and "ring through Do Not Disturb" switch. */
@Composable
private fun GroupRingRows(groupKey: String, accent: Color) {
    val context = LocalContext.current
    var uri by remember(groupKey) { mutableStateOf(GroupRing.ringtones(context)[groupKey]) }
    var through by remember(groupKey) { mutableStateOf(groupKey in GroupRing.through(context)) }
    val defaultTitle = stringResource(R.string.contact_ringtone_default)
    // getRingtone/getTitle query the media provider — off the main thread.
    val title by androidx.compose.runtime.produceState(defaultTitle, uri, defaultTitle) {
        value = uri?.let { u ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    android.media.RingtoneManager.getRingtone(context, android.net.Uri.parse(u))?.getTitle(context)
                }.getOrNull()
            }
        } ?: defaultTitle
    }
    val pickerTitle = stringResource(R.string.groups_ringtone)
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val picked = result.data?.let {
                androidx.core.content.IntentCompat.getParcelableExtra(
                    it, android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, android.net.Uri::class.java,
                )
            }?.toString()
            uri = picked
            GroupRing.setRingtone(context, groupKey, picked)
        }
    }
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) {
                    runCatching {
                        picker.launch(
                            android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(
                                    android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,
                                    android.media.RingtoneManager.TYPE_RINGTONE,
                                )
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, pickerTitle)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                // Silent would come back as null = default; hide it.
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(
                                    android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                    uri?.let { android.net.Uri.parse(it) }
                                        ?: android.provider.Settings.System.DEFAULT_RINGTONE_URI,
                                ),
                        )
                    }
                },
        ) {
            Text(
                pickerTitle,
                color = Metro.textAccent(accent),
                style = Metro.Type.Small,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp),
            )
            Text(
                title,
                color = Metro.Foreground,
                style = Metro.Type.Large,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        WpToggleRow(stringResource(R.string.groups_ring_through), through, accent) { on ->
            through = on
            GroupRing.setThrough(context, groupKey, on)
        }
    }
}

/** One group's page: members, text everyone, add people, rename, delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupScreen(
    groupId: Long,
    groups: List<GroupSummary>?,
    contacts: List<ContactItem>,
    accent: Color,
    onOpen: (Long) -> Unit,
    onText: (List<String>) -> Unit,
    onChanged: () -> Unit,
    onGone: () -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val group = groups?.firstOrNull { groupId in it.groupIds }
    // Gone (deleted here or elsewhere) once the list has loaded without it.
    LaunchedEffect(groups != null && group == null) { if (groups != null && group == null) onGone() }
    if (group == null) {
        MetroProgressDots(Modifier.padding(top = 40.dp))
        return
    }
    var showPicker by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ContactItem?>(null) }
    val members = remember(contacts, group) { contacts.filter { it.id in group.members } }
    val failed = stringResource(R.string.groups_failed)
    val noNumbers = stringResource(R.string.groups_no_numbers)
    val overlayOpen = showPicker || showRename || confirmDelete || removing != null

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().hiddenFromAccessibility(overlayOpen)) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)) {
                Text(
                    stringResource(R.string.groups_header),
                    color = Metro.Foreground,
                    style = Metro.Type.AppTitle,
                )
                Text(
                    group.title,
                    color = Metro.Foreground,
                    style = Metro.Type.PageTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.groups_people, group.members.size, group.members.size),
                    color = Metro.Subtle,
                    style = Metro.Type.Small,
                )
            }
            GroupRingRows(group.key, accent)
            if (members.isEmpty()) {
                MetroEmptyState(
                    stringResource(R.string.groups_no_members),
                    Modifier.weight(1f),
                    hint = stringResource(R.string.groups_no_members_hint),
                )
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp,
                    ),
                ) {
                    var lastLetter = ""
                    members.forEach { c ->
                        val letter = c.name.trim().take(1).lowercase().ifEmpty { "#" }
                        if (letter != lastLetter) {
                            lastLetter = letter
                            item(key = "h_$letter") {
                                Text(
                                    letter,
                                    color = Metro.textAccent(accent),
                                    style = Metro.Type.Large,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp).semantics { heading() },
                                )
                            }
                        }
                        item(key = "c_${c.id}") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        role = Role.Button,
                                        onClick = { onOpen(c.id) },
                                        onLongClick = { removing = c },
                                    )
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ContactTile(c.name, c.photoUri, accent, 56.dp)
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    c.name,
                                    color = Metro.Foreground,
                                    style = Metro.Type.Large,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            if (!overlayOpen) MetroAppBar(
                actions = listOf(
                    AppBarAction(Icons.Filled.Sms, stringResource(R.string.groups_text_everyone)) {
                        scope.launch {
                            val numbers = Groups.numbersOf(context, group.members)
                            if (numbers.isEmpty()) MetroToast.show(noNumbers) else onText(numbers)
                        }
                    },
                    AppBarAction(Icons.Filled.Add, stringResource(R.string.groups_add_people)) {
                        showPicker = true
                    },
                ),
                menu = listOf(
                    stringResource(R.string.groups_rename) to { showRename = true },
                    stringResource(R.string.groups_delete) to { confirmDelete = true },
                ),
            )
        }

        if (showPicker) {
            PeoplePickerOverlay(
                contacts = contacts,
                excluded = group.members,
                initiallyPicked = emptySet(),
                accent = accent,
                onCancel = { showPicker = false },
                onDone = { picked ->
                    showPicker = false
                    if (picked.isNotEmpty()) {
                        scope.launch {
                            var ok = true
                            picked.forEach {
                                if (!Groups.setMember(context, it, group.title, true, groups.orEmpty())) ok = false
                            }
                            if (!ok) MetroToast.show(failed)
                            onChanged()
                        }
                    }
                },
            )
        }
        if (showRename) {
            NameDialog(
                title = stringResource(R.string.groups_rename),
                initial = group.title,
                accent = accent,
                onCancel = { showRename = false },
                onSave = { name ->
                    showRename = false
                    scope.launch {
                        val clash = groups.orEmpty().any {
                            it.groupIds.first() != group.groupIds.first() && it.key == Groups.keyOf(name)
                        }
                        if (clash) {
                            MetroToast.show(resources.getString(R.string.groups_exists, name))
                        } else if (!Groups.rename(context, group, name)) {
                            MetroToast.show(failed)
                        } else {
                            GroupRing.renamed(context, group.key, Groups.keyOf(name))
                        }
                        onChanged()
                    }
                },
            )
        }
        if (confirmDelete) {
            MetroConfirm(
                title = stringResource(R.string.groups_delete_title, group.title),
                message = stringResource(R.string.groups_delete_body),
                confirmLabel = stringResource(R.string.groups_delete),
                cancelLabel = stringResource(R.string.groups_cancel),
                onCancel = { confirmDelete = false },
                onConfirm = {
                    confirmDelete = false
                    scope.launch {
                        if (!Groups.delete(context, group)) MetroToast.show(failed)
                        else GroupRing.removed(context, group.key)
                        onChanged()
                    }
                },
            )
        }
        removing?.let { who ->
            MetroConfirm(
                title = stringResource(R.string.groups_remove_title, who.name, group.title),
                message = null,
                confirmLabel = stringResource(R.string.groups_remove),
                cancelLabel = stringResource(R.string.groups_cancel),
                confirmFill = accent,
                onCancel = { removing = null },
                onConfirm = {
                    removing = null
                    scope.launch {
                        if (!Groups.setMember(context, who.id, group.title, false, groups.orEmpty())) {
                            MetroToast.show(failed)
                        }
                        onChanged()
                    }
                },
            )
        }
    }
}

/** The new-group form: a name, and people to start it with. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NewGroupScreen(
    groups: List<GroupSummary>?,
    contacts: List<ContactItem>,
    accent: Color,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var showPicker by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val failed = stringResource(R.string.groups_failed)
    val created = stringResource(R.string.groups_created)
    val pickedItems = remember(contacts, picked) {
        val byId = contacts.associateBy { it.id }
        picked.mapNotNull { byId[it] }
    }
    val clash = name.isNotBlank() && groups.orEmpty().any { it.key == Groups.keyOf(name) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().hiddenFromAccessibility(showPicker)) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp),
            ) {
                Text(
                    stringResource(R.string.groups_header),
                    color = Metro.Foreground,
                    style = Metro.Type.AppTitle,
                )
                Text(
                    stringResource(R.string.groups_new),
                    color = Metro.Foreground,
                    style = Metro.Type.PageTitle,
                )
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.groups_name), color = Metro.Subtle, style = Metro.Type.Body)
                Spacer(Modifier.height(6.dp))
                MetroTextBox(
                    name, { name = it }, accent,
                    placeholder = stringResource(R.string.groups_name_hint),
                    errorText = if (clash) stringResource(R.string.groups_exists, name.trim()) else null,
                )
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.groups_people_label), color = Metro.Subtle, style = Metro.Type.Body)
                Row(
                    Modifier
                        .padding(vertical = 8.dp)
                        .clickable(role = Role.Button) { showPicker = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, null, tint = Metro.textAccent(accent), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.groups_add_people),
                        color = Metro.textAccent(accent),
                        style = Metro.Type.SubHeader,
                    )
                }
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pickedItems.forEach { ContactTile(it.name, it.photoUri, accent, 56.dp) }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    stringResource(R.string.groups_note),
                    color = Metro.Subtle,
                    style = Metro.Type.Small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Metro.Chrome)
                        .padding(14.dp),
                )
                Spacer(Modifier.height(20.dp))
            }
            if (!showPicker) MetroAppBar(
                actions = listOf(
                    AppBarAction(Icons.Filled.Check, stringResource(R.string.groups_save)) {
                        if (name.isNotBlank() && !busy) {
                            busy = true
                            scope.launch {
                                val ok = Groups.create(context, name, picked, groups.orEmpty())
                                busy = false
                                MetroToast.show(if (ok) created else failed)
                                onDone()
                            }
                        }
                    },
                    AppBarAction(Icons.Filled.Close, stringResource(R.string.groups_cancel)) { onDone() },
                ),
            )
        }
        if (showPicker) {
            PeoplePickerOverlay(
                contacts = contacts,
                excluded = emptySet(),
                initiallyPicked = picked.toSet(),
                accent = accent,
                onCancel = { showPicker = false },
                onDone = { showPicker = false; picked = it.toList() },
            )
        }
    }
}

/**
 * "Add [name] to groups": a tick list of every group, plus "new group…".
 * Nothing is written until "done"; only changed ticks touch the provider.
 */
@Composable
fun AddToGroupsOverlay(
    contactId: Long,
    contactName: String,
    groups: List<GroupSummary>,
    accent: Color,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Group key -> wanted membership, seeded from the current state.
    var wanted by remember {
        mutableStateOf(groups.associate { it.key to (contactId in it.members) })
    }
    // Groups invented here (title by key) — created on "done" if still ticked.
    var fresh by remember { mutableStateOf(emptyMap<String, String>()) }
    var showNew by remember { mutableStateOf(false) }
    val failed = stringResource(R.string.groups_failed)

    MetroOverlay(onBack = onDismiss, background = Metro.Chrome) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 20.dp),
        ) {
            Text(
                stringResource(R.string.groups_add_to, contactName).uppercase(),
                color = Metro.Subtle,
                style = Metro.Type.AppTitle,
            )
            Spacer(Modifier.height(10.dp))
            val rows = groups.map { it.key to it.title } + fresh.toList()
            rows.forEach { (key, title) ->
                val on = wanted[key] == true
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clickable(role = Role.Checkbox) { wanted = wanted + (key to !on) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckBox(on, accent)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        title,
                        color = Metro.Foreground,
                        style = Metro.Type.Large,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                stringResource(R.string.groups_new_ellipsis),
                color = Metro.textAccent(accent),
                style = Metro.Type.Large,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { showNew = true }
                    .padding(vertical = 12.dp),
            )
            Text(
                stringResource(R.string.groups_note),
                color = Metro.Subtle,
                style = Metro.Type.Small,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetroButton(
                    stringResource(R.string.groups_done),
                    Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            var ok = true
                            rows.forEach { (key, title) ->
                                val now = wanted[key] == true
                                val before = groups.firstOrNull { it.key == key }?.members?.contains(contactId) == true
                                if (now != before) {
                                    if (!Groups.setMember(context, contactId, title, now, groups)) ok = false
                                }
                            }
                            if (!ok) MetroToast.show(failed)
                            onChanged()
                            onDismiss()
                        }
                    },
                )
                MetroButton(stringResource(R.string.groups_cancel), Modifier.weight(1f), onClick = onDismiss)
            }
        }
        if (showNew) {
            NameDialog(
                title = stringResource(R.string.groups_new),
                initial = "",
                accent = accent,
                onCancel = { showNew = false },
                onSave = { name ->
                    showNew = false
                    val key = Groups.keyOf(name)
                    if (groups.none { it.key == key } && key !in fresh) {
                        fresh = fresh + (key to name)
                    }
                    wanted = wanted + (key to true)
                },
            )
        }
    }
}
