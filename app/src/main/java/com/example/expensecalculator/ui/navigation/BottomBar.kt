package com.example.expensecalculator.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.ui.theme.LocalHeroGradient

data class NavTab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/**
 * Floating, rounded bottom bar: two tabs on each side of a raised gradient "+" button.
 * The selected tab grows into a tinted pill that reveals its label.
 */
@Composable
fun FloatingBottomBar(
    tabs: List<NavTab>,
    currentRoute: String?,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
    addEnabled: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val half = tabs.size / 2

    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = cs.surfaceContainer,
            modifier = Modifier.fillMaxWidth().height(68.dp)
                .shadow(16.dp, RoundedCornerShape(30.dp), ambientColor = cs.primary.copy(alpha = 0.25f), spotColor = cs.primary.copy(alpha = 0.25f))
                .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(30.dp)),
        ) {
            Row(
                Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                tabs.forEachIndexed { i, t ->
                    if (i == half) {
                        AddButton(enabled = addEnabled) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAdd()
                        }
                    }
                    TabItem(t, currentRoute == t.route, Modifier.weight(1f)) {
                        if (currentRoute != t.route) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(t.route)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabItem(tab: NavTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pill by animateColorAsState(if (selected) cs.primaryContainer else Color.Transparent, label = "pill")
    val tint by animateColorAsState(if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, label = "tint")
    val iconScale by animateFloatAsState(
        if (selected) 1.1f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "icon",
    )

    Box(modifier, contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(CircleShape)
                .selectable(
                    selected = selected, onClick = onClick, role = Role.Tab,
                    interactionSource = remember { MutableInteractionSource() }, indication = ripple(),
                )
                .background(pill)
                .padding(horizontal = if (selected) 12.dp else 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (selected) tab.selectedIcon else tab.icon, tab.label,
                tint = tint, modifier = Modifier.size(22.dp).scale(iconScale),
            )
            AnimatedVisibility(
                selected,
                enter = expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Row {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        tab.label, color = tint, style = MaterialTheme.typography.labelLarge,
                        maxLines = 1, overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddButton(enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.88f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "add",
    )
    val gradient = LocalHeroGradient.current
    Box(
        Modifier.padding(horizontal = 4.dp).size(54.dp).scale(scale)
            .shadow(10.dp, RoundedCornerShape(20.dp), spotColor = gradient.first(), ambientColor = gradient.first())
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(if (enabled) gradient else gradient.map { it.copy(alpha = 0.4f) }))
            .selectable(
                selected = false, enabled = enabled, onClick = onClick, role = Role.Button,
                interactionSource = interaction, indication = ripple(color = Color.White),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, "Add transaction", tint = Color.White, modifier = Modifier.size(28.dp))
    }
}
