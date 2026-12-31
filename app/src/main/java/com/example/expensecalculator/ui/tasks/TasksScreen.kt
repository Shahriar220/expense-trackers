package com.example.expensecalculator.ui.tasks

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.ASSIGNEE_UNASSIGNED
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.DueFilter
import com.example.expensecalculator.data.StatusFilter
import com.example.expensecalculator.data.TaskFilter
import com.example.expensecalculator.data.TaskPriority
import com.example.expensecalculator.data.TaskQueries
import com.example.expensecalculator.data.TaskStatus
import com.example.expensecalculator.data.WorkTask
import com.example.expensecalculator.data.formatMinutes
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.AppLogoLoader
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.EmptyState
import com.example.expensecalculator.ui.theme.LocalMoneyColors
import com.example.expensecalculator.util.fullLabel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import com.example.expensecalculator.util.formatDate
import com.example.expensecalculator.util.localDigits
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

/** The phone's first day of the week, so "This week" means what the user expects. */
internal fun localFirstDay(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

/** "Today", "Tomorrow", "Fri", "12 Dec", "3 days late"… */
internal fun dueLabel(d: LocalDate, today: LocalDate, done: Boolean): String {
    val days = ChronoUnit.DAYS.between(today, d)
    return when {
        days == 0L -> tr("Today")
        days == 1L -> tr("Tomorrow")
        days == -1L -> if (done) tr("Yesterday") else tr("Yesterday · late")
        days < 0 && !done -> trn("{0} day late", "{0} days late", (-days).toInt())
        days in 2..6 -> d.formatDate("EEE")
        d.year == today.year -> d.formatDate("d MMM")
        else -> d.fullLabel()
    }
}

internal fun rangeLabel(from: LocalDate?, to: LocalDate?): String = when {
    from == null -> tr("Pick dates")
    to == null || to == from -> from.formatDate("d MMM")
    else -> "${from.formatDate("d MMM")} – ${to.formatDate("d MMM")}"
}

@Composable
internal fun priorityColor(p: TaskPriority): Color = when (p) {
    TaskPriority.HIGH -> MaterialTheme.colorScheme.error
    TaskPriority.MEDIUM -> LocalMoneyColors.current.warning
    TaskPriority.LOW -> MaterialTheme.colorScheme.outline
}

/** Keeps the filter across rotation and process death. */
private val FilterSaver = listSaver<TaskFilter, Any?>(
    save = { listOf(it.status.name, it.due.name, it.from?.toEpochDay(), it.to?.toEpochDay(), it.assignee, it.query) },
    restore = {
        TaskFilter(
            StatusFilter.valueOf(it[0] as String), DueFilter.valueOf(it[1] as String),
            (it[2] as Long?)?.let(LocalDate::ofEpochDay), (it[3] as Long?)?.let(LocalDate::ofEpochDay),
            it[4] as String?, it[5] as String,
        )
    },
)

/** How many filters differ from the defaults; the search box isn't counted, it's always in view. */
private fun TaskFilter.activeCount() =
    listOf(status != StatusFilter.OPEN, due != DueFilter.ANY, assignee != null).count { it }

private fun TaskFilter.dueLabel() = if (due == DueFilter.RANGE) rangeLabel(from, to) else due.label

private fun Book.assigneeLabel(a: String, myUid: String?) = when (a) {
    ASSIGNEE_UNASSIGNED -> tr("Unassigned")
    myUid -> tr("Assigned to me")
    else -> tr("Assigned to {0}", memberName(a).substringBefore(' '))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(vm: MainViewModel, onBack: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val all by vm.tasks.collectAsStateWithLifecycle()
    val me by vm.user.collectAsStateWithLifecycle()
    val b = book ?: return

    var filter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(TaskFilter()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    // "" = a new task; an id = editing that task; null = no sheet.
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }

    val today = LocalDate.now()
    val firstDay = localFirstDay()
    val tasks = all.orEmpty()
    val names: (String?) -> String = { uid -> if (uid == null) "" else b.memberName(uid) }
    val shown = TaskQueries.apply(tasks, filter, today, firstDay, names)
    val counts = TaskQueries.counts(tasks, today, firstDay)
    val canWrite = b.canWriteTasks(me?.uid)

    editingId?.let { id ->
        val task = if (id.isEmpty()) null else tasks.firstOrNull { it.id == id }
        if (id.isEmpty() || task != null) {
            TaskSheet(
                book = b, myUid = me?.uid, task = task,
                // A new task picks up the date being looked at, so it shows up in the list.
                defaultDue = when (filter.due) {
                    DueFilter.TODAY -> today
                    DueFilter.TOMORROW -> today.plusDays(1)
                    DueFilter.RANGE -> filter.from
                    else -> null
                },
                onSave = vm::saveTask, onDelete = vm::deleteTask, onDismiss = { editingId = null },
            )
        }
    }

    if (showFilters) TaskFilterSheet(
        book = b, myUid = me?.uid, current = filter,
        countFor = { f -> TaskQueries.apply(tasks, f, today, firstDay, names).size },
        onApply = { filter = it }, onDismiss = { showFilters = false },
    )

    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { !listState.canScrollBackward } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Tasks")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            if (canWrite) ExtendedFloatingActionButton(
                onClick = { editingId = "" }, expanded = fabExpanded,
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(tr("New task")) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) { pad ->
        if (all == null) {
            AppLogoLoader(tr("Loading tasks…"))
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SummaryRow(
                    counts, filter.status, filter.due,
                    onOpen = { filter = filter.copy(status = StatusFilter.OPEN, due = DueFilter.ANY) },
                    onToday = { filter = filter.copy(status = StatusFilter.OPEN, due = DueFilter.TODAY) },
                    onOverdue = { filter = filter.copy(status = StatusFilter.OPEN, due = DueFilter.OVERDUE) },
                    onDone = { filter = filter.copy(status = StatusFilter.DONE, due = DueFilter.ANY) },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        filter.query, { filter = filter.copy(query = it) },
                        placeholder = { Text(tr("Search tasks, notes, people…")) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (filter.query.isNotEmpty()) IconButton(onClick = { filter = filter.copy(query = "") }) {
                                Icon(Icons.Filled.Clear, tr("Clear search"))
                            }
                        },
                        singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    val active = filter.activeCount()
                    BadgedBox(badge = { if (active > 0) Badge { Text(localDigits(active)) } }) {
                        FilledTonalIconButton(onClick = { showFilters = true }, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Filled.FilterList, if (active > 0) tr("Filters, {0} on", active) else tr("Filters"))
                        }
                    }
                }
            }
            if (filter.activeCount() > 0) item {
                // What's filtered, each removable with one tap.
                ChipRow {
                    if (filter.status != StatusFilter.OPEN) item {
                        ActiveChip(filter.status.label) { filter = filter.copy(status = StatusFilter.OPEN) }
                    }
                    if (filter.due != DueFilter.ANY) item {
                        ActiveChip(filter.dueLabel()) { filter = filter.copy(due = DueFilter.ANY, from = null, to = null) }
                    }
                    filter.assignee?.let { a ->
                        item { ActiveChip(b.assigneeLabel(a, me?.uid)) { filter = filter.copy(assignee = null) } }
                    }
                    item {
                        TextButton(onClick = { filter = TaskFilter(query = filter.query) }) { Text(tr("Clear all")) }
                    }
                }
            }

            if (shown.isEmpty()) {
                item {
                    if (tasks.isEmpty()) EmptyState(
                        Icons.Filled.TaskAlt, tr("No tasks yet"),
                        tr("Keep track of things to do for {0}: who's doing what and by when. Everyone in the book sees the same list.", b.name),
                    ) else EmptyState(
                        Icons.Filled.TaskAlt, tr("Nothing here"),
                        if (filter.status == StatusFilter.OPEN && filter.due == DueFilter.ANY && filter.assignee == null && filter.query.isBlank())
                            tr("All done. Nice work!") else tr("No tasks match these filters."),
                    )
                }
                return@LazyColumn
            }

            val logged = TaskQueries.totalMinutes(shown)
            if (logged > 0) item {
                Text(
                    trn("{0} task", "{0} tasks", shown.size) + " · " + tr("{0} logged", formatMinutes(logged)),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            TaskQueries.grouped(shown, today, firstDay).forEach { (section, list) ->
                item(key = "h_" + section.name) {
                    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            section.label, style = MaterialTheme.typography.labelLarge,
                            color = if (section == com.example.expensecalculator.data.TaskSection.OVERDUE) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(localDigits(list.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { t ->
                    Box(Modifier.padding(horizontal = 16.dp).animateItem()) {
                        TaskCard(
                            t, b, me?.uid, today,
                            onToggle = {
                                vm.setTaskStatus(t, if (t.isDone) TaskStatus.TODO else TaskStatus.DONE)
                            },
                            onOpen = { editingId = t.id },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun SummaryRow(
    c: TaskQueries.Counts, status: StatusFilter, due: DueFilter,
    onOpen: () -> Unit, onToday: () -> Unit, onOverdue: () -> Unit, onDone: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Stat(tr("Open"), c.open, cs.primary, status == StatusFilter.OPEN && due == DueFilter.ANY, onOpen, Modifier.weight(1f))
        Stat(tr("Due today"), c.dueToday, LocalMoneyColors.current.warning, status == StatusFilter.OPEN && due == DueFilter.TODAY, onToday, Modifier.weight(1f))
        Stat(tr("Overdue"), c.overdue, cs.error, due == DueFilter.OVERDUE, onOverdue, Modifier.weight(1f))
        Stat(tr("Done this wk"), c.doneThisWeek, LocalMoneyColors.current.income, status == StatusFilter.DONE && due == DueFilter.ANY, onDone, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(label: String, value: Int, color: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(MaterialTheme.shapes.large)
            .background(if (selected) color.copy(alpha = 0.16f) else cs.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(localDigits(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TaskCard(t: WorkTask, b: Book, myUid: String?, today: LocalDate, onToggle: () -> Unit, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    AppCard(onClick = onOpen, padding = PaddingValues(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.animateContentSize()) {
            Checkbox(
                checked = t.isDone, onCheckedChange = { onToggle() },
                enabled = b.canSetTaskStatus(myUid, t),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    t.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (t.isDone) TextDecoration.LineThrough else null,
                    color = if (t.isDone) cs.onSurfaceVariant else cs.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(priorityColor(t.priority)))
                    Text(t.priority.label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    t.dueDate?.let { d ->
                        Text(
                            dueLabel(d, today, t.isDone), style = MaterialTheme.typography.labelSmall,
                            color = if (t.isOverdue(today)) cs.error else cs.onSurfaceVariant,
                            fontWeight = if (t.isOverdue(today)) FontWeight.SemiBold else null,
                        )
                    }
                    t.minutesSpent?.let { m ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = tr("Time spent {0}", formatMinutes(m)) },
                        ) {
                            Icon(Icons.Filled.Schedule, null, Modifier.size(12.dp), tint = cs.onSurfaceVariant)
                            Spacer(Modifier.width(3.dp))
                            Text(formatMinutes(m), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                    if (t.status == TaskStatus.DOING) Text(
                        tr("In progress"), style = MaterialTheme.typography.labelSmall, color = cs.primary,
                        modifier = Modifier.clip(CircleShape).background(cs.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (t.notes.isNotBlank()) Text(
                    com.example.expensecalculator.data.Notes.plain(t.notes), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            t.assignee?.let { a ->
                Spacer(Modifier.width(8.dp))
                Avatar(b.memberName(a), 28.dp)
            }
        }
    }
}

internal fun LocalDate.toUtcMillis(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
internal fun Long.utcMillisToDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
