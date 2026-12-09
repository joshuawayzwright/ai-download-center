package au.com.thesoloserviceprovider.solo

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import au.com.thesoloserviceprovider.solo.ui.SoloApp
import au.com.thesoloserviceprovider.solo.ui.SoloTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch

/** SOLO AI. The UI is Jetpack Compose; all logic lives in [ChatViewModel]. */
class MainActivity : ComponentActivity() {
  // Built with this activity's own Application (not the default factory's process-wide
  // cached one), so the view model always uses the current app's storage.
  private val vm: ChatViewModel by viewModels { viewModelFactory { initializer { ChatViewModel(application) } } }

  override fun onCreate(savedInstanceState: Bundle?) {
    installSplashScreen()
    // Draw edge to edge on every Android version (Android 15+ enforces it). Both bars are
    // transparent; Compose pads the content with WindowInsets instead of the deprecated window
    // bar colours. The splash screen is dark, so the bars start with light icons and then follow
    // the theme (Settings › Appearance) below.
    applyBars(dark = true)
    super.onCreate(savedInstanceState)
    setContent {
      val state by vm.state.collectAsState()
      val dark = state.theme.isDark(isSystemInDarkTheme())
      // Light icons on the dark theme, dark icons on the light theme; changes apply at once.
      DisposableEffect(dark) { applyBars(dark); onDispose {} }
      SoloTheme(dark = dark) { SoloApp(vm) }
    }
    // Opened by sharing text, the widget, an app shortcut or a reminder. Only on a fresh start:
    // after a rotation the request has already been handled.
    if (savedInstanceState == null) vm.handleLaunch(LaunchRequest.from(intent))
    // Google Play's rating dialog, at the moments ReviewPolicy allows, while SOLO is on screen.
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.RESUMED) {
        // Never over the Pro sheet or Google Play's purchase sheet.
        vm.reviewRequests.collect { if (!vm.reviewBlocked) ReviewLauncher.launch(this@MainActivity) }
      }
    }
  }

  private fun applyBars(dark: Boolean) {
    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
  }

  // Back from connecting an app in the browser: soloai://connected (or the user just
  // switched back). Re-read connected apps either way.
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.data?.scheme == "soloai") vm.refreshConnections(announce = true)
    else vm.handleLaunch(LaunchRequest.from(intent))
  }

  // Back in the app (including from Google Play's purchase sheet): pick up any SOLO AI Pro
  // purchase the server hasn't checked yet.
  override fun onResume() {
    super.onResume()
    vm.onAppResumed()
  }

  override fun onRestart() {
    super.onRestart()
    vm.refreshConnections()
  }
}
