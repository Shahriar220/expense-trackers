package com.example.expensecalculator.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.MAX_TASK_MINUTES
import com.example.expensecalculator.data.minutesFrom
import com.example.expensecalculator.data.TaskPriority
import com.example.expensecalculator.data.TaskStatus
import com.example.expensecalculator.data.WorkTask
import com.example.expensecalculator.ui.components.AppSheet
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.SheetLabel
import com.example.expensecalculator.util.fullLabel
import java.time.LocalDate

/** Adds a task ([task] null) or edits one. People with a view-only role see it read-only. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TaskSheet(
    book: Book,
    myUid: String?,
    task: WorkTask?,
    defaultDue: LocalDate?,
    onSave: (WorkTask) -> Unit,
    onDelete: (WorkTask) -> Unit,
    onDismiss: () -> Unit,
) {
    val isNew = task == null
    val canEdit = book.canWriteTasks(myUid)
    var title by rememberSaveable { mutableStateOf(task?.title ?: "") }
    var notes by rememberSaveable { mutableStateOf(task?.notes ?: "") }
    var status by rememberSaveable { mutableStateOf(task?.status ?: TaskStatus.TODO) }
    var priority by rememberSaveable { mutableStateOf(task?.priority ?: TaskPriority.MEDIUM) }
    var dueDay by rememberSaveable { mutableStateOf((if (isNew) defaultDue else task?.dueDate)?.toEpochDay()) }
    var assignee by rememberSaveable { mutableStateOf(task?.assignee) }
    var hours by rememberSaveable { mutableStateOf(task?.minutesSpent?.let { (it / 60).takeIf { h -> h > 0 }?.toString() } ?: "") }
    var mins by rememberSaveable { mutableStateOf(task?.minutesSpent?.let { (it % 60).takeIf { m -> m > 0 }?.toString() } ?: "") }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val due = dueDay?.let(LocalDate::ofEpochDay)

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due ?: today).toUtcMillis())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { dueDay = it.utcMillisToDate().toEpochDay() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    if (confirmDelete && task != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete task?") },
            text = { Text("It will be removed for everyone in ${book.name}. You can undo right after.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(task); onDismiss() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    AppSheet(
        title = if (isNew) "New task" else if (canEdit) "Edit task" else "Task",
        subtitle = task?.let { "Added by ${it.createdByName.ifBlank { book.memberName(it.createdBy) }}" },
        onDismiss = onDismiss,
    ) { close ->
        OutlinedTextField(
            title, { title = it.take(200) }, label = { Text("What needs doing?") },
            enabled = canEdit, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            notes, { notes = it.take(2000) }, label = { Text("Notes (optional)") },
            enabled = canEdit, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )

        SheetLabel("Status")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskStatus.entries.forEach { s ->
                FilterChip(status == s, { status = s }, { Text(s.label) }, enabled = canEdit)
            }
        }

        SheetLabel("Priority")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskPriority.entries.forEach { p ->
                FilterChip(
                    priority == p, { priority = p }, { Text(p.label) }, enabled = canEdit,
                    leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(priorityColor(p))) },
                )
            }
        }

        SheetLabel("Due")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(due == null, { dueDay = null }, { Text("No date") }, enabled = canEdit)
            FilterChip(due == today, { dueDay = today.toEpochDay() }, { Text("Today") }, enabled = canEdit)
            FilterChip(due == today.plusDays(1), { dueDay = today.plusDays(1).toEpochDay() }, { Text("Tomorrow") }, enabled = canEdit)
            FilterChip(due == today.plusWeeks(1), { dueDay = today.plusWeeks(1).toEpochDay() }, { Text("In a week") }, enabled = canEdit)
            val custom = due != null && due != today && due != today.plusDays(1) && due != today.plusWeeks(1)
            FilterChip(
                custom, { pickDate = true }, { Text(if (custom) due!!.fullLabel() else "Pick a date") }, enabled = canEdit,
                leadingIcon = { Icon(Icons.Filled.CalendarMonth, null, Modifier.size(FilterChipDefaults.IconSize)) },
            )
        }

        SheetLabel("Time spent (optional)")
        val spent = minutesFrom(hours, mins)
        // Blank or all zeros means "not tracked"; anything else must be a valid amount.
        val timeOk = spent != null || ((hours.toLongOrNull() ?: 0) == 0L && (mins.toLongOrNull() ?: 0) == 0L)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                hours, { v -> hours = v.filter(Char::isDigit).take(4) }, label = { Text("Hours") },
                enabled = canEdit, singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                mins, { v -> mins = v.filter(Char::isDigit).take(4) }, label = { Text("Minutes") },
                enabled = canEdit, singleLine = true, isError = !timeOk, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        if (canEdit) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Quick add: adds to what's there and tidies it into hours and minutes.
                listOf(15 to "+15m", 30 to "+30m", 60 to "+1h").forEach { (add, label) ->
                    AssistChip(
                        onClick = {
                            val total = ((spent ?: 0) + add).coerceAtMost(MAX_TASK_MINUTES)
                            hours = (total / 60).takeIf { it > 0 }?.toString() ?: ""
                            mins = (total % 60).takeIf { it > 0 }?.toString() ?: ""
                        },
                        label = { Text(label) },
                    )
                }
                if (hours.isNotBlank() || mins.isNotBlank()) AssistChip(onClick = { hours = ""; mins = "" }, label = { Text("Clear") })
            }
        }
        if (!timeOk) Text(
            "Up to ${MAX_TASK_MINUTES / 60} hours", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )

        val people = book.memberIds
        if (people.size > 1 || assignee != null) {
            SheetLabel("Assigned to")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(assignee == null, { assignee = null }, { Text("Nobody") }, enabled = canEdit)
                people.forEach { uid ->
                    FilterChip(
                        assignee == uid, { assignee = uid },
                        { Text(if (uid == myUid) "Me" else book.memberName(uid)) }, enabled = canEdit,
                        leadingIcon = { Avatar(book.memberName(uid), 20.dp) },
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (task != null && book.canDeleteTask(myUid, task)) {
                OutlinedButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
            if (canEdit) Button(
                onClick = {
                    onSave(
                        (task ?: WorkTask(id = "", title = "")).copy(
                            title = title, notes = notes, status = status, priority = priority,
                            dueDate = due, assignee = assignee, minutesSpent = spent,
                        )
                    )
                    close()
                },
                enabled = title.isNotBlank() && timeOk,
                modifier = Modifier.weight(1f),
            ) { Text(if (isNew) "Add task" else "Save") }
        }
    }
}
