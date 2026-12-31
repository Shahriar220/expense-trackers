package com.example.expensecalculator.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.R
import com.example.expensecalculator.util.tr

/** The app logo as a rounded tile. */
@Composable
fun AppLogo(size: Dp = 56.dp, modifier: Modifier = Modifier, elevated: Boolean = true) {
    val shape = RoundedCornerShape(size * 0.28f)
    Image(
        painterResource(R.drawable.ic_logo), contentDescription = tr("Expense Tracker"),
        modifier = modifier.size(size)
            .then(if (elevated) Modifier.shadow(size * 0.18f, shape) else Modifier)
            .clip(shape),
    )
}

/** Full-screen loading state: the logo gently breathing, with a slim progress line. */
@Composable
fun AppLogoLoader(message: String? = null) {
    val pulse by rememberInfiniteTransition(label = "logo").animateFloat(
        1f, 1.06f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "logoPulse",
    )
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AppLogo(96.dp, Modifier.scale(pulse))
            Spacer(Modifier.height(28.dp))
            LinearProgressIndicator(
                Modifier.width(96.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
            )
            message?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
