package com.valentinschabschneider.rehminder.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.valentinschabschneider.rehminder.DevicePermissions
import com.valentinschabschneider.rehminder.domain.Agenda
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.domain.toAgenda
import com.valentinschabschneider.rehminder.ui.AppIcons
import com.valentinschabschneider.rehminder.ui.Forest
import com.valentinschabschneider.rehminder.ui.LocalDevice
import com.valentinschabschneider.rehminder.ui.OpenMapButton
import com.valentinschabschneider.rehminder.ui.NotesText
import com.valentinschabschneider.rehminder.ui.reminderSummary
import com.valentinschabschneider.rehminder.ui.rememberNow
import kotlin.time.Instant
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.account
import rehminder.shared.generated.resources.done
import rehminder.shared.generated.resources.home_current_count
import rehminder.shared.generated.resources.home_current_label
import rehminder.shared.generated.resources.home_empty
import rehminder.shared.generated.resources.home_quiet
import rehminder.shared.generated.resources.home_section_anytime
import rehminder.shared.generated.resources.home_section_done
import rehminder.shared.generated.resources.home_section_done_count
import rehminder.shared.generated.resources.home_section_place
import rehminder.shared.generated.resources.home_section_upcoming
import rehminder.shared.generated.resources.later
import rehminder.shared.generated.resources.mark_done
import rehminder.shared.generated.resources.reminder_new

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    permissions: DevicePermissions,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    signedIn: Boolean,
    onAccount: () -> Unit,
) {
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val now = rememberNow()
    val agenda = reminders?.toAgenda(now)
    var showDone by rememberSaveable { mutableStateOf(false) }

    Scaffold(bottomBar = { NewReminderButton(onAdd) }) { padding ->
        if (agenda == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = padding.calculateTopPadding() + 24.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            item { Header(agenda, now, signedIn, onAccount) }
            item { PermissionHint(agenda.open, permissions) }
            items(agenda.current, key = { it.id }) {
                CurrentCard(
                    it,
                    now,
                    onOpen = { onOpen(it.id) },
                    onDone = { viewModel.setDone(it.id, true) },
                    onLater = { viewModel.later(it.id) },
                    Modifier.animateItem(),
                )
            }
            section(Res.string.home_section_upcoming, agenda.upcoming, now, onOpen, viewModel::setDone)
            section(Res.string.home_section_place, agenda.waitingForPlace, now, onOpen, viewModel::setDone)
            section(Res.string.home_section_anytime, agenda.anytime, now, onOpen, viewModel::setDone)
            doneSection(agenda.done, showDone, { showDone = !showDone }, now, onOpen, viewModel::setDone)
        }
    }
}

@Composable
private fun Header(agenda: Agenda, now: Instant, signedIn: Boolean, onAccount: () -> Unit) {
    val count = agenda.current.size
    Column(Modifier.padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                LocalDevice.current.formatDate(now),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AccountButton(signedIn, onAccount)
        }
        Text(
            if (count > 0) {
                pluralStringResource(Res.plurals.home_current_count, count, count)
            } else {
                stringResource(Res.string.home_quiet)
            },
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        if (agenda.open.isEmpty()) {
            Text(
                stringResource(Res.string.home_empty),
                Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Filled once signed in, so the user can see at a glance that reminders sync. */
@Composable
private fun AccountButton(signedIn: Boolean, onClick: () -> Unit) {
    val label = stringResource(Res.string.account)
    val icon = @Composable { Icon(AppIcons.Person, contentDescription = label, Modifier.size(22.dp)) }
    if (signedIn) {
        FilledTonalIconButton(onClick = onClick, Modifier.offset(x = 8.dp)) { icon() }
    } else {
        IconButton(onClick = onClick, Modifier.offset(x = 8.dp)) { icon() }
    }
}

@Composable
private fun CurrentCard(
    reminder: Reminder,
    now: Instant,
    onOpen: () -> Unit,
    onDone: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        shape = RoundedCornerShape(28.dp),
        color = Forest,
        contentColor = Color.White,
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(
                stringResource(Res.string.home_current_label),
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFCFE6D8),
            )
            Text(
                reminder.displayTitle,
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            val summary = reminderSummary(reminder, now)
            if (summary.isNotEmpty()) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Bell, contentDescription = null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(summary)
                }
            }
            if (reminder.notes.isNotBlank()) {
                NotesText(
                    reminder.notes.trim(),
                    Modifier.padding(top = 12.dp),
                    color = Color(0xFFCFE6D8),
                    linkColor = Color.White,
                    maxLines = 4,
                )
            }
            if (reminder.place != null) {
                OpenMapButton(reminder.place, Modifier.padding(top = 4.dp), Color.White)
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onDone,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Forest),
                ) { Text(stringResource(Res.string.done), style = MaterialTheme.typography.titleMedium) }
                OutlinedButton(
                    onClick = onLater,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) { Text(stringResource(Res.string.later), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

private fun LazyListScope.section(
    title: StringResource,
    reminders: List<Reminder>,
    now: Instant,
    onOpen: (String) -> Unit,
    onDoneChange: (String, Boolean) -> Unit,
) {
    if (reminders.isEmpty()) return
    item(key = title.key) {
        Text(
            stringResource(title),
            Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(reminders, key = { it.id }) {
        ReminderRow(it, now, { onOpen(it.id) }, { done -> onDoneChange(it.id, done) }, Modifier.animateItem())
    }
}

/** Done reminders stay hidden behind a "Done (n)" header until the user taps it. */
private fun LazyListScope.doneSection(
    reminders: List<Reminder>,
    expanded: Boolean,
    onToggle: () -> Unit,
    now: Instant,
    onOpen: (String) -> Unit,
    onDoneChange: (String, Boolean) -> Unit,
) {
    if (reminders.isEmpty()) return
    item(key = Res.string.home_section_done.key) {
        val rotation by animateFloatAsState(if (expanded) 180f else 0f)
        Row(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 8.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.home_section_done_count, reminders.size),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                AppIcons.ChevronDown,
                contentDescription = null,
                Modifier.size(20.dp).rotate(rotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!expanded) return
    items(reminders, key = { it.id }) {
        ReminderRow(it, now, { onOpen(it.id) }, { done -> onDoneChange(it.id, done) }, Modifier.animateItem())
    }
}

@Composable
private fun ReminderRow(
    reminder: Reminder,
    now: Instant,
    onOpen: () -> Unit,
    onDoneChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (reminder.place != null) AppIcons.Pin else AppIcons.Clock,
                contentDescription = null,
                Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                reminder.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                textDecoration = if (reminder.isDone) TextDecoration.LineThrough else null,
            )
            val summary = if (reminder.isDone) "" else reminderSummary(reminder, now)
            if (summary.isNotEmpty()) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val label = stringResource(Res.string.mark_done, reminder.displayTitle)
        OutlinedIconToggleButton(
            modifier = Modifier.semantics { contentDescription = label },
            checked = reminder.isDone,
            onCheckedChange = onDoneChange,
            colors = IconButtonDefaults.outlinedIconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            border = if (reminder.isDone) null else BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        ) {
            Icon(
                AppIcons.Check,
                contentDescription = null,
                Modifier.size(20.dp).alpha(if (reminder.isDone) 1f else 0f),
            )
        }
    }
}

@Composable
private fun NewReminderButton(onAdd: () -> Unit) {
    FilledTonalButton(
        onClick = onAdd,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = RoundedCornerShape(20.dp),
    ) {
        Icon(AppIcons.Plus, contentDescription = null, Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(Res.string.reminder_new), style = MaterialTheme.typography.titleMedium)
    }
}
