package com.example.expensecalculator.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.data.ASSIGNEE_UNASSIGNED
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.DueFilter
import com.example.expensecalculator.data.StatusFilter
import com.example.expensecalculator.data.TaskFilter
import com.example.expensecalculator.ui.components.AppSheet
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.SheetLabel
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

/** A filter that is on, shown under the search box; tapping it turns it off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActiveChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true, onClick = onRemove, label = { Text(label) },
        trailingIcon = { Icon(Icons.Filled.Close, tr("Remove {0}", label), Modifier.size(InputChipDefaults.IconSize)) },
    )
}

/**
 * Status, due date and person filters. Changes stay in the sheet until "Show N tasks",
 * which shows how many tasks the choice leaves before applying it.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TaskFilterSheet(
    book: Book,
    myUid: String?,
    current: TaskFilter,
    countFor: (TaskFilter) -> Int,
    onApply: (TaskFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(current) }
    var pickRange by rememberSaveable { mutableStateOf(false) }

    if (pickRange) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = draft.from?.toUtcMillis(),
            initialSelectedEndDateMillis = draft.to?.toUtcMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { pickRange = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedStartDateMillis?.let { s ->
                            draft = draft.copy(
                                due = DueFilter.RANGE, from = s.utcMillisToDate(),
                                to = (state.selectedEndDateMillis ?: s).utcMillisToDate(),
                            )
                        }
                        pickRange = false
                    },
                    enabled = state.selectedStartDateMillis != null,
                ) { Text(tr("OK")) }
            },
            dismissButton = { TextButton(onClick = { pickRange = false }) { Text(tr("Cancel")) } },
        ) {
            DateRangePicker(
                state, Modifier.weight(1f),
                title = { Text(tr("Due between"), Modifier.padding(start = 24.dp, top = 16.dp)) },
            )
        }
    }

    AppSheet(title = tr("Filter tasks"), onDismiss = onDismiss) { close ->
        SheetLabel(tr("Status"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusFilter.entries.forEach { s ->
                FilterChip(draft.status == s, { draft = draft.copy(status = s) }, { Text(s.label) })
            }
        }

        SheetLabel(tr("Due date"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DueFilter.entries.filter { it != DueFilter.RANGE }.forEach { d ->
                FilterChip(draft.due == d, { draft = draft.copy(due = d, from = null, to = null) }, { Text(d.label) })
            }
            val ranged = draft.due == DueFilter.RANGE
            FilterChip(
                ranged, { pickRange = true },
                { Text(if (ranged) rangeLabel(draft.from, draft.to) else tr("Pick dates…")) },
                leadingIcon = { Icon(Icons.Filled.CalendarMonth, null, Modifier.size(FilterChipDefaults.IconSize)) },
            )
        }

        if (book.memberIds.size > 1) {
            SheetLabel(tr("Assigned to"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(draft.assignee == null, { draft = draft.copy(assignee = null) }, { Text(tr("Anyone")) })
                myUid?.let { FilterChip(draft.assignee == it, { draft = draft.copy(assignee = it) }, { Text(tr("Me")) }) }
                book.memberIds.filter { it != myUid }.forEach { uid ->
                    FilterChip(
                        draft.assignee == uid, { draft = draft.copy(assignee = uid) },
                        { Text(book.memberName(uid).substringBefore(' ')) },
                        leadingIcon = { Avatar(book.memberName(uid), 20.dp) },
                    )
                }
                FilterChip(
                    draft.assignee == ASSIGNEE_UNASSIGNED, { draft = draft.copy(assignee = ASSIGNEE_UNASSIGNED) },
                    { Text(tr("Unassigned")) },
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { draft = TaskFilter(query = draft.query) }) { Text(tr("Reset")) }
            val n = countFor(draft)
            Button(onClick = { onApply(draft); close() }, modifier = Modifier.weight(1f)) {
                Text(trn("Show {0} task", "Show {0} tasks", n))
            }
        }
    }
}
