package com.onipa.app.presentation.ui.main

import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.onipa.app.data.agent.tool.MCP_OAUTH_SCHEME
import com.onipa.app.data.agent.tool.isMcpOAuthCallbackUri
import com.onipa.app.presentation.common.LocalAppTheme
import com.onipa.app.presentation.common.LocalDynamicTheme
import com.onipa.app.presentation.common.LocalThemeMode
import com.onipa.app.presentation.common.Route
import com.onipa.app.presentation.common.SetupNavGraph
import com.onipa.app.presentation.common.ThemeLoadState
import com.onipa.app.presentation.common.ThemeSettingProvider
import com.onipa.app.presentation.common.ThemeViewModel
import com.onipa.app.presentation.lock.AppLock
import com.onipa.app.presentation.lock.AppLockMode
import com.onipa.app.presentation.lock.AppLockWindow
import com.onipa.app.presentation.lock.ReportTyping
import com.onipa.app.presentation.theme.OnipaTheme
import com.onipa.app.presentation.theme.toApplicationNightMode
import com.onipa.app.presentation.ui.localmodel.LocalModelReplacementHost
import com.onipa.app.presentation.ui.setting.ToolConnectionsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appLock: AppLock

    private lateinit var appLockWindow: AppLockWindow
    private val mainViewModel: MainViewModel by viewModels()
    private val themeViewModel: ThemeViewModel by viewModels()
    private val toolConnectionsViewModel: ToolConnectionsViewModel by viewModels()
    private lateinit var authTabLauncher: ActivityResultLauncher<Intent>
    private lateinit var oauthCustomTabLauncher: ActivityResultLauncher<Intent>
    private var lastOAuthCallback: String? = null

    @Volatile
    private var isThemeModeReady = false

    @Volatile
    private var isStartupRouteReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().apply {
            setKeepOnScreenCondition { !isThemeModeReady || !isStartupRouteReady }
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appLockWindow = AppLockWindow(this, appLock)
        observeAppLock()
        authTabLauncher = AuthTabIntent.registerActivityResultLauncher(this) { result ->
            dispatchOAuthCallback(result.resultUri?.toString())
        }
        oauthCustomTabLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            toolConnectionsViewModel.cancelPendingOAuth()
        }

        // Prevent keyboard from pushing the entire view up - composable handles insets via imePadding()
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)

        setContent {
            val navController = rememberNavController()
            val isReady by mainViewModel.isReady.collectAsStateWithLifecycle()
            val themeLoadState by themeViewModel.loadState.collectAsStateWithLifecycle()
            val themeSetting by themeViewModel.themeSetting.collectAsStateWithLifecycle()
            val themeMode = themeSetting.themeMode
            val isThemeResolved = themeLoadState != ThemeLoadState.LOADING

            LaunchedEffect(isThemeResolved, themeMode) {
                if (isThemeResolved) {
                    getSystemService(UiModeManager::class.java)
                        .setApplicationNightMode(themeMode.toApplicationNightMode())
                    isThemeModeReady = true
                }
            }

            ThemeSettingProvider(themeViewModel) {
                OnipaTheme(
                    appTheme = LocalAppTheme.current,
                    dynamicTheme = LocalDynamicTheme.current,
                    themeMode = LocalThemeMode.current
                ) {
                    if (isReady) {
                        ReportTyping(appLock::onInteraction) {
                            SetupNavGraph(
                                navController = navController,
                                toolConnectionsViewModel = toolConnectionsViewModel,
                                onLaunchOAuth = ::launchOAuth
                            )
                            LocalModelReplacementHost()
                        }
                        LaunchedEffect(navController) {
                            navController.awaitStartupRoute()
                        }
                    }
                }
            }
        }
        dispatchOAuthIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchOAuthIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        appLock.lockIfInactive()
        appLockWindow.sync()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            appLock.onBackgrounded()
            appLockWindow.sync()
        }
        super.onStop()
    }

    override fun onDestroy() {
        appLockWindow.dismiss()
        super.onDestroy()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        appLock.onInteraction()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Focus moves when one of the app's own sheets or dialogs opens; it is attached by then.
        if (!hasFocus) window.decorView.post(appLockWindow::trackDialogInteraction)
    }

    private fun observeAppLock() {
        lifecycleScope.launch {
            appLock.isLocked.collect { appLockWindow.sync() }
        }
        lifecycleScope.launch {
            appLock.mode.collect { mode ->
                // Keeps chats out of the recent apps preview.
                val flag = if (mode == AppLockMode.OFF) 0 else WindowManager.LayoutParams.FLAG_SECURE
                window.setFlags(flag, WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                appLock.mode.collectLatest { mode ->
                    while (mode == AppLockMode.AFTER_INACTIVITY) {
                        delay(appLock.remainingInactivityMillis().coerceAtLeast(MIN_INACTIVITY_CHECK_MILLIS))
                        appLock.lockIfInactive()
                    }
                }
            }
        }
    }

    private fun launchOAuth(authorizationUri: String) {
        val uri = Uri.parse(authorizationUri)
        try {
            AuthTabIntent.Builder().build().launch(authTabLauncher, uri, MCP_OAUTH_SCHEME)
        } catch (_: ActivityNotFoundException) {
            try {
                val customTabsIntent = CustomTabsIntent.Builder().build()
                customTabsIntent.intent.data = uri
                oauthCustomTabLauncher.launch(customTabsIntent.intent)
            } catch (_: ActivityNotFoundException) {
                toolConnectionsViewModel.failOAuthLaunch()
            }
        }
    }

    private fun dispatchOAuthCallback(callbackUri: String?) {
        if (callbackUri != null && callbackUri == lastOAuthCallback) return
        lastOAuthCallback = callbackUri
        toolConnectionsViewModel.completeOAuthCallback(callbackUri)
    }

    private fun dispatchOAuthIntent(intent: Intent?) = intent?.data?.toString()
        ?.takeIf(::isMcpOAuthCallbackUri)
        ?.let(::dispatchOAuthCallback)

    private suspend fun NavHostController.awaitStartupRoute() {
        when (mainViewModel.event.first()) {
            MainViewModel.SplashEvent.OpenIntro -> {
                navigate(Route.GET_STARTED) {
                    popUpTo(Route.CHAT_LIST) { inclusive = true }
                }
            }

            MainViewModel.SplashEvent.OpenMigrate -> {
                navigate(Route.MIGRATE_V2) {
                    popUpTo(Route.CHAT_LIST) { inclusive = true }
                }
            }

            MainViewModel.SplashEvent.OpenHome -> {}
        }
        isStartupRouteReady = true
    }

    private companion object {
        const val MIN_INACTIVITY_CHECK_MILLIS = 250L
    }
}
