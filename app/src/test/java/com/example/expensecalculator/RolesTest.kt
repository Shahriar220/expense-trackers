package com.example.expensecalculator

import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Member
import com.example.expensecalculator.data.Permission
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.emailKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RolesTest {
    private fun book(roles: Map<String, Access>) = Book(
        id = "b", name = "Home", emoji = "🏠", currency = "BDT", ownerId = "owner",
        memberIds = listOf("owner", "admin", "member", "contrib", "viewer", "legacy"),
        members = listOf("owner", "admin", "member", "contrib", "viewer", "legacy").associateWith { Member(it, it, "", null) },
        invitedEmails = listOf("new.person@gmail.com"), inviteCode = "ABC123", monthlyBudget = 0.0,
        categoryBudgets = emptyMap(), customCategories = emptyList(), roles = roles,
        inviteRoles = mapOf(emailKey("new.person@gmail.com") to Access.of(Role.VIEWER)),
    )

    private val b = book(
        mapOf(
            "admin" to Access.of(Role.ADMIN), "member" to Access.of(Role.MEMBER),
            "contrib" to Access.of(Role.CONTRIBUTOR), "viewer" to Access.of(Role.VIEWER),
        )
    )

    private fun tx(type: TxType, by: String) =
        Transaction("t", type, 10.0, "", "food", "", "Cash", LocalDate.now(), by, by, "", 0, null)

    @Test fun ownerAndAdminCanDoEverything() {
        Permission.entries.forEach {
            assertTrue(b.can("owner", it))
            assertTrue(b.can("admin", it))
        }
        assertEquals(Role.OWNER, b.accessOf("owner").role)
    }

    @Test fun membersWithoutRoleKeepFullAccess() {
        assertTrue(b.can("legacy", Permission.MANAGE_MEMBERS))
        assertTrue(b.canDelete("legacy", tx(TxType.INCOME, "owner")))
    }

    @Test fun memberHandlesEntriesButNotSettings() {
        assertTrue(b.canEdit("member", tx(TxType.INCOME, "owner")))
        assertTrue(b.canDelete("member", tx(TxType.EXPENSE, "owner")))
        assertFalse(b.can("member", Permission.MANAGE_BOOK))
        assertFalse(b.can("member", Permission.MANAGE_MEMBERS))
    }

    @Test fun contributorChangesOnlyOwnEntries() {
        assertTrue(b.canAdd("contrib", TxType.EXPENSE))
        assertTrue(b.canEdit("contrib", tx(TxType.EXPENSE, "contrib")))
        assertTrue(b.canDelete("contrib", tx(TxType.INCOME, "contrib")))
        assertFalse(b.canEdit("contrib", tx(TxType.EXPENSE, "owner")))
        assertFalse(b.canDelete("contrib", tx(TxType.INCOME, "owner")))
    }

    @Test fun viewerChangesNothingAndSettlementsUseExpensePerms() {
        assertFalse(b.canAddAnything("viewer"))
        assertFalse(b.canEdit("viewer", tx(TxType.EXPENSE, "viewer")))
        val incomeOnly = book(mapOf("member" to Access.custom(setOf(Permission.ADD_INCOME))))
        assertFalse(incomeOnly.canAdd("member", TxType.SETTLEMENT))
        assertTrue(incomeOnly.canAdd("member", TxType.INCOME))
        assertEquals(Role.CUSTOM, incomeOnly.accessOf("member").role)
    }

    @Test fun storedFormIsStableForRuleChecks() {
        // Rules compare these maps exactly, so the order must be fixed regardless of input order.
        val a = Access.custom(setOf(Permission.MANAGE_BOOK, Permission.ADD_INCOME, Permission.ADD_EXPENSE))
        assertEquals(listOf("addExpense", "addIncome", "manageBook"), a.toMap()["perms"])
        assertEquals(a, Access.from(a.toMap()))
        assertEquals(Role.MEMBER, Access.from(Access.DEFAULT.toMap())!!.role)
        assertEquals(Role.VIEWER, b.inviteAccess("New.Person@gmail.com").role)
        assertEquals(Access.DEFAULT, b.inviteAccess("someone@else.com"))
    }
}
