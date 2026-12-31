package com.example.expensecalculator.data

import com.google.firebase.firestore.DocumentSnapshot
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import com.example.expensecalculator.util.tr

/** Where a task is on the board. */
enum class TaskStatus(val key: String, private val english: String) {
    TODO("todo", "To do"),
    DOING("doing", "In progress"),
    DONE("done", "Done");

    val label: String get() = tr(english)

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: TODO
    }
}

enum class TaskPriority(val key: String, private val english: String) {
    LOW("low", "Low"),
    MEDIUM("medium", "Medium"),
    HIGH("high", "High");

    val label: String get() = tr(english)

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

/**
 * A to-do shared with everyone in a book: who does it, by when, and how far along it is.
 * Named WorkTask so it never clashes with Google Play services' Task.
 */
data class WorkTask(
    val id: String,
    val title: String,
    val notes: String = "",
    val status: TaskStatus = TaskStatus.TODO,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val dueDate: LocalDate? = null,
    /** A member's uid, or null when nobody has picked it up. */
    val assignee: String? = null,
    val createdBy: String = "",
    val createdByName: String = "",
    val createdAtMillis: Long = 0,
    /** When it was ticked off; null while open. */
    val completedAt: LocalDate? = null,
    /** Optional: how long has gone into it so far, in minutes. null = not tracked. */
    val minutesSpent: Int? = null,
) {
    val isDone get() = status == TaskStatus.DONE

    fun isOverdue(today: LocalDate) = !isDone && dueDate != null && dueDate.isBefore(today)

    fun toMap(): Map<String, Any?> = mapOf(
        "title" to title,
        "notes" to notes,
        "status" to status.key,
        "priority" to priority.key,
        "dueDate" to dueDate?.toTimestamp(),
        "assignee" to assignee,
        "createdBy" to createdBy,
        "createdByName" to createdByName,
        "completedAt" to completedAt?.toTimestamp(),
        "minutesSpent" to minutesSpent,
    )

    companion object {
        fun from(doc: DocumentSnapshot) = WorkTask(
            id = doc.id,
            title = doc.getString("title") ?: "",
            notes = doc.getString("notes") ?: "",
            status = TaskStatus.from(doc.getString("status")),
            priority = TaskPriority.from(doc.getString("priority")),
            dueDate = doc.getTimestamp("dueDate")?.toLocalDate(),
            assignee = doc.getString("assignee"),
            createdBy = doc.getString("createdBy") ?: "",
            createdByName = doc.getString("createdByName") ?: "",
            createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis(),
            completedAt = doc.getTimestamp("completedAt")?.toLocalDate(),
            minutesSpent = doc.getLong("minutesSpent")?.toInt()?.takeIf { it > 0 },
        )
    }
}

/** Which tasks to show by status. OPEN is "To do" and "In progress" together. */
enum class StatusFilter(private val english: String) {
    OPEN("Open"), TODO("To do"), DOING("In progress"), DONE("Done"), ALL("All");

    val label: String get() = tr(english)

    fun matches(s: TaskStatus) = when (this) {
        OPEN -> s != TaskStatus.DONE
        TODO -> s == TaskStatus.TODO
        DOING -> s == TaskStatus.DOING
        DONE -> s == TaskStatus.DONE
        ALL -> true
    }
}

/** Date filters, all on the due date. */
enum class DueFilter(private val english: String) {
    ANY("Any date"),
    OVERDUE("Overdue"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("This week"),
    NEXT_7_DAYS("Next 7 days"),
    THIS_MONTH("This month"),
    NO_DATE("No date"),
    /** Between [TaskFilter.from] and [TaskFilter.to], both included. */
    RANGE("Pick dates");

    val label: String get() = tr(english)
}

/** Assignee filter values besides a member's uid. */
const val ASSIGNEE_UNASSIGNED = "-"

data class TaskFilter(
    val status: StatusFilter = StatusFilter.OPEN,
    val due: DueFilter = DueFilter.ANY,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    /** null = anyone, [ASSIGNEE_UNASSIGNED], or a uid. */
    val assignee: String? = null,
    val query: String = "",
) {
    val isDefault get() = this == TaskFilter()
}

/** The headings the list is grouped under. */
enum class TaskSection(private val english: String) {
    OVERDUE("Overdue"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("Later this week"),
    LATER("Later"),
    NO_DATE("No due date"),
    DONE("Done");

    val label: String get() = tr(english)
}

/** Filtering, sorting and grouping. Plain functions of their inputs, so they are easy to test. */
object TaskQueries {

    /** First day of the week holding [today]. [firstDay] follows the phone's locale in the app. */
    fun weekStart(today: LocalDate, firstDay: DayOfWeek): LocalDate =
        today.with(TemporalAdjusters.previousOrSame(firstDay))

    fun matchesDue(task: WorkTask, f: TaskFilter, today: LocalDate, firstDay: DayOfWeek): Boolean {
        val d = task.dueDate
        return when (f.due) {
            DueFilter.ANY -> true
            DueFilter.NO_DATE -> d == null
            DueFilter.OVERDUE -> task.isOverdue(today)
            DueFilter.TODAY -> d == today
            DueFilter.TOMORROW -> d == today.plusDays(1)
            DueFilter.THIS_WEEK -> d != null && weekStart(today, firstDay).let { s -> !d.isBefore(s) && d.isBefore(s.plusWeeks(1)) }
            DueFilter.NEXT_7_DAYS -> d != null && !d.isBefore(today) && d.isBefore(today.plusDays(7))
            DueFilter.THIS_MONTH -> d != null && d.year == today.year && d.month == today.month
            DueFilter.RANGE -> d != null && (f.from == null || !d.isBefore(f.from)) && (f.to == null || !d.isAfter(f.to))
        }
    }

    fun matches(task: WorkTask, f: TaskFilter, today: LocalDate, firstDay: DayOfWeek, peopleNames: (String?) -> String = { "" }): Boolean {
        if (!f.status.matches(task.status)) return false
        if (!matchesDue(task, f, today, firstDay)) return false
        when (f.assignee) {
            null -> Unit
            ASSIGNEE_UNASSIGNED -> if (task.assignee != null) return false
            else -> if (task.assignee != f.assignee) return false
        }
        val q = f.query.trim()
        if (q.isNotEmpty() && listOf(task.title, Notes.plain(task.notes), peopleNames(task.assignee))
                .none { it.contains(q, ignoreCase = true) }) return false
        return true
    }

    /**
     * Open work first: overdue, then soonest due, then higher priority, then oldest.
     * Done work after, most recently finished first.
     */
    val order: Comparator<WorkTask> = compareBy<WorkTask> { it.isDone }
        .thenComparator { a, b ->
            if (a.isDone) compareValues(b.completedAt ?: LocalDate.MIN, a.completedAt ?: LocalDate.MIN)
            else compareValues(a.dueDate ?: LocalDate.MAX, b.dueDate ?: LocalDate.MAX)
        }
        .thenByDescending { it.priority.ordinal }
        .thenBy { it.createdAtMillis }

    fun apply(
        tasks: List<WorkTask>, f: TaskFilter, today: LocalDate, firstDay: DayOfWeek,
        peopleNames: (String?) -> String = { "" },
    ): List<WorkTask> = tasks.filter { matches(it, f, today, firstDay, peopleNames) }.sortedWith(order)

    fun section(task: WorkTask, today: LocalDate, firstDay: DayOfWeek): TaskSection {
        val d = task.dueDate
        return when {
            task.isDone -> TaskSection.DONE
            d == null -> TaskSection.NO_DATE
            d.isBefore(today) -> TaskSection.OVERDUE
            d == today -> TaskSection.TODAY
            d == today.plusDays(1) -> TaskSection.TOMORROW
            d.isBefore(weekStart(today, firstDay).plusWeeks(1)) -> TaskSection.THIS_WEEK
            else -> TaskSection.LATER
        }
    }

    /** [tasks] already sorted by [order], grouped in section order. */
    fun grouped(tasks: List<WorkTask>, today: LocalDate, firstDay: DayOfWeek): List<Pair<TaskSection, List<WorkTask>>> =
        tasks.groupBy { section(it, today, firstDay) }.toList().sortedBy { it.first.ordinal }

    /** Time logged across [tasks], in minutes. */
    fun totalMinutes(tasks: List<WorkTask>): Int = tasks.sumOf { it.minutesSpent ?: 0 }

    data class Counts(val open: Int, val dueToday: Int, val overdue: Int, val doneThisWeek: Int)

    fun counts(tasks: List<WorkTask>, today: LocalDate, firstDay: DayOfWeek): Counts {
        val ws = weekStart(today, firstDay)
        return Counts(
            open = tasks.count { !it.isDone },
            dueToday = tasks.count { !it.isDone && it.dueDate == today },
            overdue = tasks.count { it.isOverdue(today) },
            doneThisWeek = tasks.count { it.isDone && it.completedAt?.let { c -> !c.isBefore(ws) } == true },
        )
    }
}

/** Most time a task can log: 1,000 hours, well past anything real. Matches firestore.rules. */
const val MAX_TASK_MINUTES = 60_000

/** 45 → "45m", 120 → "2h", 90 → "1h 30m". */
fun formatMinutes(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> tr("{0}m", m)
        m == 0 -> tr("{0}h", h)
        else -> tr("{0}h {1}m", h, m)
    }
}

/** Hours and minutes typed in the editor → total minutes; null when blank or zero. Bad input is null too. */
fun minutesFrom(hours: String, minutes: String): Int? {
    val h = hours.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
    val m = minutes.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
    if (h < 0 || m < 0) return null
    val total = h * 60L + m
    return total.takeIf { it in 1..MAX_TASK_MINUTES }?.toInt()
}
