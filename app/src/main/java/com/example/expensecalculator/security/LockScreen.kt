package com.example.expensecalculator.security

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.ui.theme.LightStatusBarIcons
import com.example.expensecalculator.util.tr

/** Full-screen lock shown over the whole app until the user verifies. */
@Composable
fun LockScreen(userName: String, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val availability = remember { AppLock.availability(context) }
    val usesFingerprint = remember { AppLock.hasBiometrics(context) }
    var error by remember { mutableStateOf<String?>(null) }

    fun ask() {
        val a = activity ?: return
        error = null
        AppLock.prompt(
            a, tr("Unlock Expense Tracker"), if (usesFingerprint) tr("Touch the fingerprint sensor") else tr("Enter your phone's PIN"),
            onSuccess = { AppLock.unlock() },
            onError = { error = it },
        )
    }

    LightStatusBarIcons()

    // Ask straight away so unlocking is a single touch.
    LaunchedEffect(Unit) { if (availability == AppLock.Availability.READY) ask() }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1.08f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse",
    )

    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(LocalHeroGradient.current))
            // Swallow every touch so nothing underneath can be tapped while locked.
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }
            .statusBarsPadding().navigationBarsPadding().padding(32.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(112.dp).scale(pulse).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                    .padding(18.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (usesFingerprint) Icons.Filled.Fingerprint else Icons.Filled.Lock, null,
                    tint = Color.White, modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
            Text(tr("Welcome back, {0}", userName.substringBefore(' ')), color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                when (availability) {
                    AppLock.Availability.READY ->
                        if (usesFingerprint) tr("Use your fingerprint to open your expenses.") else tr("Use your phone's PIN to open your expenses.")
                    else -> tr("This phone no longer has a screen lock or fingerprint set up. Set one up to unlock, or sign out.")
                },
                color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = Color(0xFFFFE4E1), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(32.dp))
            if (availability == AppLock.Availability.READY) {
                Button(
                    onClick = ::ask,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Filled.Fingerprint, null)
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Unlock"))
                }
            } else {
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = MaterialTheme.shapes.medium,
                ) { Text(tr("Open security settings")) }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onSignOut) { Text(tr("Sign out instead"), color = Color.White) }
        }
    }
}
