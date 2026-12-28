package com.msuite.mvinyl

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.msuite.mvinyl.ui.MVinylScreens
import com.msuite.mvinyl.ui.MVinylTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so the system's icons are always light.
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) show(intent)
        setContent { MVinylTheme { MVinylScreens(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    /** The notification opens what is playing. */
    private fun show(intent: Intent?) {
        if (intent?.getBooleanExtra(SHOW_PLAYER, false) == true) vm.showPlayer = true
    }

    companion object {
        const val SHOW_PLAYER = "player"
    }
}
