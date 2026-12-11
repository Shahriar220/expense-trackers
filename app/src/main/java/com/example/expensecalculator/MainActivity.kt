package com.example.expensecalculator

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expensecalculator.data.ThemeMode
import com.example.expensecalculator.data.displayNameOrEmail
import com.example.expensecalculator.security.AppLock
import com.example.expensecalculator.security.LockScreen
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.expensecalculator.notifications.NotificationHelper
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.auth.FirebaseSetupScreen
import com.example.expensecalculator.ui.auth.LoginScreen
import com.example.expensecalculator.ui.navigation.AppNav
import com.example.expensecalculator.ui.theme.AppPalette
import com.example.expensecalculator.ui.theme.ExpenseCalculatorTheme
import kotlin.getValue

class MainActivity : FragmentActivity() {

    private val vm: MainViewModel by viewModels()
    private var openAdd by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val user by vm.user.collectAsStateWithLifecycle()
            val locked by AppLock.locked.collectAsStateWithLifecycle()
            // Someone who just typed their password (or used Google) doesn't need the lock too.
            var lastUid by rememberSaveable { mutableStateOf(user?.uid) }
            LaunchedEffect(user?.uid) {
                if (user != null && lastUid == null) AppLock.unlock()
                lastUid = user?.uid
            }
            val dark = when (settings?.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> isSystemInDarkTheme()
            }
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                vm.onPushPermissionResult()
            }
            LaunchedEffect(user?.uid) {
                if (user != null && Build.VERSION.SDK_INT >= 33 && !NotificationHelper.canPost(this@MainActivity)) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            ExpenseCalculatorTheme(
                darkTheme = dark,
                dynamicColor = settings?.dynamicColor == true,
                palette = AppPalette.from(settings?.palette),
            ) {
                when {
                    !vm.firebaseReady -> FirebaseSetupScreen()
                    settings == null -> Box(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                    else -> Box(Modifier.fillMaxSize()) {
                        Crossfade(user != null, label = "auth") { signedIn ->
                            if (signedIn) AppNav(vm, openAdd) { openAdd = false } else LoginScreen()
                        }
                        // The lock covers the app instead of replacing it, so unlocking
                        // returns you to exactly the screen you left.
                        AnimatedVisibility(
                            visible = settings?.appLock == true && user != null && locked,
                            enter = fadeIn(), exit = fadeOut(),
                        ) {
                            LockScreen(user?.displayNameOrEmail ?: "") { vm.signOut(this@MainActivity) }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Notification taps carry the book to open and whether to jump straight to "add". */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(NotificationHelper.EXTRA_BOOK_ID)?.let { vm.selectBook(it) }
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_ADD, false)) openAdd = true
    }
}
