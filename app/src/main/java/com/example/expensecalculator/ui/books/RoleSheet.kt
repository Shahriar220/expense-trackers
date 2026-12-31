package com.example.expensecalculator.ui.books

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Permission
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.ui.components.AppSheet
import com.example.expensecalculator.ui.components.SheetLabel
import com.example.expensecalculator.util.Language
import com.example.expensecalculator.util.tr

fun roleIcon(role: Role): ImageVector = when (role) {
    Role.OWNER -> Icons.Filled.Star
    Role.ADMIN -> Icons.Filled.AdminPanelSettings
    Role.MEMBER -> Icons.Filled.Group
    Role.CONTRIBUTOR -> Icons.Filled.AddCircleOutline
    Role.VIEWER -> Icons.Filled.Visibility
    Role.CUSTOM -> Icons.Filled.Tune
}

/** Small tinted pill showing a role. */
@Composable
fun RoleChip(role: Role, onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (role) {
        Role.OWNER, Role.ADMIN -> cs.primaryContainer to cs.onPrimaryContainer
        Role.VIEWER -> cs.surfaceVariant to cs.onSurfaceVariant
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    Row(
        Modifier.clip(CircleShape).background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 8.dp, end = if (onClick != null) 4.dp else 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(roleIcon(role), null, Modifier.size(14.dp), tint = fg)
        Spacer(Modifier.width(4.dp))
        Text(role.label, style = MaterialTheme.typography.labelMedium, color = fg)
        if (onClick != null) Icon(Icons.Filled.ExpandMore, tr("Change role"), Modifier.size(16.dp), tint = fg)
    }
}

/** One-line summary of what an access level allows. */
fun Access.summary(): String {
    if (perms.isEmpty()) return tr("View only")
    fun part(name: String, allText: String, list: List<Permission>): String? {
        val has = list.filter { it in perms }
        return when {
            has.isEmpty() -> null
            has.size == 3 -> allText
            else -> "$name: " + has.joinToString(", ") { it.label.lowercase(Language.locale()) }
        }
    }
    return listOfNotNull(
        part(tr("expenses"), tr("all expenses"), Permission.EXPENSE),
        part(tr("income"), tr("all income"), Permission.INCOME),
        tr("book settings").takeIf { Permission.MANAGE_BOOK in perms },
        tr("members").takeIf { Permission.MANAGE_MEMBERS in perms },
    ).joinToString(" · ")
}

/** What the button of the role sheet does. */
enum class RoleAction { INVITE, JOIN, SAVE }

/** Pick a preset role or exact permissions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoleSheet(
    title: String,
    subtitle: String?,
    initial: Access,
    action: RoleAction,
    onConfirm: (Access) -> Unit,
    onDismiss: () -> Unit,
) {
    var perms by remember { mutableStateOf(initial.perms) }
    val role = Role.matching(perms)
    var showCustom by remember { mutableStateOf(initial.role == Role.CUSTOM) }
    val cs = MaterialTheme.colorScheme

    AppSheet(title = title, subtitle = subtitle, onDismiss = onDismiss) { close ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Role.assignable.forEach { r ->
                val sel = role == r
                val bg by animateColorAsState(if (sel) cs.primaryContainer.copy(alpha = 0.55f) else cs.surface, label = "role")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg)
                        .border(if (sel) 2.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(18.dp))
                        .clickable { perms = r.preset.orEmpty() }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (sel) cs.primary else cs.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) { Icon(roleIcon(r), null, tint = if (sel) cs.onPrimary else cs.onSurfaceVariant) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.label, style = MaterialTheme.typography.titleSmall)
                        Text(r.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    RadioButton(sel, onClick = { perms = r.preset.orEmpty() })
                }
            }
        }

        // Fine-grained permissions
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp))
                .clickable { showCustom = !showCustom }.padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.EditNote, null, tint = cs.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (role == Role.CUSTOM) tr("Custom permissions") else tr("Customize permissions"),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    Access(role, perms).summary(), style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(if (showCustom) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
        }
        AnimatedVisibility(showCustom) {
            Column {
                PermGroup(tr("Expenses"), Permission.EXPENSE, perms) { perms = it }
                PermGroup(tr("Income"), Permission.INCOME, perms) { perms = it }
                PermGroup(tr("Book"), Permission.BOOK, perms) { perms = it }
                Text(
                    tr("Anyone who can add income or expenses can always edit and delete the entries they added themselves."),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onConfirm(Access(role, perms)); close() },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = MaterialTheme.shapes.medium,
        ) { Text(when (action) {
                RoleAction.INVITE -> tr("Invite as {0}", role.label)
                RoleAction.JOIN -> tr("Join as {0}", role.label)
                RoleAction.SAVE -> tr("Save as {0}", role.label)
            }, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun PermGroup(title: String, list: List<Permission>, perms: Set<Permission>, onChange: (Set<Permission>) -> Unit) {
    SheetLabel(title)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface),
    ) {
        list.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onChange(if (p in perms) perms - p else perms + p) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(p.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(p in perms, { on -> onChange(if (on) perms + p else perms - p) })
            }
        }
    }
}
