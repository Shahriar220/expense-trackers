package com.example.expensecalculator.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.expensecalculator.container
import com.example.expensecalculator.assistant.DraftEntry
import com.example.expensecalculator.data.AppSettings
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Permission
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.data.Category
import com.example.expensecalculator.data.GUEST_PREFIX
import com.example.expensecalculator.data.PersonBalance
import com.example.expensecalculator.data.SplitType
import com.example.expensecalculator.data.RecurringRule
import com.example.expensecalculator.data.ThemeMode
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.TaskStatus
import com.example.expensecalculator.data.WorkTask
import com.example.expensecalculator.data.displayNameOrEmail
import com.example.expensecalculator.notifications.BudgetAlerts
import com.example.expensecalculator.notifications.WorkScheduler
import com.example.expensecalculator.util.CsvExporter
import com.example.expensecalculator.util.formatMoney
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import com.example.expensecalculator.util.msg
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

data class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

/** How many months of history are kept live for charts and trends. */
private const val TREND_MONTHS = 6L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val c = app.container
    val firebaseReady = c.firebaseReady

    private val sessionStart = System.currentTimeMillis()
    private val announced = mutableSetOf<String>()

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val settings: StateFlow<AppSettings?> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val user: StateFlow<FirebaseUser?> =
        (if (firebaseReady) c.auth.userFlow else flowOf(null))
            .stateIn(viewModelScope, SharingStarted.Eagerly, if (firebaseReady) c.auth.currentUser else null)

    /** null while loading. */
    val books: StateFlow<List<Book>?> = user.flatMapLatest { u ->
        if (u == null) flowOf(null) else c.books.observeMyBooks(u.uid).map<List<Book>, List<Book>?> { it }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val emailChecks = MutableStateFlow(0)

    /** Whether this account's email address is confirmed; null while checking. */
    val emailConfirmed: StateFlow<Boolean?> = combine(user, emailChecks) { u, _ -> u }
        .mapLatest<FirebaseUser?, Boolean?> { u -> u?.let { c.auth.emailConfirmed(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val invites: StateFlow<List<Book>> = combine(user, emailConfirmed) { u, ok -> u?.email.takeIf { ok == true } }.flatMapLatest { email ->
        if (email.isNullOrBlank()) flowOf(emptyList()) else c.books.observeInvites(email)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val currentBook: StateFlow<Book?> = combine(books, settings) { list, s ->
        list?.firstOrNull { it.id == s?.currentBookId } ?: list?.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month

    /** Transactions for the selected month and the months before it (for trends). */
    val rangeTxs: StateFlow<List<Transaction>?> = combine(
        currentBook.map { it?.id }.distinctUntilChanged(), _month
    ) { id, m -> id to m }.flatMapLatest { (id, m) ->
        if (id == null) flowOf(null)
        else c.transactions.observeRange(
            id, m.minusMonths(TREND_MONTHS - 1).atDay(1), m.plusMonths(1).atDay(1)
        ).map<List<Transaction>, List<Transaction>?> { it }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val monthTxs: StateFlow<List<Transaction>> = combine(rangeTxs, _month) { txs, m ->
        txs.orEmpty().filter { YearMonth.from(it.date) == m }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** All-time transactions, loaded only for split books (balances never reset monthly). */
    val allTxs: StateFlow<List<Transaction>?> = currentBook
        .map { b -> b?.takeIf { it.splitMode }?.id }.distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else c.transactions.observeAll(id).map<List<Transaction>, List<Transaction>?> { it }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Everyone's balance in the current split book. */
    val balances: StateFlow<List<PersonBalance>> = combine(currentBook, allTxs) { b, txs ->
        if (b == null || !b.splitMode || txs == null) emptyList() else Analytics.balances(b, txs)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rules: StateFlow<List<RecurringRule>> = currentBook.map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.transactions.observeRules(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The current book's tasks; null while loading. */
    val tasks: StateFlow<List<WorkTask>?> = currentBook.map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else c.tasks.observe(id).map<List<WorkTask>, List<WorkTask>?> { it }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Post due recurring transactions whenever the active book changes.
        currentBook.map { it?.id }.distinctUntilChanged().filterNotNull().onEach { id ->
            val u = user.value ?: return@onEach
            if (currentBook.value?.canAddAnything(u.uid) != true) return@onEach
            val posted = runCatching { c.transactions.processDueRules(id, u.uid, u.displayNameOrEmail) }
                .getOrDefault(emptyList())
            if (posted.isNotEmpty()) send(tr("Added recurring: {0}", posted.joinToString()))
        }.launchIn(viewModelScope)

        // In-app heads-up when another member adds something while the app is open.
        rangeTxs.filterNotNull().onEach { txs ->
            val me = user.value?.uid ?: return@onEach
            val book = currentBook.value ?: return@onEach
            val fresh = txs.filter {
                it.createdBy != me && it.createdAtMillis > sessionStart && announced.add(it.id)
            }
            fresh.firstOrNull()?.let { t ->
                val more = if (fresh.size > 1) " " + tr("(+{0} more)", fresh.size - 1) else ""
                send(tr("{0} added {1} · {2}", t.createdByName, t.title.ifBlank { book.category(t.categoryId).label },
                    formatMoney(t.amount, book.currency)) + more)
            }
            c.settings.setLastCheck(book.id, System.currentTimeMillis())
        }.launchIn(viewModelScope)

        // Budget alerts while the app is in use.
        combine(currentBook.filterNotNull(), rangeTxs.filterNotNull()) { b, txs -> b to txs }
            .debounce(1500)
            .onEach { (b, txs) ->
                val now = YearMonth.now()
                BudgetAlerts.check(getApplication(), c.settings, b, txs.filter { YearMonth.from(it.date) == now })
            }.launchIn(viewModelScope)

        if (firebaseReady) viewModelScope.launch { c.auth.registerFcmToken() }
    }

    private fun send(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        _messages.trySend(UiMessage(text, actionLabel, action))
    }

    private fun launchCatching(successMsg: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                successMsg?.let { send(it) }
            } catch (e: Exception) {
                send(e.localizedMessage ?: tr("Something went wrong"))
            }
        }
    }

    // ---- Permissions ----

    /** The signed-in user's role in the current book. */
    val myAccess: StateFlow<Access> = combine(currentBook, user) { b, u ->
        b?.accessOf(u?.uid) ?: Access.of(Role.VIEWER)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Access.of(Role.VIEWER))

    /** True if allowed; otherwise explains why not and returns false. */
    private fun allowed(p: Permission, what: String): Boolean {
        val b = currentBook.value ?: return false
        if (b.can(user.value?.uid, p)) return true
        send(tr("Your role ({0}) can't {1}. Ask an admin.", b.accessOf(user.value?.uid).role.label, what))
        return false
    }

    // ---- Navigation state ----

    fun setMonth(m: YearMonth) { _month.value = m }
    fun shiftMonth(delta: Long) { _month.value = _month.value.plusMonths(delta) }

    fun selectBook(id: String) = launchCatching { c.settings.setCurrentBook(id) }

    // ---- Transactions ----

    /** The assistant's prepared entry, picked up once by the Add form. */
    private var pendingDraft: DraftEntry? = null

    fun openDraft(draft: DraftEntry) { pendingDraft = draft }

    fun takeDraft(): DraftEntry? = pendingDraft.also { pendingDraft = null }

    val assistant get() = c.assistant

    fun findTransaction(id: String): Transaction? =
        rangeTxs.value?.firstOrNull { it.id == id } ?: allTxs.value?.firstOrNull { it.id == id }

    fun saveTransaction(
        existing: Transaction?, type: TxType, amount: Double, title: String, categoryId: String,
        note: String, paymentMethod: String, date: LocalDate, paidBy: String,
        splitType: SplitType = SplitType.EQUAL, splits: Map<String, Double> = emptyMap(),
    ) {
        val u = user.value ?: return
        val book = currentBook.value ?: return
        val ok = if (existing == null) book.canAdd(u.uid, type)
        else book.canEdit(u.uid, existing) && book.canAdd(u.uid, type).let { it || existing.type == type }
        if (!ok) {
            val role = book.accessOf(u.uid).role.label
            send(if (existing == null) tr("Your role ({0}) can't add this. Ask an admin.", role) else tr("Your role ({0}) can't change this. Ask an admin.", role))
            return
        }
        val tx = Transaction(
            id = existing?.id ?: "", type = type, amount = amount, title = title.trim(),
            categoryId = categoryId, note = note.trim(), paymentMethod = paymentMethod, date = date,
            paidBy = paidBy, createdBy = existing?.createdBy ?: u.uid,
            createdByName = existing?.createdByName ?: u.displayNameOrEmail,
            createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
            recurringId = existing?.recurringId,
            splitType = splitType, splits = splits,
        )
        c.transactions.save(book.id, tx, u.uid)
        if (YearMonth.from(date) != _month.value && existing == null) _month.value = YearMonth.from(date)
        send(
            when {
                existing != null -> tr("Updated")
                book.memberIds.size > 1 -> trn("Saved · shared with {0} other member", "Saved · shared with {0} other members", book.memberIds.size - 1)
                else -> tr("Saved")
            }
        )
    }

    fun deleteTransaction(tx: Transaction) {
        val book = currentBook.value ?: return
        if (!book.canDelete(user.value?.uid, tx)) {
            send(tr("Your role ({0}) can't delete this. Ask an admin.", book.accessOf(user.value?.uid).role.label))
            return
        }
        c.transactions.delete(book.id, tx.id)
        send(tr("Deleted “{0}”", tx.title.ifBlank { book.category(tx.categoryId).label }), tr("Undo")) {
            c.transactions.restore(book.id, tx)
        }
    }

    // ---- Splitting ----

    /** Records that [from] paid [to] back. Shows up in balances, not in spending. */
    fun recordSettlement(from: String, to: String, amount: Double, method: String, note: String = "") {
        val u = user.value ?: return
        val book = currentBook.value ?: return
        if (from == to || amount <= 0) return
        if (!allowed(Permission.ADD_EXPENSE, tr("record payments"))) return
        val tx = Transaction(
            id = "", type = TxType.SETTLEMENT, amount = amount,
            // Saved in English like the web app does; screens build their own text from paidBy and splits.
            title = "${book.memberName(from)} paid ${book.memberName(to)}",
            categoryId = "other", note = note.trim(), paymentMethod = method, date = LocalDate.now(),
            paidBy = from, createdBy = u.uid, createdByName = u.displayNameOrEmail,
            createdAtMillis = System.currentTimeMillis(), recurringId = null,
            splitType = SplitType.EXACT, splits = mapOf(to to amount),
        )
        val id = c.transactions.save(book.id, tx, u.uid)
        send(tr("Recorded: {0} paid {1} {2}", book.memberName(from), book.memberName(to), formatMoney(amount, book.currency)), tr("Undo")) {
            c.transactions.delete(book.id, id)
        }
    }

    fun addGuest(name: String) = if (!allowed(Permission.MANAGE_BOOK, tr("add people"))) Unit else launchCatching(tr("{0} added", name)) {
        val b = currentBook.value ?: return@launchCatching
        val id = GUEST_PREFIX + java.util.UUID.randomUUID().toString().take(8)
        c.books.updateBook(b.id, mapOf("guests.$id" to name.trim()))
    }

    fun renameGuest(id: String, name: String) = launchCatching {
        val b = currentBook.value ?: return@launchCatching
        c.books.updateBook(b.id, mapOf("guests.$id" to name.trim()))
    }

    fun removeGuest(id: String) = if (!allowed(Permission.MANAGE_BOOK, tr("remove people"))) Unit else launchCatching {
        val b = currentBook.value ?: return@launchCatching
        val used = c.transactions.getAll(b.id).any { it.paidBy == id || it.splits.containsKey(id) }
        if (used) {
            send(tr("{0} is part of some expenses. Remove them from those first.", b.memberName(id)))
            return@launchCatching
        }
        c.books.updateBook(b.id, mapOf("guests.$id" to com.google.firebase.firestore.FieldValue.delete()))
        send(tr("{0} removed", b.memberName(id)))
    }

    fun setSplitMode(on: Boolean) = updateBook(
        mapOf("splitMode" to on), if (on) tr("Split expenses turned on") else tr("Split expenses turned off"),
    )

    fun exportCsv(context: Context, allTime: Boolean) = launchCatching {
        val book = currentBook.value ?: return@launchCatching
        val txs = if (allTime) c.transactions.getAll(book.id) else monthTxs.value
        if (txs.isEmpty()) {
            send(tr("Nothing to export")); return@launchCatching
        }
        CsvExporter.share(context, book, txs, if (allTime) "all" else _month.value.toString())
    }

    // ---- Books & sharing ----

    fun createBook(
        name: String, emoji: String, currency: String, splitMode: Boolean,
        invites: List<Pair<String, Access>> = emptyList(),
    ) = launchCatching(if (invites.isEmpty()) tr("Book created") else trn("Book created · {0} invite sent", "Book created · {0} invites sent", invites.size)) {
        val u = user.value ?: return@launchCatching
        val id = c.books.createBook(u, name, emoji, currency, splitMode)
        invites.forEach { (email, access) -> c.books.inviteEmail(id, email, access) }
        c.settings.setCurrentBook(id)
    }

    fun updateBook(fields: Map<String, Any?>, msg: String? = tr("Saved")) =
        if (!allowed(Permission.MANAGE_BOOK, tr("change book settings"))) Unit else launchCatching(msg) {
        val b = currentBook.value ?: return@launchCatching
        c.books.updateBook(b.id, fields)
    }

    fun joinWithCode(code: String, onDone: () -> Unit = {}) = launchCatching {
        val u = user.value ?: return@launchCatching
        val id = c.books.joinWithCode(u, code)
        c.settings.setCurrentBook(id)
        send(tr("Joined! You now share this book."))
        onDone()
    }

    fun acceptInvite(book: Book) = launchCatching(tr("Joined {0}", book.name)) {
        val u = user.value ?: return@launchCatching
        c.books.acceptInvite(u, book)
        c.settings.setCurrentBook(book.id)
    }

    fun declineInvite(book: Book) = launchCatching(tr("Invite declined")) {
        val u = user.value ?: return@launchCatching
        c.books.declineInvite(u, book.id)
    }

    fun sendConfirmation() = launchCatching {
        val u = user.value ?: return@launchCatching
        c.auth.sendConfirmation()
        send(tr("Email sent to {0}. Open the link in it, then come back here.", u.email.orEmpty()))
    }

    fun checkConfirmation() = launchCatching {
        val u = user.value ?: return@launchCatching
        val ok = c.auth.emailConfirmed(u)
        if (ok) emailChecks.value++
        send(if (ok) tr("Email confirmed") else tr("Not confirmed yet. Open the link in the email first."))
    }

    fun inviteEmail(email: String, access: Access) =
        if (!allowed(Permission.MANAGE_MEMBERS, tr("invite people"))) Unit
        else launchCatching(tr("Invited {0} as {1}", email, access.role.label)) {
            val b = currentBook.value ?: return@launchCatching
            c.books.inviteEmail(b.id, email, access)
        }

    fun setInviteAccess(email: String, access: Access) =
        if (!allowed(Permission.MANAGE_MEMBERS, tr("change roles"))) Unit
        else launchCatching(tr("{0} will join as {1}", email, access.role.label)) {
            val b = currentBook.value ?: return@launchCatching
            c.books.setInviteAccess(b.id, email, access)
        }

    fun setCodeAccess(access: Access) =
        if (!allowed(Permission.MANAGE_MEMBERS, tr("change roles"))) Unit
        else launchCatching(tr("People joining with the code become {0}", access.role.label)) {
            val b = currentBook.value ?: return@launchCatching
            c.books.setCodeAccess(b, access)
        }

    fun setMemberAccess(uid: String, access: Access) =
        if (!allowed(Permission.MANAGE_MEMBERS, tr("change roles"))) Unit else launchCatching {
            val b = currentBook.value ?: return@launchCatching
            if (uid == b.ownerId) { send(tr("The owner always has full access.")); return@launchCatching }
            c.books.setMemberAccess(b.id, uid, access)
            send(tr("{0} is now {1}", b.memberName(uid), access.role.label))
        }

    fun cancelInvite(email: String) = if (!allowed(Permission.MANAGE_MEMBERS, tr("cancel invites"))) Unit else launchCatching {
        val b = currentBook.value ?: return@launchCatching
        c.books.cancelInvite(b.id, email)
    }

    fun regenerateCode() = if (!allowed(Permission.MANAGE_MEMBERS, tr("change the invite code"))) Unit else launchCatching(tr("New invite code created")) {
        currentBook.value?.let { c.books.regenerateCode(it) }
    }

    fun removeMember(uid: String) = if (!allowed(Permission.MANAGE_MEMBERS, tr("remove members"))) Unit else launchCatching(tr("Member removed")) {
        val b = currentBook.value ?: return@launchCatching
        c.books.removeMember(b.id, uid)
    }

    fun leaveBook() = launchCatching(tr("You left the book")) {
        val b = currentBook.value ?: return@launchCatching
        val u = user.value ?: return@launchCatching
        c.books.removeMember(b.id, u.uid)
        c.settings.setCurrentBook(null)
    }

    fun deleteBook() = launchCatching(tr("Book deleted")) {
        val b = currentBook.value ?: return@launchCatching
        c.books.deleteBook(b)
        c.settings.setCurrentBook(null)
    }

    // ---- Budgets & categories ----

    fun setMonthlyBudget(amount: Double) = updateBook(mapOf("monthlyBudget" to amount), tr("Budget updated"))

    fun setCategoryBudget(categoryId: String, amount: Double?) =
        if (!allowed(Permission.MANAGE_BOOK, tr("change budgets"))) Unit else launchCatching {
        val b = currentBook.value ?: return@launchCatching
        c.books.setCategoryBudget(b.id, categoryId, amount)
    }

    fun saveCustomCategory(cat: Category) =
        if (!allowed(Permission.MANAGE_BOOK, tr("change categories"))) Unit else launchCatching(tr("Category saved")) {
        val b = currentBook.value ?: return@launchCatching
        val list = b.customCategories.filter { it.id != cat.id } + cat
        c.books.saveCustomCategories(b.id, list)
    }

    fun deleteCustomCategory(cat: Category) =
        if (!allowed(Permission.MANAGE_BOOK, tr("change categories"))) Unit else launchCatching(tr("Category deleted")) {
        val b = currentBook.value ?: return@launchCatching
        c.books.saveCustomCategories(b.id, b.customCategories.filter { it.id != cat.id })
    }

    // ---- Recurring ----

    fun saveRule(rule: RecurringRule) {
        val b = currentBook.value ?: return
        if (!allowed(Permission.MANAGE_BOOK, tr("set up recurring transactions"))) return
        val u = user.value ?: return
        c.transactions.saveRule(b.id, rule.copy(createdBy = rule.createdBy.ifBlank { u.uid }))
        send(tr("Recurring transaction saved"))
        launchCatching {
            val posted = c.transactions.processDueRules(b.id, u.uid, u.displayNameOrEmail)
            if (posted.isNotEmpty()) send(tr("Added due: {0}", posted.joinToString()))
        }
    }

    fun deleteRule(rule: RecurringRule) {
        val b = currentBook.value ?: return
        if (!allowed(Permission.MANAGE_BOOK, tr("change recurring transactions"))) return
        c.transactions.deleteRule(b.id, rule.id)
        send(tr("Recurring transaction removed"))
    }

    // ---- Tasks ----

    private fun cantTasks(b: Book, why: String) = send(tr(why, b.accessOf(user.value?.uid).role.label))

    fun saveTask(task: WorkTask) {
        val u = user.value ?: return
        val b = currentBook.value ?: return
        if (!b.canWriteTasks(u.uid)) return cantTasks(b, msg("Your role ({0}) can't change tasks. Ask an admin."))
        val existing = tasks.value?.firstOrNull { it.id == task.id }
        // Keep completedAt in step with the status, whichever way it changed.
        val completedAt = when {
            task.status != TaskStatus.DONE -> null
            existing?.status == TaskStatus.DONE -> existing.completedAt ?: LocalDate.now()
            else -> LocalDate.now()
        }
        val toSave = task.copy(
            title = task.title.trim(), notes = task.notes.trim(), completedAt = completedAt,
            createdBy = existing?.createdBy ?: u.uid,
            createdByName = existing?.createdByName ?: u.displayNameOrEmail,
        )
        c.tasks.save(b.id, toSave, u.uid)
        send(if (existing == null) tr("Task added") else tr("Task updated"))
    }

    /** Ticks a task off, reopens it or moves it to "in progress". */
    fun setTaskStatus(task: WorkTask, status: TaskStatus) {
        val u = user.value ?: return
        val b = currentBook.value ?: return
        if (!b.canSetTaskStatus(u.uid, task)) return cantTasks(b, msg("Your role ({0}) can't change this task. Ask an admin."))
        if (task.status == status) return
        val completedAt = if (status == TaskStatus.DONE) LocalDate.now() else null
        c.tasks.setStatus(b.id, task, status, completedAt, u.uid)
        if (status == TaskStatus.DONE) send(tr("Done: {0}", task.title), tr("Undo")) {
            c.tasks.setStatus(b.id, task, task.status, task.completedAt, u.uid)
        }
    }

    fun deleteTask(task: WorkTask) {
        val b = currentBook.value ?: return
        if (!b.canDeleteTask(user.value?.uid, task)) return cantTasks(b, msg("Your role ({0}) can't delete this task. Ask an admin."))
        c.tasks.delete(b.id, task.id)
        send(tr("Deleted “{0}”", task.title), tr("Undo")) { c.tasks.restore(b.id, task) }
    }

    // ---- Settings ----

    fun setTheme(mode: ThemeMode) = launchCatching { c.settings.setTheme(mode) }
    fun setDynamicColor(on: Boolean) = launchCatching { c.settings.setDynamicColor(on) }
    fun setPalette(name: String) = launchCatching {
        c.settings.setPalette(name)
        c.settings.setDynamicColor(false) // a picked palette wins over wallpaper colors
    }
    fun setNotifyNew(on: Boolean) = launchCatching { c.settings.setNotifyNew(on) }
    fun setNotifyBudget(on: Boolean) = launchCatching { c.settings.setNotifyBudget(on) }
    fun setNotifyRecurring(on: Boolean) = launchCatching { c.settings.setNotifyRecurring(on) }
    fun setAppLock(on: Boolean) = launchCatching(if (on) tr("Fingerprint lock is on") else tr("Fingerprint lock is off")) {
        c.settings.setAppLock(on)
        if (on) com.example.expensecalculator.security.AppLock.unlock()
    }
    fun setLockAfter(seconds: Int) = launchCatching { c.settings.setLockAfter(seconds) }
    fun setServerPush(on: Boolean) = launchCatching { c.settings.setServerPush(on) }

    fun setDailyReminder(on: Boolean, hour: Int, minute: Int) = launchCatching {
        c.settings.setDailyReminder(on, hour, minute)
        WorkScheduler.scheduleReminder(getApplication(), on, hour, minute)
    }

    fun updateName(name: String) = launchCatching(tr("Name updated")) {
        c.auth.updateDisplayName(name)
        // keep the name shown in every shared book in sync
        val u = user.value ?: return@launchCatching
        books.value.orEmpty().forEach { b ->
            c.books.updateBook(b.id, mapOf("members.${u.uid}.name" to name.trim()))
        }
    }

    fun signOut(context: Context) = launchCatching {
        c.auth.signOut(context)
        c.settings.setCurrentBook(null)
    }

    fun onPushPermissionResult() {
        WorkScheduler.scheduleSync(getApplication())
    }
}
