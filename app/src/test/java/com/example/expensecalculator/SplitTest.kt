package com.example.expensecalculator

import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Member
import com.example.expensecalculator.data.SplitType
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Trip book: two app members (Ahmed, Bina) plus a guest without the app (Rafi). */
class SplitTest {
    private val book = Book(
        id = "t", name = "Sylhet trip", emoji = "✈️", currency = "BDT", ownerId = "a",
        memberIds = listOf("a", "b"),
        members = mapOf("a" to Member("a", "Ahmed", "", null), "b" to Member("b", "Bina", "", null)),
        invitedEmails = emptyList(), inviteCode = "ABC123", monthlyBudget = 0.0,
        categoryBudgets = emptyMap(), customCategories = emptyList(),
        splitMode = true, guests = mapOf("guest_r" to "Rafi"),
    )

    private fun tx(
        amount: Double, paidBy: String, splitType: SplitType = SplitType.EQUAL,
        splits: Map<String, Double> = emptyMap(), type: TxType = TxType.EXPENSE,
    ) = Transaction(
        "", type, amount, "", "food", "", "Cash", LocalDate.of(2026, 12, 1), paidBy, paidBy, "", 0, null,
        splitType, splits,
    )

    private fun nets(vararg txs: Transaction) = Analytics.balances(book, txs.toList()).associate { it.id to it.net }

    @Test fun equalSplitIncludesGuestsAndAddsUpExactly() {
        val parts = Analytics.shareOf(tx(100.0, "a"), book.peopleIds)
        assertEquals(setOf("a", "b", "guest_r"), parts.keys)
        assertEquals(100.0, parts.values.sum(), 0.0001)          // 33.34 + 33.33 + 33.33
        assertTrue(parts.values.all { it == 33.33 || it == 33.34 })
    }

    @Test fun equalSplitAmongSelectedPeopleOnly() {
        val n = nets(tx(600.0, "a", splits = mapOf("a" to 1.0, "guest_r" to 1.0)))
        assertEquals(300.0, n["a"]!!, 0.001)
        assertEquals(-300.0, n["guest_r"]!!, 0.001)
        assertEquals(0.0, n["b"]!!, 0.001)
    }

    @Test fun exactAndSharesSplits() {
        val exact = Analytics.shareOf(tx(1000.0, "b", SplitType.EXACT, mapOf("a" to 700.0, "b" to 300.0)), book.peopleIds)
        assertEquals(700.0, exact["a"]!!, 0.001)
        // Hotel: Ahmed 2 nights, Bina 1, Rafi 1 → 3000 split 1500 / 750 / 750
        val shares = Analytics.shareOf(
            tx(3000.0, "a", SplitType.SHARES, mapOf("a" to 2.0, "b" to 1.0, "guest_r" to 1.0)), book.peopleIds,
        )
        assertEquals(1500.0, shares["a"]!!, 0.001)
        assertEquals(750.0, shares["guest_r"]!!, 0.001)
    }

    @Test fun settlementPaymentsCancelDebt() {
        val dinner = tx(900.0, "a") // 300 each → Bina and Rafi owe Ahmed 300
        val paidBack = tx(300.0, "b", SplitType.EXACT, mapOf("a" to 300.0), TxType.SETTLEMENT)
        val n = nets(dinner, paidBack)
        assertEquals(300.0, n["a"]!!, 0.001)
        assertEquals(0.0, n["b"]!!, 0.001)
        assertEquals(-300.0, n["guest_r"]!!, 0.001)
        // Settlements are not spending.
        assertEquals(900.0, Analytics.summary(listOf(dinner, paidBack)).expense, 0.001)
    }

    @Test fun fewestPaymentsAndBalancesSumToZero() {
        val txs = arrayOf(tx(3000.0, "a"), tx(1500.0, "b"), tx(600.0, "guest_r"))
        val n = nets(*txs)
        assertEquals(0.0, n.values.sum(), 0.01)
        val plan = Analytics.settlements(Analytics.balances(book, txs.toList()))
        assertTrue(plan.size <= 2)
        // Applying the plan clears everyone.
        val after = n.toMutableMap()
        plan.forEach { after[it.fromUid] = after[it.fromUid]!! + it.amount; after[it.toUid] = after[it.toUid]!! - it.amount }
        assertTrue(after.values.all { kotlin.math.abs(it) < 0.01 })
    }
}
