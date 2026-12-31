package com.example.expensecalculator.data

import com.example.expensecalculator.util.tr

/**
 * What a member may do in a book. Stored as these keys in Firestore; firestore.rules checks
 * the same keys, so keep the two in step.
 */
enum class Permission(val key: String, private val english: String) {
    ADD_EXPENSE("addExpense", "Add"),
    EDIT_EXPENSE("editExpense", "Edit anyone's"),
    DELETE_EXPENSE("deleteExpense", "Delete anyone's"),
    ADD_INCOME("addIncome", "Add"),
    EDIT_INCOME("editIncome", "Edit anyone's"),
    DELETE_INCOME("deleteIncome", "Delete anyone's"),
    MANAGE_BOOK("manageBook", "Budgets, categories, recurring and book settings"),
    MANAGE_MEMBERS("manageMembers", "Invite people, remove members and change roles");

    val label: String get() = tr(english)

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key }
        val EXPENSE = listOf(ADD_EXPENSE, EDIT_EXPENSE, DELETE_EXPENSE)
        val INCOME = listOf(ADD_INCOME, EDIT_INCOME, DELETE_INCOME)
        val BOOK = listOf(MANAGE_BOOK, MANAGE_MEMBERS)
    }
}

enum class Role(
    val key: String, private val english: String, private val englishDescription: String, val preset: Set<Permission>?,
) {
    OWNER("owner", "Owner", "Created the book. Can do everything, including deleting it.", Permission.entries.toSet()),
    ADMIN("admin", "Admin", "Everything: all entries, budgets and settings, and managing members.", Permission.entries.toSet()),
    MEMBER(
        "member", "Member", "Add, edit and delete any income or expense.",
        (Permission.EXPENSE + Permission.INCOME).toSet(),
    ),
    CONTRIBUTOR(
        "contributor", "Contributor", "Add income and expenses, and change only their own entries.",
        setOf(Permission.ADD_EXPENSE, Permission.ADD_INCOME),
    ),
    VIEWER("viewer", "Viewer", "Can see everything but change nothing.", emptySet()),
    CUSTOM("custom", "Custom", "Pick exactly what they can do.", null);

    val label: String get() = tr(english)
    val description: String get() = tr(englishDescription)

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: CUSTOM

        /** Roles that can be given to someone. */
        val assignable = listOf(ADMIN, MEMBER, CONTRIBUTOR, VIEWER)

        /** The preset with exactly these permissions, or CUSTOM. */
        fun matching(perms: Set<Permission>) = assignable.firstOrNull { it.preset == perms } ?: CUSTOM
    }
}

/** A member's role and resolved permissions. */
data class Access(val role: Role, val perms: Set<Permission>) {
    /** Stored form. Permissions are always written in a fixed order so rules can compare maps. */
    fun toMap(): Map<String, Any> = mapOf(
        "role" to role.key,
        "perms" to Permission.entries.filter { it in perms }.map { it.key },
    )

    fun can(p: Permission) = p in perms

    companion object {
        fun of(role: Role) = Access(role, role.preset.orEmpty())
        fun custom(perms: Set<Permission>) = Access(Role.matching(perms), perms)

        /** Default for invites that don't say otherwise. Must match DEFAULT_ACCESS in firestore.rules. */
        val DEFAULT = of(Role.MEMBER)

        /** Members who joined before roles existed keep full access. Must match LEGACY in firestore.rules. */
        val LEGACY = of(Role.ADMIN)

        fun from(raw: Any?): Access? {
            val m = raw as? Map<*, *> ?: return null
            val perms = (m["perms"] as? List<*>).orEmpty().mapNotNull { Permission.from(it as? String) }.toSet()
            return Access(Role.from(m["role"] as? String), perms)
        }
    }
}

/** Firestore map keys can't contain dots, so invite roles are keyed by the email with dots as commas. */
fun emailKey(email: String) = email.trim().lowercase().replace('.', ',')
