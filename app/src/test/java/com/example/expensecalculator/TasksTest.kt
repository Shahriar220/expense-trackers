package com.example.expensecalculator

import com.example.expensecalculator.data.ASSIGNEE_UNASSIGNED
import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.DueFilter
import com.example.expensecalculator.data.Member
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.data.StatusFilter
import com.example.expensecalculator.data.TaskFilter
import com.example.expensecalculator.data.TaskPriority
import com.example.expensecalculator.data.TaskQueries
import com.example.expensecalculator.data.TaskSection
import com.example.expensecalculator.data.TaskStatus
import com.example.expensecalculator.data.WorkTask
import com.example.expensecalculator.data.formatMinutes
import com.example.expensecalculator.data.minutesFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class TasksTest {
    /** Wednesday 16 Dec 2026; weeks start on Monday 14 Dec. */
    private val today = LocalDate.of(2026, 12, 16)
    private val monday = DayOfWeek.MONDAY

    private fun t(id: String, due: LocalDate?, status: TaskStatus = TaskStatus.TODO, priority: TaskPriority = TaskPriority.MEDIUM,
                  assignee: String? = null, created: Long = 0, completed: LocalDate? = null, title: String = id) =
        WorkTask(id, title, status = status, priority = priority, dueDate = due, assignee = assignee,
            createdAtMillis = created, completedAt = completed)

    private val tasks = listOf(
        t("late", today.minusDays(3)),
        t("lateDone", today.minusDays(3), TaskStatus.DONE, completed = today),
        t("today", today, assignee = "ana"),
        t("tomorrow", today.plusDays(1), TaskStatus.DOING),
        t("sunday", LocalDate.of(2026, 12, 20)),
        t("nextMon", LocalDate.of(2026, 12, 21)),
        t("nextMonth", LocalDate.of(2027, 1, 5)),
        t("undated", null, assignee = "bo"),
    )

    private fun ids(f: TaskFilter, first: DayOfWeek = monday) =
        TaskQueries.apply(tasks, f, today, first).map { it.id }.toSet()

    @Test fun `open hides done, done shows only done`() {
        assertFalse("lateDone" in ids(TaskFilter()))
        assertEquals(setOf("lateDone"), ids(TaskFilter(status = StatusFilter.DONE)))
        assertEquals(setOf("tomorrow"), ids(TaskFilter(status = StatusFilter.DOING)))
        assertEquals(tasks.size, ids(TaskFilter(status = StatusFilter.ALL)).size)
    }

    @Test fun `overdue counts only open tasks before today`() {
        assertEquals(setOf("late"), ids(TaskFilter(status = StatusFilter.ALL, due = DueFilter.OVERDUE)))
    }

    @Test fun `today, tomorrow and no date`() {
        assertEquals(setOf("today"), ids(TaskFilter(due = DueFilter.TODAY)))
        assertEquals(setOf("tomorrow"), ids(TaskFilter(due = DueFilter.TOMORROW)))
        assertEquals(setOf("undated"), ids(TaskFilter(due = DueFilter.NO_DATE)))
    }

    @Test fun `this week follows the first day of the week`() {
        // Monday weeks: 14–20 Dec.
        assertEquals(setOf("today", "tomorrow", "sunday"), ids(TaskFilter(due = DueFilter.THIS_WEEK)))
        // Saturday weeks: 12–18 Dec, so the overdue 13th is in and Sunday 20th is next week.
        assertEquals(setOf("late", "today", "tomorrow"), ids(TaskFilter(due = DueFilter.THIS_WEEK), DayOfWeek.SATURDAY))
        // Sunday weeks: 13–19 Dec.
        assertEquals(setOf("late", "today", "tomorrow"), ids(TaskFilter(due = DueFilter.THIS_WEEK), DayOfWeek.SUNDAY))
    }

    @Test fun `next 7 days starts today and skips overdue`() {
        assertEquals(setOf("today", "tomorrow", "sunday", "nextMon"), ids(TaskFilter(due = DueFilter.NEXT_7_DAYS)))
    }

    @Test fun `this month is the calendar month, overdue included`() {
        assertEquals(setOf("late", "today", "tomorrow", "sunday", "nextMon"), ids(TaskFilter(due = DueFilter.THIS_MONTH)))
    }

    @Test fun `date range includes both ends and allows open ends`() {
        val f = TaskFilter(due = DueFilter.RANGE, from = LocalDate.of(2026, 12, 17), to = LocalDate.of(2026, 12, 21))
        assertEquals(setOf("tomorrow", "sunday", "nextMon"), ids(f))
        assertEquals(setOf("nextMon", "nextMonth"), ids(f.copy(to = null, from = LocalDate.of(2026, 12, 21))))
        assertEquals(setOf("late"), ids(f.copy(from = null, to = today.minusDays(1))))
    }

    @Test fun `assignee and search`() {
        assertEquals(setOf("today"), ids(TaskFilter(assignee = "ana")))
        assertEquals(setOf("late", "tomorrow", "sunday", "nextMon", "nextMonth"), ids(TaskFilter(assignee = ASSIGNEE_UNASSIGNED)))
        assertEquals(setOf("sunday"), ids(TaskFilter(query = "SUN")))
        val byName = TaskQueries.apply(tasks, TaskFilter(query = "Bob"), today, monday) { if (it == "bo") "Bob" else "" }
        assertEquals(listOf("undated"), byName.map { it.id })
    }

    @Test fun `filters combine`() {
        assertEquals(emptySet<String>(), ids(TaskFilter(due = DueFilter.TODAY, assignee = ASSIGNEE_UNASSIGNED)))
        assertEquals(setOf("lateDone"), ids(TaskFilter(status = StatusFilter.DONE, due = DueFilter.THIS_MONTH)))
    }

    @Test fun `order puts soonest first, then priority, undated last, done at the end`() {
        val list = listOf(
            t("a", today, priority = TaskPriority.LOW, created = 1),
            t("b", today, priority = TaskPriority.HIGH, created = 2),
            t("c", null),
            t("d", today.minusDays(1)),
            t("e", null, TaskStatus.DONE, completed = today.minusDays(2)),
            t("f", null, TaskStatus.DONE, completed = today),
            t("g", today, priority = TaskPriority.LOW, created = 0),
        )
        assertEquals(listOf("d", "b", "g", "a", "c", "f", "e"), list.sortedWith(TaskQueries.order).map { it.id })
    }

    @Test fun `sections`() {
        fun s(d: LocalDate?, st: TaskStatus = TaskStatus.TODO) = TaskQueries.section(t("x", d, st), today, monday)
        assertEquals(TaskSection.OVERDUE, s(today.minusDays(1)))
        assertEquals(TaskSection.TODAY, s(today))
        assertEquals(TaskSection.TOMORROW, s(today.plusDays(1)))
        assertEquals(TaskSection.THIS_WEEK, s(LocalDate.of(2026, 12, 20)))
        assertEquals(TaskSection.LATER, s(LocalDate.of(2026, 12, 21)))
        assertEquals(TaskSection.NO_DATE, s(null))
        assertEquals(TaskSection.DONE, s(today.minusDays(1), TaskStatus.DONE))
        val groups = TaskQueries.grouped(TaskQueries.apply(tasks, TaskFilter(status = StatusFilter.ALL), today, monday), today, monday)
        assertEquals(TaskSection.entries.toList(), groups.map { it.first })
    }

    @Test fun `counts`() {
        val c = TaskQueries.counts(tasks, today, monday)
        assertEquals(7, c.open)
        assertEquals(1, c.dueToday)
        assertEquals(1, c.overdue)
        assertEquals(1, c.doneThisWeek)
    }

    @Test fun `permissions follow roles, and assignees may tick off their own task`() {
        val b = Book(
            id = "b", name = "Home", emoji = "🏠", currency = "BDT", ownerId = "owner",
            memberIds = listOf("owner", "contrib", "viewer"),
            members = listOf("owner", "contrib", "viewer").associateWith { Member(it, it, "", null) },
            invitedEmails = emptyList(), inviteCode = "", monthlyBudget = 0.0, categoryBudgets = emptyMap(),
            customCategories = emptyList(),
            roles = mapOf("contrib" to Access.of(Role.CONTRIBUTOR), "viewer" to Access.of(Role.VIEWER)),
        )
        val byOwner = WorkTask("1", "Fix tap", createdBy = "owner", assignee = "viewer")
        val byContrib = WorkTask("2", "Buy rice", createdBy = "contrib")
        assertTrue(b.canWriteTasks("contrib"))
        assertFalse(b.canWriteTasks("viewer"))
        assertTrue(b.canSetTaskStatus("viewer", byOwner))
        assertFalse(b.canSetTaskStatus("viewer", byContrib))
        assertTrue(b.canDeleteTask("contrib", byContrib))
        assertFalse(b.canDeleteTask("contrib", byOwner))
        assertTrue(b.canDeleteTask("owner", byContrib))
        assertFalse(b.canDeleteTask("viewer", byOwner))
    }

    @Test fun `time spent formats, parses and adds up`() {
        assertEquals("45m", formatMinutes(45))
        assertEquals("2h", formatMinutes(120))
        assertEquals("1h 30m", formatMinutes(90))
        assertEquals(90, minutesFrom("1", "30"))
        assertEquals(150, minutesFrom("", "150"))
        assertEquals(120, minutesFrom(" 2 ", ""))
        assertEquals(null, minutesFrom("", ""))
        assertEquals(null, minutesFrom("0", "0"))
        assertEquals(null, minutesFrom("1001", "0"))
        assertEquals(null, minutesFrom("x", "5"))
        val list = listOf(WorkTask("a", "a", minutesSpent = 30), WorkTask("b", "b"), WorkTask("c", "c", minutesSpent = 75))
        assertEquals(105, TaskQueries.totalMinutes(list))
    }
}
