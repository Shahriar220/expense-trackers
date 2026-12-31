package com.example.expensecalculator.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.expensecalculator.container
import com.example.expensecalculator.ui.theme.LocalHeroGradient
import com.example.expensecalculator.ui.components.AppLogo
import com.example.expensecalculator.ui.theme.LightStatusBarIcons
import kotlinx.coroutines.launch
import com.example.expensecalculator.ui.components.LanguagePicker
import com.example.expensecalculator.util.tr

@Composable
fun LoginScreen() {
    val context = LocalContext.current
    val auth = context.container.auth
    val scope = rememberCoroutineScope()

    var signUp by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    fun run(block: suspend () -> Unit) {
        busy = true; error = null; info = null
        scope.launch {
            try {
                block()
            } catch (_: GetCredentialCancellationException) {
            } catch (e: Exception) {
                error = e.localizedMessage ?: tr("Sign-in failed")
            } finally {
                busy = false
            }
        }
    }

    LightStatusBarIcons() // gradient header sits behind the status bar
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .imePadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .background(Brush.linearGradient(LocalHeroGradient.current))
                .statusBarsPadding()
                .padding(28.dp)
        ) {
            Column {
                Spacer(Modifier.height(24.dp))
                AppLogo(64.dp)
                Spacer(Modifier.height(20.dp))
                Text(
                    tr("Spend smarter,\ntogether."), color = Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("Track expenses in shared books that sync instantly with your family."),
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        Column(Modifier.padding(24.dp)) {
            LanguagePicker()
            Spacer(Modifier.height(20.dp))
            OutlinedButton(
                onClick = { run { auth.signInWithGoogle(context) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text("G", fontWeight = FontWeight.Black, color = Color(0xFF4285F4), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Text(tr("Continue with Google"))
            }

            Row(Modifier.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f))
                Text(
                    " " + tr("or use email") + " ", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(Modifier.weight(1f))
            }

            AnimatedVisibility(signUp) {
                OutlinedTextField(
                    name, { name = it }, label = { Text(tr("Your name")) },
                    leadingIcon = { Icon(Icons.Filled.Person, null) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    shape = MaterialTheme.shapes.medium,
                )
            }
            OutlinedTextField(
                email, { email = it }, label = { Text(tr("Email")) },
                leadingIcon = { Icon(Icons.Filled.Email, null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                password, { password = it }, label = { Text(tr("Password")) },
                leadingIcon = { Icon(Icons.Filled.Lock, null) },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, tr("Show password"))
                    }
                },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            )

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp))
            }
            info?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp))
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    when {
                        email.isBlank() || password.length < 6 ->
                            error = tr("Enter your email and a password of at least 6 characters.")
                        signUp && name.isBlank() -> error = tr("Enter your name so others know who added what.")
                        signUp -> run { auth.signUpWithEmail(name, email, password) }
                        else -> run { auth.signInWithEmail(email, password) }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (signUp) tr("Create account") else tr("Sign in"))
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { signUp = !signUp; error = null }) {
                    Text(if (signUp) tr("Have an account? Sign in") else tr("New here? Create account"))
                }
                if (!signUp) {
                    TextButton(onClick = {
                        if (email.isBlank()) error = tr("Enter your email first.")
                        else run {
                            auth.sendPasswordReset(email)
                            info = tr("Password reset email sent to {0}", email)
                        }
                    }) { Text(tr("Forgot?")) }
                }
            }
        }
    }
}

@Composable
fun FirebaseSetupScreen() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(28.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Almost there", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            "This build has no Firebase configuration yet. Follow SETUP.md in the project:\n\n" +
                "1. Create a Firebase project (free Spark plan is enough).\n" +
                "2. Add an Android app with package com.example.expensecalculator and your SHA-1.\n" +
                "3. Enable Email/Password and Google sign-in.\n" +
                "4. Create a Firestore database and publish firestore.rules.\n" +
                "5. Put google-services.json in the app/ folder and rebuild.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Start,
        )
    }
}
