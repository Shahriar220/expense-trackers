package com.example.expensecalculator.ui.books

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Permission
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.ui.components.AppCard
import com.example.expensecalculator.ui.components.Avatar
import com.example.expensecalculator.ui.components.SectionTitle
import com.example.expensecalculator.util.tr

private sealed interface RoleTarget {
    data object NewInvite : RoleTarget
    data object Code : RoleTarget
    data class Pending(val email: String) : RoleTarget
    data class Member(val uid: String) : RoleTarget
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(vm: MainViewModel, onBack: () -> Unit) {
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val b = book ?: return
    val isOwner = b.ownerId == user?.uid
    val me = user?.uid
    val myAccess = b.accessOf(me)
    val canManage = myAccess.can(Permission.MANAGE_MEMBERS)
    val canEditBook = myAccess.can(Permission.MANAGE_BOOK)

    var email by remember { mutableStateOf("") }
    var inviteAccess by remember { mutableStateOf(Access.DEFAULT) }
    /** Which role the role sheet is editing. */
    var roleTarget by remember { mutableStateOf<RoleTarget?>(null) }

    roleTarget?.let { t ->
        when (t) {
            RoleTarget.NewInvite -> RoleSheet(
                tr("Role for the invite"), tr("Choose what they can do once they join. You can change it later."),
                inviteAccess, RoleAction.INVITE, onConfirm = { inviteAccess = it }, onDismiss = { roleTarget = null },
            )
            RoleTarget.Code -> RoleSheet(
                tr("Role for the invite code"), tr("Everyone who joins with code {0} gets this role.", b.inviteCode),
                b.codeAccess, RoleAction.JOIN, onConfirm = vm::setCodeAccess, onDismiss = { roleTarget = null },
            )
            is RoleTarget.Pending -> RoleSheet(
                tr("Role for {0}", t.email), tr("Applies when they accept the invite."),
                b.inviteAccess(t.email), RoleAction.INVITE, onConfirm = { vm.setInviteAccess(t.email, it) }, onDismiss = { roleTarget = null },
            )
            is RoleTarget.Member -> RoleSheet(
                tr("Role for {0}", b.memberName(t.uid)), tr("Takes effect right away on all their devices."),
                b.accessOf(t.uid), RoleAction.SAVE, onConfirm = { vm.setMemberAccess(t.uid, it) }, onDismiss = { roleTarget = null },
            )
        }
    }
    var editBook by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    val inviteText = tr("Join my expense book “{0}” in Expense Tracker so we can track spending together.", b.name) + "\n\n" +
        tr("Open the app → tap the book name → Join with an invite code → enter: {0}", b.inviteCode)

    if (editBook) BookEditorDialog(
        tr("Edit book"), b.name, b.emoji, b.currency, tr("Save"),
        initialSplit = b.splitMode, showType = true,
        onConfirm = { n, e, c, split, _ -> vm.updateBook(mapOf("name" to n, "emoji" to e, "currency" to c, "splitMode" to split)) },
        onDismiss = { editBook = false },
    )
    confirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(tr("Are you sure?")) },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { action(); confirm = null }) { Text(tr("Confirm"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("Cancel")) } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(tr("Share & members")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
            actions = { if (canEditBook) IconButton(onClick = { editBook = true }) { Icon(Icons.Filled.Edit, tr("Edit book")) } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text("${b.emoji} ${b.name}", style = MaterialTheme.typography.headlineSmall)
                Text(
                    tr("Everyone here sees the same book, synced in real time. Roles decide who can add, change or delete."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(roleIcon(myAccess.role), null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Your role: {0}", myAccess.role.label), style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (myAccess.role == Role.OWNER) tr("You can do everything, including deleting the book.") else myAccess.summary(),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (canManage) item {
                SectionTitle(tr("Invite code"))
                AppCard {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            b.inviteCode.chunked(3).joinToString(" "),
                            fontFamily = FontFamily.Monospace, fontSize = 36.sp, letterSpacing = 4.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Text(tr("Role for people who join with it:") + " ", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RoleChip(b.codeAccess.role) { roleTarget = RoleTarget.Code }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { clipboard.setText(AnnotatedString(b.inviteCode)) }) {
                                Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(6.dp)); Text(tr("Copy"))
                            }
                            Button(onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, inviteText)
                                context.startActivity(Intent.createChooser(send, tr("Send invite")))
                            }) {
                                Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text(tr("Share"))
                            }
                            IconButton(onClick = {
                                confirm = tr("The old code will stop working. People who already joined stay in the book.") to vm::regenerateCode
                            }) { Icon(Icons.Filled.Refresh, tr("New code")) }
                        }
                    }
                }
            }
            if (canManage) item {
                SectionTitle(tr("Invite by email"))
                AppCard {
                    Column {
                        Text(
                            tr("They'll see the invite when they sign in with this email."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                            Text(tr("Invite as") + " ", style = MaterialTheme.typography.bodyMedium)
                            RoleChip(inviteAccess.role) { roleTarget = RoleTarget.NewInvite }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                email, { email = it.trim() }, placeholder = { Text("wife@gmail.com") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium,
                            )
                            IconButton(
                                onClick = {
                                    vm.inviteEmail(email, inviteAccess)
                                    // Also open the user's email app with the code, so the invitee gets a heads-up.
                                    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                                        putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
                                        putExtra(Intent.EXTRA_SUBJECT, tr("Join my expense book “{0}”", b.name))
                                        putExtra(Intent.EXTRA_TEXT, inviteText)
                                    }
                                    runCatching { context.startActivity(mail) }
                                    email = ""
                                },
                                enabled = android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches(),
                            ) { Icon(Icons.AutoMirrored.Filled.Send, tr("Invite")) }
                        }
                        b.invitedEmails.forEach { e ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(e, maxLines = 1)
                                    Text(tr("Pending"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                RoleChip(b.inviteAccess(e).role) { roleTarget = RoleTarget.Pending(e) }
                                IconButton(onClick = { vm.cancelInvite(e) }) { Icon(Icons.Filled.Close, tr("Cancel invite")) }
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle(tr("Members ({0})", b.memberIds.size))
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        b.memberIds.forEach { uid ->
                            val m = b.members[uid]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(m?.name ?: "?", 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        (m?.name ?: tr("Member")).let { if (uid == user?.uid) tr("{0} (you)", it) else it },
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        m?.email ?: "",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                val access = b.accessOf(uid)
                                val editable = canManage && uid != b.ownerId && uid != me
                                RoleChip(access.role, if (editable) ({ roleTarget = RoleTarget.Member(uid) }) else null)
                                if (editable) {
                                    IconButton(onClick = {
                                        confirm = tr("Remove {0} from {1}? Their past transactions stay.", b.memberName(uid), b.name) to { vm.removeMember(uid) }
                                    }) { Icon(Icons.Filled.PersonRemove, tr("Remove")) }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(24.dp))
                if (isOwner) {
                    OutlinedButton(
                        onClick = {
                            confirm = tr("Delete “{0}” and all of its transactions for every member? This cannot be undone.", b.name) to {
                                vm.deleteBook(); onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.DeleteForever, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Delete book"), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    OutlinedButton(
                        onClick = { confirm = tr("Leave “{0}”? You'll need a new invite to rejoin.", b.name) to { vm.leaveBook(); onBack() } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Leave book"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
