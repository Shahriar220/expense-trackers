package com.example.expensecalculator

import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Member
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.ui.edit.evaluate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AnalyticsTest {
    private val book = Book(
        id = "b", name = "Home", emoji = "🏠", currency = "BDT", ownerId = "a",
        memberIds = listOf("a", "b"),
        members = mapOf("a" to Member("a", "Ahmed", "", null), "b" to Member("b", "Bina", "", null)),
        invitedEmails = emptyList(), inviteCode = "ABC123", monthlyBudget = 1000.0,
        categoryBudgets = mapOf("food" to 300.0), customCategories = emptyList(),
    )

    private fun tx(amount: Double, paidBy: String, type: TxType = TxType.EXPENSE, cat: String = "food", day: Int = 1) =
        Transaction("", type, amount, "", cat, "", "Cash", LocalDate.of(2026, 12, day), paidBy, paidBy, "", 0, null)

    @Test fun summaryAndBudget() {
        val txs = listOf(tx(400.0, "a"), tx(200.0, "b", cat = "transport"), tx(5000.0, "a", TxType.INCOME, "salary"))
        val s = Analytics.summary(txs)
        assertEquals(600.0, s.expense, 0.001)
        assertEquals(4400.0, s.balance, 0.001)
        assertEquals(0.6f, Analytics.budgetStatus(book, txs).ratio, 0.001f)
        val food = Analytics.categoryBudgetStatus(book, txs).first { it.first.id == "food" }.second
        assertEquals(400.0 / 300.0, food.ratio.toDouble(), 0.001)
    }

    @Test fun equalSplitSettlement() {
        val shares = Analytics.memberShares(book, listOf(tx(900.0, "a"), tx(100.0, "b")))
        val settle = Analytics.settlements(shares)
        assertEquals(1, settle.size)
        assertEquals("b", settle[0].fromUid)
        assertEquals("a", settle[0].toUid)
        assertEquals(400.0, settle[0].amount, 0.001)
    }

    @Test fun dailyAndTrend() {
        val m = YearMonth.of(2026, 12)
        val daily = Analytics.dailyExpenses(listOf(tx(10.0, "a", day = 3), tx(5.0, "b", day = 3)), m)
        assertEquals(31, daily.size)
        assertEquals(15.0, daily[2], 0.001)
        assertEquals(6, Analytics.monthlyTrend(emptyList(), m, 6).size)
    }

    @Test fun calculatorInput() {
        assertEquals(155.0, evaluate("120+35")!!, 0.001)
        assertEquals(190.0, evaluate("120+35×2")!!, 0.001)
        assertEquals(12.5, evaluate("25/2")!!, 0.001)
        assertEquals(1250.0, evaluate("1,250")!!, 0.001)
        assertNull(evaluate("abc"))
        assertNull(evaluate("5-10"))
    }
}
