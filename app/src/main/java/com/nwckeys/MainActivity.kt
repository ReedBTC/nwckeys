package com.nwckeys

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.runtime.setValue
import com.nwckeys.core.SafeLog
import com.nwckeys.lock.Authenticator
import com.nwckeys.ui.AppRoot
import com.nwckeys.ui.NwcKeysTheme

class MainActivity : ComponentActivity() {
    private val graph get() = (application as NwcKeysApp).graph
    private lateinit var authenticator: Authenticator
    private var visits by mutableIntStateOf(0)
    private var covered by mutableStateOf(false)
    private var inFront = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the app out of screenshots, screen recordings, casting and the recent-apps
        // thumbnails. Applied to the whole window so no screen can be forgotten. Only a
        // debuggable build (never one that is released) skips it, so screens can be checked
        // during development.
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        }
        // If a prompt ends while the app is no longer in front, the app is locked.
        authenticator = Authenticator(this) { if (!inFront) leave("prompt ended away from the screen") }
        enableEdgeToEdge()
        setContent {
            NwcKeysTheme {
                Box(Modifier.fillMaxSize()) {
                    AppRoot(graph = graph, auth = authenticator, visits = visits)
                    // A plain cover while the window is not focused. The recent-apps view shows
                    // the app's live screen during the swipe, before the app is paused and
                    // locked, and FLAG_SECURE does not hide that view; the cover does. It also
                    // sits behind the app's own dialogs, the fingerprint prompt and the
                    // notification shade.
                    if (covered) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        graph.appReturned()
        visits++
        graph.clipboard.clearIfOverdue()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        covered = !hasFocus
    }

    override fun onPause() {
        super.onPause()
        inFront = false
        // Leaving the screen drops whatever was showing, and locks the app unless the grace
        // period is running (decision 19). Not leaving: the phone's own fingerprint prompt, or
        // the camera permission question the app asked for, sitting on top of the app.
        if (!isChangingConfigurations && !authenticator.inProgress && !graph.lock.systemDialogUp) leave("paused")
    }

    override fun onStop() {
        super.onStop()
        // Rotating the phone is not leaving; anything else that gets this far is.
        if (!isChangingConfigurations) {
            graph.lock.systemDialogUp = false
            leave("stopped")
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        graph.lock.touched()
    }

    private fun leave(reason: String) {
        val wasLocked = graph.lock.locked.value
        graph.appLeft()
        if (!wasLocked) {
            if (graph.lock.locked.value) SafeLog.event("locked", "reason" to reason)
            else SafeLog.event("left_in_grace", "reason" to reason)
        }
    }
}
