package com.example.expensecalculator.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.util.tr

data class NavTab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/**
 * Floating, rounded bottom bar. The "+" sits in a raised circle that pokes out of the bar,
 * so it reads as the main action; every tab shows its icon and label.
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
    val barShape = RoundedCornerShape(28.dp)

    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            shape = barShape,
            color = cs.surfaceContainer,
            modifier = Modifier.padding(top = RAISE).fillMaxWidth().height(70.dp)
                .shadow(16.dp, barShape, ambientColor = cs.primary.copy(alpha = 0.25f), spotColor = cs.primary.copy(alpha = 0.25f))
                .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), barShape),
        ) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, t ->
                    if (i == half) {
                        // Room under the raised button, with its label lined up with the tabs'.
                        Box(Modifier.width(ADD_SIZE + 12.dp).fillMaxHeight().padding(bottom = 10.dp), contentAlignment = Alignment.BottomCenter) {
                            Text(
                                tr("Add"), style = MaterialTheme.typography.labelMedium,
                                color = if (addEnabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }
                    }
                    TabItem(t, currentRoute == t.route, Modifier.weight(1f)) {
                        if (currentRoute != t.route) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(t.route)
                    }
                }
            }
        }
        AddButton(enabled = addEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onAdd()
        }
    }
}

private val ADD_SIZE = 62.dp
/** How far the + button rises above the bar. */
private val RAISE = 26.dp

@Composable
private fun TabItem(tab: NavTab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pill by animateColorAsState(if (selected) cs.primaryContainer else Color.Transparent, label = "pill")
    val tint by animateColorAsState(if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, label = "tint")
    val labelColor by animateColorAsState(if (selected) cs.primary else cs.onSurfaceVariant, label = "label")
    val pillWidth by animateDpAsState(if (selected) 52.dp else 36.dp, spring(Spring.DampingRatioMediumBouncy), label = "pillW")
    val iconScale by animateFloatAsState(
        if (selected) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "icon",
    )

    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp))
            .selectable(
                selected = selected, onClick = onClick, role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() }, indication = ripple(bounded = false, radius = 36.dp),
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.width(pillWidth).height(30.dp).clip(CircleShape).background(pill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (selected) tab.selectedIcon else tab.icon, null,
                tint = tint, modifier = Modifier.size(22.dp).scale(iconScale),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            tr(tab.label), color = labelColor, maxLines = 1, softWrap = false,
            style = if (selected) MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            else MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun AddButton(enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "add")
    val rotation by animateFloatAsState(if (pressed) 90f else 0f, spring(Spring.DampingRatioMediumBouncy), label = "addRot")
    val gradient = LocalHeroGradient.current

    // A few soft "ripples" when the bar first appears, to draw the eye to the main action.
    val halo = remember { Animatable(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        repeat(3) {
            halo.snapTo(0f)
            halo.animateTo(1f, tween(1400, easing = LinearOutSlowInEasing))
        }
        halo.snapTo(0f)
    }

    Box(Modifier.size(ADD_SIZE + 10.dp), contentAlignment = Alignment.Center) {
        if (halo.value > 0f) Box(
            Modifier.size(ADD_SIZE).scale(1f + halo.value * 0.55f)
                .clip(CircleShape).background(gradient.first().copy(alpha = 0.35f * (1f - halo.value)))
        )
        Box(
            Modifier.size(ADD_SIZE + 10.dp).scale(scale)
                .shadow(14.dp, CircleShape, spotColor = gradient.last(), ambientColor = gradient.first())
                // A ring in the page colour makes the button look cut out of the bar.
                .clip(CircleShape).background(cs.background).padding(5.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(if (enabled) gradient else gradient.map { it.copy(alpha = 0.45f) }))
                .selectable(
                    selected = false, enabled = enabled, onClick = onClick, role = Role.Button,
                    interactionSource = interaction, indication = ripple(color = Color.White),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Add, tr("Add transaction"), tint = Color.White,
                modifier = Modifier.size(32.dp).rotate(rotation),
            )
        }
    }
}
