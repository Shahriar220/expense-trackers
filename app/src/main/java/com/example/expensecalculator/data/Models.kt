package com.example.expensecalculator.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.example.expensecalculator.util.tr

enum class TxType(val key: String) {
    EXPENSE("expense"), INCOME("income"),

    /** Money one person paid another to square up (split books). Not spending. */
    SETTLEMENT("settlement");

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: EXPENSE
    }
}

enum class Frequency(val key: String, private val english: String) {
    DAILY("daily", "Daily"),
    WEEKLY("weekly", "Weekly"),
    MONTHLY("monthly", "Monthly"),
    YEARLY("yearly", "Yearly");

    val label: String get() = tr(english)

    fun next(date: LocalDate): LocalDate = when (this) {
        DAILY -> date.plusDays(1)
        WEEKLY -> date.plusWeeks(1)
        MONTHLY -> date.plusMonths(1)
        YEARLY -> date.plusYears(1)
    }

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: MONTHLY
    }
}

/** How an expense is divided in a split book. */
enum class SplitType(val key: String, private val english: String) {
    /** Divided equally among the selected people (splits = id -> 1.0). */
    EQUAL("equal", "Equally"),
    /** Each person's exact amount (splits = id -> amount). */
    EXACT("exact", "Exact amounts"),
    /** Proportional to shares, e.g. 2 nights vs 1 night (splits = id -> shares). */
    SHARES("shares", "By shares");

    val label: String get() = tr(english)

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: EQUAL
    }
}

/** Anyone an expense can be split with: an app member, or a guest added by name. */
data class Person(val id: String, val name: String, val isGuest: Boolean)

const val GUEST_PREFIX = "guest_"

val PAYMENT_METHODS = listOf("Cash", "Card", "Bank", "Mobile banking", "Other")

data class Member(
    val uid: String,
    val name: String,
    val email: String,
    val photoUrl: String?,
)

/** A shared expense book ("sheet"). Every member sees and edits the same transactions. */
data class Book(
    val id: String,
    val name: String,
    val emoji: String,
    val currency: String,
    val ownerId: String,
    val memberIds: List<String>,
    val members: Map<String, Member>,
    val invitedEmails: List<String>,
    val inviteCode: String,
    val monthlyBudget: Double,
    val categoryBudgets: Map<String, Double>,
    val customCategories: List<Category>,
    /** Splitwise-style book: each expense records who paid and how it's split. */
    val splitMode: Boolean = false,
    /** People without the app (trip friends), id -> name. */
    val guests: Map<String, String> = emptyMap(),
    /** uid -> role. Members missing here joined before roles existed ([Access.LEGACY]). */
    val roles: Map<String, Access> = emptyMap(),
    /** Role waiting for each email invite, keyed by [emailKey]. */
    val inviteRoles: Map<String, Access> = emptyMap(),
    /** Role given to people who join with the invite code. */
    val codeAccess: Access = Access.DEFAULT,
) {
    fun accessOf(uid: String?): Access = when {
        uid == null -> Access.of(Role.VIEWER)
        uid == ownerId -> Access.of(Role.OWNER)
        else -> roles[uid] ?: Access.LEGACY
    }

    fun can(uid: String?, p: Permission) = accessOf(uid).can(p)

    fun inviteAccess(email: String): Access = inviteRoles[emailKey(email)] ?: Access.DEFAULT

    private fun perms(type: TxType) = if (type == TxType.INCOME) Permission.INCOME else Permission.EXPENSE

    fun canAdd(uid: String?, type: TxType) = can(uid, perms(type)[0])

    /** Edit anyone's entries, or your own if you're allowed to add that kind. */
    fun canEdit(uid: String?, tx: Transaction) =
        can(uid, perms(tx.type)[1]) || (tx.createdBy == uid && canAdd(uid, tx.type))

    fun canDelete(uid: String?, tx: Transaction) =
        can(uid, perms(tx.type)[2]) || (tx.createdBy == uid && canAdd(uid, tx.type))

    fun canAddAnything(uid: String?) = canAdd(uid, TxType.EXPENSE) || canAdd(uid, TxType.INCOME)

    // ---- Tasks (firestore.rules: match /tasks) ----

    /** Everyone but view-only members can add tasks and edit any task. */
    fun canWriteTasks(uid: String?) = canAddAnything(uid) || can(uid, Permission.MANAGE_BOOK)

    /** The assignee may always move their own task along, even with a view-only role. */
    fun canSetTaskStatus(uid: String?, task: WorkTask) = canWriteTasks(uid) || (uid != null && task.assignee == uid)

    /** Your own tasks, or anyone's with book management. */
    fun canDeleteTask(uid: String?, task: WorkTask) =
        can(uid, Permission.MANAGE_BOOK) || (task.createdBy == uid && canWriteTasks(uid))

    /** Members first (in join order), then guests. */
    val people: List<Person>
        get() = memberIds.map { Person(it, memberName(it), false) } +
            guests.entries.sortedBy { it.value.lowercase() }.map { Person(it.key, it.value, true) }

    val peopleIds: List<String> get() = people.map { it.id }

    val categories: List<Category> get() = DefaultCategories.all + customCategories

    fun category(id: String?): Category =
        categories.firstOrNull { it.id == id } ?: DefaultCategories.other

    fun memberName(uid: String?): String = members[uid]?.name ?: guests[uid] ?: tr("Someone")

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun from(doc: DocumentSnapshot): Book {
            val rawMembers = doc.get("members") as? Map<String, Map<String, Any?>> ?: emptyMap()
            val rawCatBudgets = doc.get("categoryBudgets") as? Map<String, Any?> ?: emptyMap()
            val rawCustom = doc.get("customCategories") as? List<Map<String, Any?>> ?: emptyList()
            return Book(
                id = doc.id,
                name = doc.getString("name") ?: tr("Untitled"),
                emoji = doc.getString("emoji") ?: "💰",
                currency = doc.getString("currency") ?: "USD",
                ownerId = doc.getString("ownerId") ?: "",
                memberIds = (doc.get("memberIds") as? List<String>) ?: emptyList(),
                members = rawMembers.mapValues { (uid, m) ->
                    Member(
                        uid = uid,
                        name = m["name"] as? String ?: tr("Member"),
                        email = m["email"] as? String ?: "",
                        photoUrl = m["photoUrl"] as? String,
                    )
                },
                invitedEmails = (doc.get("invitedEmails") as? List<String>) ?: emptyList(),
                inviteCode = doc.getString("inviteCode") ?: "",
                monthlyBudget = doc.getDouble("monthlyBudget") ?: 0.0,
                categoryBudgets = rawCatBudgets.mapNotNull { (k, v) ->
                    (v as? Number)?.toDouble()?.let { k to it }
                }.toMap(),
                customCategories = rawCustom.mapNotNull { Category.fromMap(it) },
                splitMode = doc.getBoolean("splitMode") ?: false,
                guests = (doc.get("guests") as? Map<String, Any?>).orEmpty()
                    .mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap(),
                roles = (doc.get("roles") as? Map<String, Any?>).orEmpty()
                    .mapNotNull { (k, v) -> Access.from(v)?.let { k to it } }.toMap(),
                inviteRoles = (doc.get("inviteRoles") as? Map<String, Any?>).orEmpty()
                    .mapNotNull { (k, v) -> Access.from(v)?.let { k to it } }.toMap(),
                codeAccess = Access.from(doc.get("codeAccess")) ?: Access.DEFAULT,
            )
        }
    }
}

data class Transaction(
    val id: String,
    val type: TxType,
    val amount: Double,
    val title: String,
    val categoryId: String,
    val note: String,
    val paymentMethod: String,
    val date: LocalDate,
    val paidBy: String,
    val createdBy: String,
    val createdByName: String,
    val createdAtMillis: Long,
    val recurringId: String?,
    val splitType: SplitType = SplitType.EQUAL,
    /** Empty means "equally among everyone in the book". See [SplitType]. */
    val splits: Map<String, Double> = emptyMap(),
) {
    /** For a settlement: who received the money. */
    val settledTo: String? get() = if (type == TxType.SETTLEMENT) splits.keys.firstOrNull() else null

    fun toMap(): Map<String, Any?> = mapOf(
        "splitType" to splitType.key,
        "splits" to splits,
        "type" to type.key,
        "amount" to amount,
        "title" to title,
        "categoryId" to categoryId,
        "note" to note,
        "paymentMethod" to paymentMethod,
        "date" to date.toTimestamp(),
        "paidBy" to paidBy,
        "createdBy" to createdBy,
        "createdByName" to createdByName,
        "recurringId" to recurringId,
    )

    companion object {
        fun from(doc: DocumentSnapshot): Transaction {
            val createdBy = doc.getString("createdBy") ?: ""
            return Transaction(
                id = doc.id,
                type = TxType.from(doc.getString("type")),
                amount = doc.getDouble("amount") ?: 0.0,
                title = doc.getString("title") ?: "",
                categoryId = doc.getString("categoryId") ?: DefaultCategories.other.id,
                note = doc.getString("note") ?: "",
                paymentMethod = doc.getString("paymentMethod") ?: "Cash",
                date = doc.getTimestamp("date")?.toLocalDate() ?: LocalDate.now(),
                paidBy = doc.getString("paidBy") ?: createdBy,
                createdBy = createdBy,
                createdByName = doc.getString("createdByName") ?: "",
                createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time
                    ?: System.currentTimeMillis(),
                recurringId = doc.getString("recurringId"),
                splitType = SplitType.from(doc.getString("splitType")),
                splits = (doc.get("splits") as? Map<*, *>).orEmpty()
                    .mapNotNull { (k, v) -> (k as? String)?.let { key -> (v as? Number)?.toDouble()?.let { key to it } } }
                    .toMap(),
            )
        }
    }
}

data class RecurringRule(
    val id: String,
    val title: String,
    val amount: Double,
    val type: TxType,
    val categoryId: String,
    val paymentMethod: String,
    val frequency: Frequency,
    val nextDate: LocalDate,
    val active: Boolean,
    val createdBy: String,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "title" to title,
        "amount" to amount,
        "type" to type.key,
        "categoryId" to categoryId,
        "paymentMethod" to paymentMethod,
        "frequency" to frequency.key,
        "nextDate" to nextDate.toTimestamp(),
        "active" to active,
        "createdBy" to createdBy,
    )

    companion object {
        fun from(doc: DocumentSnapshot) = RecurringRule(
            id = doc.id,
            title = doc.getString("title") ?: "",
            amount = doc.getDouble("amount") ?: 0.0,
            type = TxType.from(doc.getString("type")),
            categoryId = doc.getString("categoryId") ?: DefaultCategories.other.id,
            paymentMethod = doc.getString("paymentMethod") ?: "Cash",
            frequency = Frequency.from(doc.getString("frequency")),
            nextDate = doc.getTimestamp("nextDate")?.toLocalDate() ?: LocalDate.now(),
            active = doc.getBoolean("active") ?: true,
            createdBy = doc.getString("createdBy") ?: "",
        )
    }
}

fun LocalDate.toTimestamp(): Timestamp =
    Timestamp(java.util.Date.from(atStartOfDay(ZoneId.systemDefault()).toInstant()))

fun Timestamp.toLocalDate(): LocalDate =
    Instant.ofEpochMilli(toDate().time).atZone(ZoneId.systemDefault()).toLocalDate()
