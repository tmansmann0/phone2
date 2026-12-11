package hrln.interactive.phone2.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.lifecycleScope
import hrln.interactive.phone2.designsystem.LocalHapticLevel
import hrln.interactive.phone2.designsystem.LocalTilt
import hrln.interactive.phone2.designsystem.rememberTilt
import hrln.interactive.phone2.designsystem.Phone2Theme

class MainActivity : ComponentActivity() {
    private lateinit var state: HomeState

    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge to edge over the real status bar, with dark icons on the light wallpaper
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val settings = LauncherSettings.get(this)
        state = HomeState(AppRepository(this), LiveNotifications, settings)
        // A launcher never finishes on Back; search and selection add their own handlers on top
        onBackPressedDispatcher.addCallback(this) {}
        setContent {
            // The Vita home is light only
            Phone2Theme(dark = false) {
                CompositionLocalProvider(LocalHapticLevel provides settings.haptics, LocalTilt provides rememberTilt(settings.tiltShine)) {
                    HomeScreen(state)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Updater.onHomeResumed(this, lifecycleScope)
    }

    override fun onPause() {
        Updater.onHomePaused()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        Updater.onHomeStopped(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) state.homePresses.tryEmit(Unit)
    }
}
